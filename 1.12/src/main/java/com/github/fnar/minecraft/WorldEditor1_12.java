package com.github.fnar.minecraft;


import com.google.common.collect.Sets;

import com.github.fnar.forge.ModLoader;
import com.github.fnar.forge.ModLoader1_12;
import com.github.fnar.minecraft.block.BlockMapper1_12;
import com.github.fnar.minecraft.block.BlockType;
import com.github.fnar.minecraft.block.ColoredBlockMapper1_12;
import com.github.fnar.minecraft.block.CouldNotMapBlockException;
import com.github.fnar.minecraft.block.DirectionMapper1_12;
import com.github.fnar.minecraft.block.SingleBlockBrush;
import com.github.fnar.minecraft.block.decorative.BedBlock;
import com.github.fnar.minecraft.block.decorative.PlantType;
import com.github.fnar.minecraft.block.decorative.Skull;
import com.github.fnar.minecraft.block.normal.ColoredBlock;
import com.github.fnar.minecraft.block.normal.SlabBlock;
import com.github.fnar.minecraft.block.normal.StairsBlock;
import com.github.fnar.minecraft.block.spawner.SpawnPotentialMapper1_12;
import com.github.fnar.minecraft.block.spawner.Spawner;
import com.github.fnar.minecraft.item.CouldNotMapItemException;
import com.github.fnar.minecraft.item.Plant;
import com.github.fnar.minecraft.item.RldItemStack;
import com.github.fnar.minecraft.item.mapper.ItemMapper1_12;
import com.github.fnar.minecraft.item.mapper.PlantMapper1_12;
import com.github.fnar.minecraft.world.BiomeTag;
import com.github.fnar.minecraft.world.BiomeTagMapper1_12;
import com.github.fnar.minecraft.world.BlockPosMapper1_12;
import com.github.fnar.roguelike.events.StructureGenerationEvent;
import com.github.fnar.roguelike.events.StructurePartsGenerationEvent;
import com.github.fnar.roguelike.worldgen.DungeonGenerationScheduler;
import com.github.fnar.roguelike.worldgen.ForgeChunkReservation;
import com.github.fnar.roguelike.worldgen.VanillaStructureScanner;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.server.management.PlayerChunkMapEntry;
import net.minecraft.tileentity.*;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.ChunkProviderServer;
import net.minecraftforge.common.BiomeDictionary;

import org.apache.commons.lang3.NotImplementedException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import greymerk.roguelike.dungeon.Dungeon;
import greymerk.roguelike.dungeon.DungeonBuildJob;
import greymerk.roguelike.dungeon.DungeonLevel;
import greymerk.roguelike.dungeon.RoguelikeDungeonSavedData;
import greymerk.roguelike.dungeon.layout.DungeonNode;

import greymerk.roguelike.treasure.TreasureChest;
import greymerk.roguelike.treasure.TreasureManager;
import greymerk.roguelike.worldgen.BlockBrush;
import greymerk.roguelike.worldgen.Bounded;
import greymerk.roguelike.worldgen.ChunkReservation;
import greymerk.roguelike.worldgen.Coord;
import greymerk.roguelike.worldgen.Direction;
import greymerk.roguelike.worldgen.VanillaStructure;
import greymerk.roguelike.worldgen.WorldEditor;

import static greymerk.roguelike.dungeon.Dungeon.MOD_ID;
import static greymerk.roguelike.dungeon.Dungeon.getLevel;

public class WorldEditor1_12 implements WorldEditor {

  private static final Logger logger = LogManager.getLogger(MOD_ID);

  private static final Set<Material> validGroundBlocks = Sets.newHashSet(
      Material.GRASS,
      Material.GROUND,
      Material.ROCK,
      Material.SAND,
      Material.ICE,
      Material.PACKED_ICE,
      Material.SNOW,
      Material.CLAY
  );
  private static final ModLoader modLoader = new ModLoader1_12();
  private static final Set<Block> IRREPLACEABLE_BLOCKS = Sets.newHashSet(
      Blocks.BED,
      Blocks.BEDROCK,
      Blocks.CHEST,
      Blocks.END_PORTAL,
      Blocks.END_PORTAL_FRAME,
      Blocks.MOB_SPAWNER,
      Blocks.TRAPPED_CHEST
  );
  /** Default light drain per flush when no budget is given (legacy {@link #endBulkPlacement()}). */
  private static final long DEFAULT_LIGHT_DRAIN_NANOS = 8_000_000L;
  /** Ticks between full-chunk packets for the same chunk while a build keeps changing it. */
  private static final long CHUNK_RESEND_TICKS = 20;
  /** Horizontal radius vanilla {@code checkLightFor} requires loaded ({@code isAreaLoaded(pos, 16)}). */
  private static final int LIGHT_AREA_RADIUS = 16;
  private static final int TOWER_RADIUS = 16;
  private static final int NAME_ATTEMPTS = 12;
  private static final String[] WAYSTONE_SUFFIXES = {
      "Tower", "Keep", "Vault", "Reach", "Spire", "Citadel", "Hold", "Apex", "Overlook", "Bastion"
  };
  private static final Set<String> USED_DUNGEON_WAYSTONE_NAMES = ConcurrentHashMap.newKeySet();

  private final World world;
  private final int[] stats = new int[BlockType.values().length];
  private final Random random;
  private final TreasureManager treasureManager;
  /** Positions whose light opacity or light value changed in bulk mode, deduplicated, in order. */
  private final LongLinkedOpenHashSet pendingLight = new LongLinkedOpenHashSet();
  /** Chunks changed since they were last sent to players. */
  private final LongLinkedOpenHashSet dirtyChunks = new LongLinkedOpenHashSet();
  /** Every chunk changed during this editor's builds, for the final send. */
  private final LongLinkedOpenHashSet changedChunks = new LongLinkedOpenHashSet();
  private final Long2LongMap lastSentTick = new Long2LongOpenHashMap();
  private final List<BlockPos> bulkLiquids = new ArrayList<>();

  private int bulkDepth;
  private long lightQueued;
  private long lightDrained;
  private long lightMissingChunkSkips;
  private long lightHeightSkips;
  private int lightHeightSkipMinY = Integer.MAX_VALUE;
  private int lightHeightSkipMaxY = Integer.MIN_VALUE;

  private static final int BRUSH_CACHE_SIZE = 16;
  private static final int BRUSH_CACHE_MASK = BRUSH_CACHE_SIZE - 1;
  private final SingleBlockBrush[] cachedBrushes = new SingleBlockBrush[BRUSH_CACHE_SIZE];
  private final Direction[] cachedFacings = new Direction[BRUSH_CACHE_SIZE];
  private final int[] cachedExtras = new int[BRUSH_CACHE_SIZE];
  private final IBlockState[] cachedStates = new IBlockState[BRUSH_CACHE_SIZE];

  private int cachedChunkX = Integer.MIN_VALUE;
  private int cachedChunkZ = Integer.MIN_VALUE;
  private Chunk cachedChunk;
  private final BlockPos.MutableBlockPos scratchPos = new BlockPos.MutableBlockPos();

  private String dungeonWaystoneName;
  private java.util.function.BiPredicate<Coord, Integer> dungeonOccupancy;

  public WorldEditor1_12(World world) {
    this.world = world;
    this.lastSentTick.defaultReturnValue(-1L);
    random = new Random(Objects.hash(getSeed()));
    treasureManager = new TreasureManager(random);
  }

  public static void setSkullType(TileEntitySkull skull, Skull type) {
    skull.setType(getSkullId(type));
  }

  public static void setSkullRotation(Random rand, TileEntitySkull skull, Direction dir) {

    int directionValue = getDirectionValue(dir);

    // nudge the skull so that it isn't perfectly aligned.
    directionValue += -1 + rand.nextInt(3);

    // make sure the skull direction value is less than 16
    directionValue = directionValue % 16;

    skull.setSkullRotation(directionValue);
  }

  public static int getSkullId(Skull type) {
    switch (type) {
      default:
      case SKELETON:
        return 0;
      case WITHER:
        return 1;
      case ZOMBIE:
        return 2;
      case STEVE:
        return 3;
      case CREEPER:
        return 4;
    }
  }

  public static int getDirectionValue(Direction dir) {
    switch (dir) {
      default:
      case NORTH:
        return 0;
      case EAST:
        return 4;
      case SOUTH:
        return 8;
      case WEST:
        return 12;
    }
  }

  @Override
  public void setSkull(WorldEditor editor, Coord cursor, Direction dir, Skull type) {
    SingleBlockBrush skullBlock = BlockType.SKELETONS_SKULL.getBrush();
    // Makes the skull sit flush against the block below it.
    skullBlock.setFacing(Direction.UP);
    if (!skullBlock.stroke(editor, cursor)) {
      return;
    }

    if (!(getTileEntity(cursor) instanceof TileEntitySkull tileEntitySkull)) {
      return;
    }

    setSkullType(tileEntitySkull, type);
    setSkullRotation(editor.getRandom(), tileEntitySkull, dir);
  }

  @Override
  public boolean isSolidBlock(Coord coord) {
    return getBlockStateAt(coord).getMaterial().isSolid();
  }

  @Override
  public boolean isTerrainBlock(Coord coord) {
    scratchPos.setPos(coord.getX(), coord.getY(), coord.getZ());
    IBlockState state = getChunk(scratchPos).getBlockState(scratchPos);
    net.minecraft.block.material.Material material = state.getMaterial();
    if (material.isLiquid() || material.isReplaceable() || !material.isSolid()) {
      return false;
    }
    if (material == net.minecraft.block.material.Material.LEAVES
        || material == net.minecraft.block.material.Material.CACTUS
        || material == net.minecraft.block.material.Material.GOURD) {
      return false;
    }
    Block block = state.getBlock();
    return !block.isLeaves(state, world, scratchPos) && !block.isWood(world, scratchPos);
  }

  @Override
  public String fluidBlockName(String fluidName) {
    net.minecraftforge.fluids.Fluid fluid = net.minecraftforge.fluids.FluidRegistry.getFluid(fluidName);
    if (fluid == null || fluid.getBlock() == null || fluid.getBlock().getRegistryName() == null) {
      return null;
    }
    return fluid.getBlock().getRegistryName().toString();
  }

  private Chunk getChunk(BlockPos pos) {
    int cx = pos.getX() >> 4;
    int cz = pos.getZ() >> 4;
    if (cx == cachedChunkX && cz == cachedChunkZ && cachedChunk != null) {
      return cachedChunk;
    }
    Chunk chunk = world.getChunk(pos);
    cachedChunkX = cx;
    cachedChunkZ = cz;
    cachedChunk = chunk;
    return chunk;
  }

  private IBlockState getBlockStateAt(Coord coord) {
    scratchPos.setPos(coord.getX(), coord.getY(), coord.getZ());
    return getChunk(scratchPos).getBlockState(scratchPos);
  }

  @Override
  public boolean isOpaqueBlock(Coord coord) {
    return getBlockStateAt(coord).getMaterial().isOpaque();
  }

  @Override
  public boolean isOpaqueCubeBlock(Coord coord) {
    return getBlockStateAt(coord).isOpaqueCube();
  }

  @Override
  public boolean isBlockOfTypeAt(BlockType blockType, Coord coord) {
    try {
      return BlockMapper1_12.map(blockType.getBrush()).getBlock() == getBlockStateAt(coord).getBlock();
    } catch (CouldNotMapBlockException e) {
      logger.info(e);
      return false;
    }
  }

  @Override
  public boolean isMaterialAt(com.github.fnar.minecraft.block.Material material, Coord coord) {
    // TODO: implement
    throw new NotImplementedException("Bad Fnar, bad!");
  }

  @Override
  public Random getRandom() {
    return random;
  }

  @Override
  public Random getRandom(Coord coord) {
    random.setSeed(getSeed(coord));
    return random;
  }

  @Override
  public boolean setBlock(Coord coord, SingleBlockBrush singleBlockBrush, boolean fillAir, boolean replaceSolid) {
    int x = coord.getX();
    int y = coord.getY();
    int z = coord.getZ();

    if (bulkDepth > 0) {
      scratchPos.setPos(x, y, z);
      Chunk chunk = getChunk(scratchPos);
      IBlockState old = chunk.getBlockState(scratchPos);

      if (fillAir && replaceSolid) {
        if (IRREPLACEABLE_BLOCKS.contains(old.getBlock())) {
          return false;
        }
      } else {
        if (IRREPLACEABLE_BLOCKS.contains(old.getBlock())) {
          return false;
        }
        if (!fillAir && old.getBlock().isAir(old, world, scratchPos)) {
          return false;
        }
        if (!replaceSolid && old.getMaterial().isSolid()) {
          return false;
        }
      }

      IBlockState state = mapBrushCached(singleBlockBrush);
      if (state == null) {
        return false;
      }

      if (canBulkPlace(state)) {
        bulkPlace(scratchPos, state, chunk, old);
      } else {
        BlockPos immutable = scratchPos.toImmutable();
        world.setBlockState(immutable, state, 2);
        if (state.getMaterial().isLiquid()) {
          scheduleLiquidFlow(immutable);
        }
      }
    } else {
      if (fillAir && replaceSolid) {
        if (isIrreplaceableBlock(coord)) {
          return false;
        }
      } else if (cantReplaceBlock(coord, fillAir, replaceSolid)) {
        return false;
      }

      IBlockState state = mapBrushCached(singleBlockBrush);
      if (state == null) {
        return false;
      }

      BlockPos pos = BlockPosMapper1_12.map(coord);
      world.setBlockState(pos, state, 2);
      if (state.getMaterial().isLiquid()) {
        scheduleLiquidFlow(pos);
      }
    }

    setColorIfBed(coord, singleBlockBrush);

    BlockType blockType = singleBlockBrush.getBlockType();
    // block type is null when it's a block from JSON
    if (blockType != null) {
      stats[blockType.ordinal()]++;
    }

    return true;
  }

  private IBlockState mapBrushCached(SingleBlockBrush brush) {
    Direction facing = brush.getFacing();
    int extra = mappingExtra(brush);
    int slot = (System.identityHashCode(brush) ^ (facing != null ? facing.ordinal() : 0) ^ extra) & BRUSH_CACHE_MASK;
    if (cachedBrushes[slot] == brush
        && cachedFacings[slot] == facing
        && cachedExtras[slot] == extra
        && cachedStates[slot] != null) {
      return cachedStates[slot];
    }
    IBlockState state;
    try {
      state = BlockMapper1_12.map(brush);
    } catch (CouldNotMapBlockException e) {
      logger.info(e);
      return null;
    }
    cachedBrushes[slot] = brush;
    cachedFacings[slot] = facing;
    cachedExtras[slot] = extra;
    cachedStates[slot] = state;
    return state;
  }

  private static int mappingExtra(SingleBlockBrush brush) {
    int extra = 0;
    if (brush instanceof StairsBlock stairs) {
      extra |= stairs.isUpsideDown() ? 1 : 0;
    }
    if (brush instanceof SlabBlock slab) {
      extra |= slab.isTop() ? 2 : 0;
      extra |= slab.isFullBlock() ? 4 : 0;
      extra |= slab.isSeamless() ? 8 : 0;
    }
    if (brush instanceof ColoredBlock colored) {
      extra |= colored.getColor().ordinal() << 4;
    }
    extra |= brush.isWaterlogged() ? 1 << 12 : 0;
    return extra;
  }

  /**
   * Any state without a tile entity and that is not a liquid. For those, {@code chunk.setBlockState}
   * does what {@code world.setBlockState(pos, state, 2)} does (including {@code onBlockAdded}) minus
   * the per-block {@code checkLight} and client packet, which the flush handles. Tile entities stay
   * on the world path because chest, spawner, bed and waystone code reads and syncs the TE right
   * after placement; liquids keep their deferred flow update. Flag 2 sends no neighbour updates, so
   * none are added here either (a neighbour update would turn a half-placed door to air).
   */
  private static boolean canBulkPlace(IBlockState state) {
    return !state.getBlock().hasTileEntity(state) && !state.getMaterial().isLiquid();
  }

  private void bulkPlace(BlockPos pos, IBlockState state, Chunk chunk, IBlockState old) {
    int oldOpacity = old.getLightOpacity(world, pos);
    int oldLight = old.getLightValue(world, pos);
    if (chunk.setBlockState(pos, state) == null) {
      return;
    }
    if (state.getLightOpacity(world, pos) != oldOpacity || state.getLightValue(world, pos) != oldLight) {
      if (pendingLight.add(pos.toLong())) {
        lightQueued++;
      }
    }
    // What today's flag-2 world path does after placing: pulse adjacent observers only.
    world.updateObservingBlocksAt(pos, state.getBlock());
    long chunkCoord = ChunkPos.asLong(chunk.x, chunk.z);
    dirtyChunks.add(chunkCoord);
    changedChunks.add(chunkCoord);
  }

  @Override
  public void beginBulkPlacement() {
    bulkDepth++;
  }

  @Override
  public void endBulkPlacement() {
    endBulkPlacement(DEFAULT_LIGHT_DRAIN_NANOS);
  }

  @Override
  public void endBulkPlacement(long lightBudgetNanos) {
    if (bulkDepth <= 0) {
      return;
    }
    bulkDepth--;
    if (bulkDepth == 0) {
      flushBulkPlacement(lightBudgetNanos);
    }
  }

  @Override
  public int pendingLightCount() {
    return pendingLight.size();
  }

  @Override
  public void drainLight(long budgetNanos) {
    long deadline = System.nanoTime() + Math.max(0L, budgetNanos);
    if (deadline < 0 && budgetNanos > 0) {
      deadline = Long.MAX_VALUE;
    }
    LongIterator it = pendingLight.iterator();
    int sinceCheck = 0;
    while (it.hasNext()) {
      if (++sinceCheck >= 16) {
        sinceCheck = 0;
        if (System.nanoTime() >= deadline) {
          return;
        }
      }
      long packed = it.nextLong();
      it.remove();
      BlockPos pos = BlockPos.fromLong(packed);
      if (!world.isAreaLoaded(pos, LIGHT_AREA_RADIUS, false)) {
        recordLightSkip(pos);
        continue;
      }
      world.checkLight(pos);
      lightDrained++;
    }
  }

  /**
   * A position {@code checkLight} would refuse. Classified by cause, not by Y: Depths Update patches
   * {@code isAreaLoaded} and lighting, so vanilla's {@code y + 16 < 0} rule cannot be assumed.
   * A missing horizontal chunk is a footprint bug; otherwise the world rejected it for height.
   */
  private void recordLightSkip(BlockPos pos) {
    if (hasMissingChunkAround(pos)) {
      lightMissingChunkSkips++;
      if (lightMissingChunkSkips <= 5) {
        logger.warn("Dungeon light skipped at {}: a chunk within {} blocks is not loaded (footprint bug).", pos, LIGHT_AREA_RADIUS);
      }
      return;
    }
    lightHeightSkips++;
    lightHeightSkipMinY = Math.min(lightHeightSkipMinY, pos.getY());
    lightHeightSkipMaxY = Math.max(lightHeightSkipMaxY, pos.getY());
  }

  /** Side-effect-free peek; {@code getLoadedChunk} would cancel those chunks' pending unloads. */
  private boolean hasMissingChunkAround(BlockPos pos) {
    if (!(world instanceof WorldServer)) {
      return false;
    }
    ChunkProviderServer provider = ((WorldServer) world).getChunkProvider();
    int minX = (pos.getX() - LIGHT_AREA_RADIUS) >> 4;
    int maxX = (pos.getX() + LIGHT_AREA_RADIUS) >> 4;
    int minZ = (pos.getZ() - LIGHT_AREA_RADIUS) >> 4;
    int maxZ = (pos.getZ() + LIGHT_AREA_RADIUS) >> 4;
    for (int cx = minX; cx <= maxX; cx++) {
      for (int cz = minZ; cz <= maxZ; cz++) {
        if (provider.loadedChunks.get(ChunkPos.asLong(cx, cz)) == null) {
          return true;
        }
      }
    }
    return false;
  }

  @Override
  public void clearPendingLight() {
    pendingLight.clear();
    bulkLiquids.clear();
    cachedChunk = null;
    cachedChunkX = Integer.MIN_VALUE;
    cachedChunkZ = Integer.MIN_VALUE;
  }

  @Override
  public String takeLightStats() {
    if (lightQueued == 0 && lightDrained == 0 && lightMissingChunkSkips == 0 && lightHeightSkips == 0) {
      return "";
    }
    String heightRange = lightHeightSkips == 0 ? "" : " (Y " + lightHeightSkipMinY + " to " + lightHeightSkipMaxY + ")";
    String stats = String.format("light queued %d, drained %d, pending %d, missing-chunk skips %d, height skips %d%s",
        lightQueued, lightDrained, pendingLight.size(), lightMissingChunkSkips, lightHeightSkips, heightRange);
    lightQueued = 0;
    lightDrained = 0;
    lightMissingChunkSkips = 0;
    lightHeightSkips = 0;
    lightHeightSkipMinY = Integer.MAX_VALUE;
    lightHeightSkipMaxY = Integer.MIN_VALUE;
    return stats;
  }

  @Override
  public boolean isWorldAvailable() {
    return world != null && !world.isRemote;
  }

  @Override
  public Coord getNearestPlayerPos(Coord target) {
    if (world == null || target == null) {
      return target;
    }
    EntityPlayer player = world.getClosestPlayer(target.getX(), target.getY(), target.getZ(), -1.0D, false);
    if (player == null) {
      return target;
    }
    return new Coord((int) player.posX, (int) player.posY, (int) player.posZ);
  }

  @Override
  public void enqueueDungeonBuild(DungeonBuildJob job) {
    DungeonGenerationScheduler.enqueue(world, job);
  }

  @Override
  public ChunkReservation reserveChunks(int chunkCount) {
    if (world == null || world.isRemote) {
      return ChunkReservation.NONE;
    }
    return new ForgeChunkReservation(world, chunkCount);
  }

  private void scheduleLiquidFlow(BlockPos pos) {
    BlockPos immutable = pos.toImmutable();
    if (bulkDepth > 0) {
      bulkLiquids.add(immutable);
      return;
    }
    notifyLiquid(immutable);
  }

  private void notifyLiquid(BlockPos pos) {
    IBlockState liquidState = world.getBlockState(pos);
    if (!liquidState.getMaterial().isLiquid()) {
      return;
    }
    world.neighborChanged(pos, liquidState.getBlock(), pos);
  }

  private void flushBulkPlacement(long lightBudgetNanos) {
    List<BlockPos> liquids = new ArrayList<>(bulkLiquids);
    bulkLiquids.clear();
    for (BlockPos liquidPos : liquids) {
      notifyLiquid(liquidPos);
    }

    drainLight(lightBudgetNanos);
    sendChangedChunks(false);
  }

  /**
   * Full-chunk packets through each chunk's {@code PlayerChunkMapEntry.sendToPlayer}, so only
   * players watching the chunk get it (a radius check could send a client a chunk it never gets an
   * unload for) and mods that patch the full-chunk section mask (Depths Update's below-zero
   * sections) include all sections. A chunk is resent at most every {@link #CHUNK_RESEND_TICKS}
   * ticks while it keeps changing; the final send after the light drain ignores that window.
   */
  @Override
  public void sendChangedChunks(boolean ignoreResendWindow) {
    if (!(world instanceof WorldServer)) {
      dirtyChunks.clear();
      return;
    }
    WorldServer worldServer = (WorldServer) world;
    long now = world.getTotalWorldTime();
    LongLinkedOpenHashSet toSend = ignoreResendWindow ? changedChunks : dirtyChunks;
    LongIterator it = toSend.iterator();
    while (it.hasNext()) {
      long chunkCoord = it.nextLong();
      long last = lastSentTick.get(chunkCoord);
      if (!ignoreResendWindow && last != -1L && now - last < CHUNK_RESEND_TICKS) {
        continue;
      }
      int cx = (int) chunkCoord;
      int cz = (int) (chunkCoord >> 32);
      Chunk chunk = worldServer.getChunkProvider().loadedChunks.get(chunkCoord);
      if (chunk != null) {
        chunk.markDirty();
        PlayerChunkMapEntry entry = worldServer.getPlayerChunkMap().getEntry(cx, cz);
        if (entry != null && entry.isSentToPlayers()) {
          for (EntityPlayerMP player : entry.getWatchingPlayers()) {
            entry.sendToPlayer(player);
          }
        }
      }
      lastSentTick.put(chunkCoord, now);
      if (!ignoreResendWindow) {
        it.remove();
      }
    }
    if (ignoreResendWindow) {
      changedChunks.clear();
      dirtyChunks.clear();
      lastSentTick.clear();
    }
  }

  private boolean cantReplaceBlock(Coord coord, boolean fillAir, boolean replaceSolid) {
    return isIrreplaceableBlock(coord)
        || cantReplaceAir(coord, fillAir)
        || cantReplaceSolids(coord, replaceSolid);
  }

  private boolean isIrreplaceableBlock(Coord coord) {
    return IRREPLACEABLE_BLOCKS.contains(getBlockStateAt(coord).getBlock());
  }

  private boolean cantReplaceAir(Coord coord, boolean fillAir) {
    return !fillAir && isAirBlock(coord);
  }

  private boolean cantReplaceSolids(Coord coord, boolean replaceSolid) {
    return !replaceSolid && isSolidBlock(coord);
  }

  @Override
  public boolean isAirBlock(Coord coord) {
    scratchPos.setPos(coord.getX(), coord.getY(), coord.getZ());
    Chunk chunk = getChunk(scratchPos);
    IBlockState state = chunk.getBlockState(scratchPos);
    return state.getBlock().isAir(state, world, scratchPos);
  }

  @Override
  public long getSeed() {
    return world.getSeed();
  }

  @Override
  public void fillDown(Coord origin, BlockBrush blocks) {
    Coord cursor = origin.copy();

    while (!isOpaqueCubeBlock(cursor) && cursor.getY() > 1) {
      blocks.stroke(this, cursor);
      cursor.down();
    }
  }

  public TileEntity getTileEntity(Coord pos) {
    return world.getTileEntity(BlockPosMapper1_12.map(pos));
  }

  @Override
  public boolean isValidGroundBlock(Coord coord) {
    return validGroundBlocks.contains(getBlockStateAt(coord).getMaterial());
  }

  @Override
  public Map<BlockType, Integer> getStats() {
    Map<BlockType, Integer> map = new EnumMap<>(BlockType.class);
    BlockType[] types = BlockType.values();
    for (int i = 0; i < stats.length; i++) {
      if (stats[i] > 0) {
        map.put(types[i], stats[i]);
      }
    }
    return map;
  }

  @Override
  public boolean isValidPosition(SingleBlockBrush block, Coord coord) {
    try {
      return BlockMapper1_12.map(block).getBlock().canPlaceBlockOnSide(world, BlockPosMapper1_12.map(coord), DirectionMapper1_12.map(block.getFacing()));
    } catch (CouldNotMapBlockException e) {
      logger.info(e);
      return false;
    }
  }

  @Override
  public Coord findNearestStructure(VanillaStructure type, Coord coord, int radius) {
    // Bounded scan; getNearestStructurePos searches outward without a limit.
    return VanillaStructureScanner.findNearest(world, type, coord, radius);
  }

  private void setColorIfBed(Coord coord, SingleBlockBrush singleBlockBrush) {
    TileEntity tileEntity = getTileEntity(coord);
    if (!singleBlockBrush.isBlockOfType(BlockType.BED)) {
      return;
    }
    if (!(tileEntity instanceof TileEntityBed bed) || !(singleBlockBrush instanceof BedBlock bedBlock)) {
      logger.error("Failed to paint bed at position {}. Current block at position is {}.", coord, getBlockStateAt(coord));
      return;
    }

    bed.setColor(ColoredBlockMapper1_12.toEnumDyeColor(bedBlock.getColor()));
  }

  @Override
  public void setItem(Coord coord, int slot, RldItemStack itemStack) {
    TileEntity tileEntity = getTileEntity(coord);
    if (!(tileEntity instanceof IInventory inventory)) {
      setItemInHandler(coord, tileEntity, slot, itemStack);
      return;
    }
    ItemStack forgeItemStack = null;
    try {
      forgeItemStack = new ItemMapper1_12().map(itemStack);
    } catch (CouldNotMapItemException e) {
      logger.error(e);
    }
    if (forgeItemStack == null) {
      return;
    }

    try {
      inventory.setInventorySlotContents(slot, forgeItemStack);
      tileEntity.markDirty();
    } catch (NullPointerException nullPointerException) {
      logger.error("Could not place item {} at position {}. BlockState at pos: {}.", forgeItemStack, coord, getBlockStateAt(coord));
    }
  }

  @Override
  public void setFlowerPotContent(Coord coord, PlantType choice) {
    if (!(getTileEntity(coord) instanceof TileEntityFlowerPot flowerPot)) {
      return;
    }

    try {
      ItemStack flowerItem = new PlantMapper1_12().map(new Plant(choice));
      flowerPot.setItemStack(flowerItem);
    } catch (CouldNotMapItemException e) {
      logger.error(e);
    }
  }

  /** Item-handler tiles that are not IInventory (e.g. Charm's bookshelf chest). */
  private static net.minecraftforge.items.IItemHandler itemHandlerOf(TileEntity tile) {
    if (tile == null) {
      return null;
    }
    return tile.getCapability(net.minecraftforge.items.CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, null);
  }

  private void setItemInHandler(Coord coord, TileEntity tile, int slot, RldItemStack itemStack) {
    net.minecraftforge.items.IItemHandler handler = itemHandlerOf(tile);
    if (!(handler instanceof net.minecraftforge.items.IItemHandlerModifiable modifiable)
        || slot < 0 || slot >= handler.getSlots()) {
      return;
    }
    try {
      ItemStack forgeItemStack = new ItemMapper1_12().map(itemStack);
      if (forgeItemStack != null) {
        modifiable.setStackInSlot(slot, forgeItemStack);
        tile.markDirty();
      }
    } catch (CouldNotMapItemException e) {
      logger.error(e);
    }
  }

  @Override
  public void setLootTable(Coord coord, String table) {
    if (getTileEntity(coord) instanceof TileEntityChest chest) {
      chest.setLootTable(new ResourceLocation(table), getSeed(coord));
    }
  }

  @Override
  public int getCapacity(TreasureChest treasureChest) {
    TileEntity tileEntity = getTileEntity(treasureChest.getCoord());
    if (!(tileEntity instanceof TileEntityLockableLoot lockableLoot)) {
      net.minecraftforge.items.IItemHandler handler = itemHandlerOf(tileEntity);
      return handler == null ? 0 : handler.getSlots();
    }
    return lockableLoot.getSizeInventory();
  }

  @Override
  public boolean isEmptySlot(TreasureChest treasureChest, int slot) {
    TileEntity tile = getTileEntity(treasureChest.getCoord());
    if (tile instanceof TileEntityLockableLoot lockableLoot) {
      return lockableLoot.getStackInSlot(slot).isEmpty();
    }
    net.minecraftforge.items.IItemHandler handler = itemHandlerOf(tile);
    return handler == null || handler.getStackInSlot(slot).isEmpty();
  }

  @Override
  public void generateSpawner(Spawner spawner, Coord cursor) {
    Coord pos = cursor.copy();

    spawner.stroke(this, pos);

    if (!(getTileEntity(pos) instanceof TileEntityMobSpawner tileEntity)) {
      return;
    }

    NBTTagCompound nbt = new NBTTagCompound();
    nbt.setInteger("x", pos.getX());
    nbt.setInteger("y", pos.getY());
    nbt.setInteger("z", pos.getZ());

    nbt.setTag("SpawnPotentials", SpawnPotentialMapper1_12.mapToNbt(spawner.getPotentials(), getRandom(), getLevel(pos.getY())));

    MobSpawnerBaseLogic spawnerLogic = tileEntity.getSpawnerBaseLogic();
    spawnerLogic.readFromNBT(nbt);
    spawnerLogic.updateSpawner();
    tileEntity.markDirty();
  }

  @Override
  public TreasureManager getTreasureManager() {
    return treasureManager;
  }

  @Override
  public int getDimension() {
    return world.provider.getDimension();
  }

  @Override
  public boolean isBiomeTypeAt(BiomeTag biomeTag, Coord coord) {
    return BiomeDictionary.hasType(getBiomeAt(coord), BiomeTagMapper1_12.toBiomeDictionaryType(biomeTag));
  }

  @Override
  public String getBiomeName(Coord coord) {
    ResourceLocation registryName = getBiomeAt(coord).getRegistryName();
    if (Optional.ofNullable(registryName).isPresent()) {
      return registryName.toString();
    }
    // TODO: Consider if returning empty string is appropriate, or default biome instead
    return "";
  }

  @Override
  public List<String> getBiomeTagNames(Coord pos) {
    return BiomeDictionary.getTypes(getBiomeAt(pos)).stream()
        .map(type -> type.getName() + " ")
        .toList();
  }

  @Override
  public ModLoader getModLoader() {
    return modLoader;
  }

  @Override
  public boolean activateRandomPortal(Coord inner, String randomPortalsGroupId) {
    return com.github.fnar.minecraft.compat.RandomPortalsActivator1_12.activate(world, inner, randomPortalsGroupId);
  }

  @Override
  public void mergeTileEntityPipeConnections(
      Coord coord,
      int north,
      int south,
      int east,
      int west,
      int up,
      int down
  ) {
    if (world == null || world.isRemote || coord == null) {
      return;
    }
    TileEntity tile = getTileEntity(coord);
    if (tile == null) {
      return;
    }
    NBTTagCompound nbt = tile.writeToNBT(new NBTTagCompound());
    nbt.setByte("north", (byte) north);
    nbt.setByte("south", (byte) south);
    nbt.setByte("east", (byte) east);
    nbt.setByte("west", (byte) west);
    nbt.setByte("up", (byte) up);
    nbt.setByte("down", (byte) down);
    tile.readFromNBT(nbt);
    tile.markDirty();
  }

  @Override
  public void initAstralCollectorCrystal(Coord coord) {
    if (world == null || world.isRemote || coord == null) {
      return;
    }
    TileEntity tile = getTileEntity(coord);
    if (tile == null) {
      logger.warn("No tile entity at {} to initialise as an Astral Sorcery collector crystal", coord);
      return;
    }
    if (com.github.fnar.minecraft.compat.AstralCollectorCrystal1_12.initialize(tile, getRandom())) {
      syncTile(coord, tile);
    }
  }

  @Override
  public boolean configureDisappearingSpawner(Coord coord, String entityId, int count, int activatingRange) {
    if (world == null || world.isRemote || coord == null) {
      return false;
    }
    TileEntity tile = getTileEntity(coord);
    if (tile == null) {
      logger.warn("No tile entity at {} to configure as a disappearing spawner", coord);
      return false;
    }
    boolean configured = com.github.fnar.minecraft.compat.DungeonAdditionsSpawner1_12
        .configure(tile, entityId, count, activatingRange);
    if (configured) {
      syncTile(coord, tile);
    }
    return configured;
  }

  @Override
  public boolean placeGlassItemFrame(Coord coord, Direction facing, RldItemStack item) {
    if (world == null || world.isRemote || coord == null || facing == null || item == null) {
      return false;
    }
    ItemStack stack;
    try {
      stack = new ItemMapper1_12().map(item);
    } catch (CouldNotMapItemException e) {
      logger.error(e);
      return false;
    }
    if (stack == null || stack.isEmpty()) {
      return false;
    }
    net.minecraft.util.EnumFacing enumFacing;
    if (facing == Direction.UP) {
      enumFacing = net.minecraft.util.EnumFacing.UP;
    } else if (facing == Direction.DOWN) {
      enumFacing = net.minecraft.util.EnumFacing.DOWN;
    } else {
      // Horizontal: by the actual translation, not DirectionMapper1_12's inverted blocks.
      Coord step = coord.copy().translate(facing);
      enumFacing = net.minecraft.util.EnumFacing.getFacingFromVector(
          step.getX() - coord.getX(), 0, step.getZ() - coord.getZ());
    }
    return com.github.fnar.minecraft.compat.QuarkGlassItemFrame1_12
        .place(world, BlockPosMapper1_12.map(coord), enumFacing, stack);
  }

  @Override
  public void setThaumcraftWallBanner(Coord coord, Direction facing) {
    if (world == null || world.isRemote || coord == null || facing == null) {
      return;
    }
    TileEntity tile = getTileEntity(coord);
    if (tile == null) {
      logger.warn("No tile entity at {} to set up as a Thaumcraft wall banner", coord);
      return;
    }
    // Thaumcraft's own placement code stores the clicked wall face: south 0, west 4, north 8, east 12.
    Coord step = coord.copy().translate(facing);
    int dx = step.getX() - coord.getX();
    int dz = step.getZ() - coord.getZ();
    byte rotation = dz > 0 ? 0 : dz < 0 ? (byte) 8 : dx < 0 ? (byte) 4 : (byte) 12;
    try {
      tile.getClass().getMethod("setBannerFacing", byte.class).invoke(tile, rotation);
      tile.getClass().getMethod("setWall", boolean.class).invoke(tile, true);
    } catch (ReflectiveOperationException e) {
      NBTTagCompound nbt = tile.writeToNBT(new NBTTagCompound());
      nbt.setByte("facing", rotation);
      nbt.setBoolean("wall", true);
      tile.readFromNBT(nbt);
    }
    tile.markDirty();
    syncTile(coord, tile);
  }

  @Override
  public void setBotaniaPoolMana(Coord coord, int mana) {
    if (world == null || world.isRemote || coord == null) {
      return;
    }
    TileEntity tile = getTileEntity(coord);
    if (tile == null) {
      return;
    }
    NBTTagCompound nbt = tile.writeToNBT(new NBTTagCompound());
    nbt.setInteger("mana", mana);
    tile.readFromNBT(nbt);
    tile.markDirty();
  }

  @Override
  public void setBotaniaSpecialFlower(Coord coord, String subTileName, Coord collector) {
    if (world == null || world.isRemote || coord == null || subTileName == null || subTileName.isEmpty()) {
      return;
    }
    TileEntity tile = getTileEntity(coord);
    if (tile == null) {
      return;
    }
    NBTTagCompound nbt = tile.writeToNBT(new NBTTagCompound());
    nbt.setString("subTileName", subTileName);
    if (!nbt.hasKey("subTileCmp")) {
      nbt.setTag("subTileCmp", new NBTTagCompound());
    }
    NBTTagCompound sub = nbt.getCompoundTag("subTileCmp");
    if (collector == null) {
      sub.setInteger("collectorY", -1);
    } else {
      sub.setInteger("collectorX", collector.getX());
      sub.setInteger("collectorY", collector.getY());
      sub.setInteger("collectorZ", collector.getZ());
    }
    tile.readFromNBT(nbt);
    tile.markDirty();
  }

  @Override
  public void setBotaniaSpreaderRotation(Coord coord, float rotationX, float rotationY) {
    if (world == null || world.isRemote || coord == null) {
      return;
    }
    TileEntity tile = getTileEntity(coord);
    if (tile == null) {
      return;
    }
    NBTTagCompound nbt = tile.writeToNBT(new NBTTagCompound());
    nbt.setFloat("rotationX", rotationX);
    nbt.setFloat("rotationY", rotationY);
    tile.readFromNBT(nbt);
    tile.markDirty();
  }

  @Override
  public void setTileEntityString(Coord coord, String key, String value) {
    if (world == null || world.isRemote || coord == null || key == null || value == null) {
      return;
    }
    BlockPos pos = BlockPosMapper1_12.map(coord);
    TileEntity tile = getTileEntity(coord);
    if (tile == null) {
      IBlockState state = world.getBlockState(pos);
      Block block = state.getBlock();
      if (!block.hasTileEntity(state)) {
        return;
      }
      tile = block.createTileEntity(world, state);
      if (tile == null) {
        return;
      }
      world.setTileEntity(pos, tile);
    }
    // Bewitchment's statue tile writes `name` in writeToNBT. A null name throws,
    // so the field has to be set before any NBT round-trip or the client renderer crashes.
    assignStringField(tile, key, value);
    NBTTagCompound nbt = new NBTTagCompound();
    try {
      tile.writeToNBT(nbt);
    } catch (RuntimeException ignored) {
      nbt.setString(key, value);
      tile.readFromNBT(nbt);
      assignStringField(tile, key, value);
    }
    syncTile(coord, tile);
  }

  @Override
  public void setItemHandlerStack(Coord coord, int inventoryIndex, RldItemStack itemStack) {
    if (world == null || world.isRemote || coord == null || itemStack == null || inventoryIndex < 0) {
      return;
    }
    TileEntity tile = getTileEntity(coord);
    if (tile == null) {
      return;
    }
    ItemStack forgeStack;
    try {
      forgeStack = new ItemMapper1_12().map(itemStack);
    } catch (CouldNotMapItemException e) {
      logger.error(e);
      return;
    }
    if (forgeStack == null || forgeStack.isEmpty()) {
      return;
    }
    NBTTagCompound itemTag = new NBTTagCompound();
    forgeStack.writeToNBT(itemTag);
    itemTag.setByte("Slot", (byte) 0);
    NBTTagList items = new NBTTagList();
    items.appendTag(itemTag);
    NBTTagCompound handler = new NBTTagCompound();
    handler.setInteger("Size", 1);
    handler.setTag("Items", items);

    NBTTagCompound nbt = new NBTTagCompound();
    tile.writeToNBT(nbt);
    nbt.setTag("inventory_" + inventoryIndex, handler);
    tile.readFromNBT(nbt);
    syncTile(coord, tile);
  }

  private static void assignStringField(TileEntity tile, String key, String value) {
    Class<?> type = tile.getClass();
    while (type != null && type != Object.class) {
      try {
        Field field = type.getDeclaredField(key);
        if (field.getType() != String.class) {
          return;
        }
        field.setAccessible(true);
        field.set(tile, value);
        return;
      } catch (NoSuchFieldException ignored) {
        type = type.getSuperclass();
      } catch (IllegalAccessException ignored) {
        return;
      }
    }
  }

  private void syncTile(Coord coord, TileEntity tile) {
    tile.markDirty();
    BlockPos pos = BlockPosMapper1_12.map(coord);
    IBlockState state = world.getBlockState(pos);
    world.notifyBlockUpdate(pos, state, state, 3);
  }

  public Biome getBiomeAt(Coord coord) {
    return world.getBiome(BlockPosMapper1_12.map(coord));
  }

  @Override
  public void generateWaystone(Coord pos) {
    generateWaystone(pos, getOrCreateDungeonWaystoneName(pos), Direction.NORTH);
  }

  @Override
  public void generateWaystone(Coord pos, Direction facing) {
    generateWaystone(pos, getOrCreateDungeonWaystoneName(pos), facing);
  }

  @Override
  public void generateWaystone(Coord pos, String name, Direction facing) {
    if (!net.minecraftforge.fml.common.Loader.isModLoaded("waystones")) {
      return;
    }
    try {
      net.minecraft.block.Block waystoneBlock = net.minecraft.block.Block.getBlockFromName("waystones:waystone");
      if (waystoneBlock == null) {
        return;
      }

      // Waystones 1.12 is a 2-high block: BASE=true (meta bit 8) on the lower half,
      // BASE=false on the upper half. Meta 0 alone places only a dummy top half.
      BlockPos basePos = BlockPosMapper1_12.map(pos);
      BlockPos topPos = basePos.up();
      int facingIndex = waystoneFacingIndex(facing);
      IBlockState baseState = waystoneBlock.getStateFromMeta(8 | facingIndex);
      IBlockState topState = waystoneBlock.getStateFromMeta(facingIndex);

      world.setBlockToAir(basePos);
      world.setBlockToAir(topPos);
      world.setBlockState(basePos, baseState, 2);
      world.setBlockState(topPos, topState, 2);

      TileEntity tile = world.getTileEntity(basePos);
      if (tile != null) {
        String waystoneName = (name == null || name.isEmpty())
            ? getOrCreateDungeonWaystoneName(pos)
            : name;
        NBTTagCompound nbt = tile.writeToNBT(new NBTTagCompound());
        nbt.setString("WaystoneName", waystoneName);
        nbt.setBoolean("WasGenerated", true);
        nbt.setBoolean("IsGlobal", false);
        nbt.setBoolean("IsDummy", false);
        tile.readFromNBT(nbt);
        tile.markDirty();
        world.notifyBlockUpdate(basePos, baseState, baseState, 3);
      }
    } catch (Throwable t) {
      logger.warn("Failed to generate Waystone at {}: {}", pos, t.getMessage());
    }
  }

  @Override
  public String getOrCreateDungeonWaystoneName() {
    return getOrCreateDungeonWaystoneName(null);
  }

  @Override
  public String getOrCreateDungeonWaystoneName(Coord at) {
    if (dungeonWaystoneName == null) {
      dungeonWaystoneName = chooseWaystoneName(at);
    }
    return dungeonWaystoneName;
  }

  @Override
  public void clearDungeonWaystoneName() {
    dungeonWaystoneName = null;
  }

  @Override
  public void setDungeonOccupancy(java.util.function.BiPredicate<Coord, Integer> occupiedAbove) {
    this.dungeonOccupancy = occupiedAbove;
  }

  @Override
  public boolean isOccupiedByDungeonAbove(Coord coord, int level) {
    java.util.function.BiPredicate<Coord, Integer> occupancy = dungeonOccupancy;
    return occupancy != null && occupancy.test(coord, level);
  }

  private String chooseWaystoneName(Coord at) {
    int x = at != null ? at.getX() : 0;
    int y = at != null ? at.getY() : 64;
    int z = at != null ? at.getZ() : 0;
    int dimension = world.provider.getDimension();
    long seed = getSeed();
    for (int attempt = 0; attempt < NAME_ATTEMPTS; attempt++) {
      Random nameRandom = new Random(Objects.hash(seed, dimension, x, y, z, attempt));
      String full = givenName(at, nameRandom) + " " + WAYSTONE_SUFFIXES[nameRandom.nextInt(WAYSTONE_SUFFIXES.length)];
      if (isDungeonWaystoneNameTaken(full)) {
        continue;
      }
      claimDungeonWaystoneName(full);
      return full;
    }
    String fallback = "Eniko " + WAYSTONE_SUFFIXES[Math.floorMod(Objects.hash(seed, x, z), WAYSTONE_SUFFIXES.length)]
        + " " + Math.floorMod(Objects.hash(dimension, x, z), 1000);
    claimDungeonWaystoneName(fallback);
    return fallback;
  }

  private String givenName(Coord at, Random nameRandom) {
    String name = null;
    try {
      BlockPos samplePos = at != null
          ? BlockPosMapper1_12.map(at)
          : new BlockPos(0, 64, 0);
      Biome biome = world.getBiome(samplePos);
      Class<?> nameGenClass = Class.forName("net.blay09.mods.waystones.worldgen.NameGenerator");
      java.lang.reflect.Method getMethod = nameGenClass.getMethod("get", World.class);
      Object nameGen = getMethod.invoke(null, world);
      java.lang.reflect.Method getNameMethod = nameGenClass.getMethod("getName", BlockPos.class, int.class, Biome.class, Random.class);
      name = (String) getNameMethod.invoke(nameGen, samplePos, world.provider.getDimension(), biome, nameRandom);
    } catch (Throwable e) {
      logger.info("Could not invoke Waystones NameGenerator via reflection: {}", e.getMessage());
    }

    if (name != null && name.contains(" ")) {
      name = name.split(" ")[0];
    }
    if (name == null || name.isEmpty()) {
      name = "Eniko";
    }
    return name;
  }

  private boolean isDungeonWaystoneNameTaken(String name) {
    if (USED_DUNGEON_WAYSTONE_NAMES.contains(waystoneNameKey(name))) {
      return true;
    }
    Set<String> usedByWaystones = waystoneUsedNames();
    return usedByWaystones != null && usedByWaystones.contains(name);
  }

  private void claimDungeonWaystoneName(String name) {
    USED_DUNGEON_WAYSTONE_NAMES.add(waystoneNameKey(name));
    Set<String> usedByWaystones = waystoneUsedNames();
    if (usedByWaystones == null) {
      return;
    }
    usedByWaystones.add(name);
    markWaystoneNamesDirty();
  }

  private String waystoneNameKey(String name) {
    return getSeed() + ":" + world.provider.getDimension() + ":" + name.toLowerCase(Locale.ROOT);
  }

  @SuppressWarnings("unchecked")
  private Set<String> waystoneUsedNames() {
    try {
      Class<?> nameGenClass = Class.forName("net.blay09.mods.waystones.worldgen.NameGenerator");
      Object nameGen = nameGenClass.getMethod("get", World.class).invoke(null, world);
      java.lang.reflect.Field usedNames = nameGenClass.getDeclaredField("usedNames");
      usedNames.setAccessible(true);
      return (Set<String>) usedNames.get(nameGen);
    } catch (Throwable e) {
      return null;
    }
  }

  private void markWaystoneNamesDirty() {
    try {
      Class<?> nameGenClass = Class.forName("net.blay09.mods.waystones.worldgen.NameGenerator");
      Object nameGen = nameGenClass.getMethod("get", World.class).invoke(null, world);
      try {
        nameGenClass.getMethod("markDirty").invoke(nameGen);
      } catch (NoSuchMethodException ignored) {
        nameGenClass.getMethod("func_76185_a").invoke(nameGen);
      }
    } catch (Throwable e) {
      logger.info("Could not mark Waystones names dirty: {}", e.getMessage());
    }
  }

  private static int waystoneFacingIndex(Direction facing) {
    if (facing == null) {
      return net.minecraft.util.EnumFacing.NORTH.getIndex();
    }
    switch (facing) {
      case SOUTH:
        return net.minecraft.util.EnumFacing.SOUTH.getIndex();
      case WEST:
        return net.minecraft.util.EnumFacing.WEST.getIndex();
      case EAST:
        return net.minecraft.util.EnumFacing.EAST.getIndex();
      default:
        return net.minecraft.util.EnumFacing.NORTH.getIndex();
    }
  }

  @Override
  public void registerDungeonStructure(Coord origin, List<DungeonLevel> levels) {
    if (world == null || world.isRemote || origin == null) {
      return;
    }
    List<RoguelikeDungeonSavedData.DungeonBoundingBox> boxes = new ArrayList<>();
    int roofY = findTowerRoofY(origin);
    int entranceFloorY = levelZeroEntranceFloorY(levels, origin);
    int towerMaxY = Math.max(roofY + 2, entranceFloorY);
    boxes.add(new RoguelikeDungeonSavedData.DungeonBoundingBox(
        origin.getX() - TOWER_RADIUS, entranceFloorY, origin.getZ() - TOWER_RADIUS,
        origin.getX() + TOWER_RADIUS, towerMaxY, origin.getZ() + TOWER_RADIUS,
        -1
    ));

    if (levels != null) {
      for (int i = 0; i < levels.size(); i++) {
        DungeonLevel level = levels.get(i);
        if (level == null || level.getLayout() == null) {
          continue;
        }
        List<Bounded> layoutBoxes = level.getLayout().getBoundingBoxes();
        if (layoutBoxes == null) {
          continue;
        }
        DungeonNode entrance = i == 0 ? level.getLayout().getStart() : null;
        for (Bounded box : layoutBoxes) {
          if (box == null || box == entrance || box.getStart() == null || box.getEnd() == null) {
            continue;
          }
          int minX = Math.min(box.getStart().getX(), box.getEnd().getX());
          int maxX = Math.max(box.getStart().getX(), box.getEnd().getX());
          int minY = Math.min(box.getStart().getY(), box.getEnd().getY()) - 1;
          int maxY = Math.max(box.getStart().getY(), box.getEnd().getY()) + 4;
          int minZ = Math.min(box.getStart().getZ(), box.getEnd().getZ());
          int maxZ = Math.max(box.getStart().getZ(), box.getEnd().getZ());
          boxes.add(new RoguelikeDungeonSavedData.DungeonBoundingBox(
              minX, minY, minZ, maxX, maxY, maxZ, i));
        }
      }
    }

    RoguelikeDungeonSavedData.get(world).addDungeonBoxes(boxes);
    logger.info("Registered {} Roguelike dungeon structure boxes at {}", boxes.size(), origin);
  }

  /**
   * Highest non-air block near the tower center. The stair shaft itself is air, so a few
   * neighboring columns are scanned to catch the roof.
   */
  private int findTowerRoofY(Coord origin) {
    int top = origin.getY();
    int worldTop = world.getActualHeight() - 1;
    for (int dx = -2; dx <= 2; dx++) {
      for (int dz = -2; dz <= 2; dz++) {
        for (int y = worldTop; y > origin.getY(); y--) {
          if (!isAirBlock(new Coord(origin.getX() + dx, y, origin.getZ() + dz))) {
            if (y > top) {
              top = y;
            }
            break;
          }
        }
      }
    }
    if (top <= origin.getY()) {
      return origin.getY() + 40;
    }
    return top;
  }

  private static int levelZeroEntranceFloorY(List<DungeonLevel> levels, Coord origin) {
    if (levels != null && !levels.isEmpty() && levels.get(0) != null && levels.get(0).getLayout() != null) {
      DungeonNode entrance = levels.get(0).getLayout().getStart();
      if (entrance != null && entrance.getStart() != null) {
        return entrance.getStart().getY();
      }
    }
    return origin.getY() - 1;
  }

  @Override
  public Coord findNearestPlacedRoguelikeDungeon(Coord from) {
    if (world == null || world.isRemote || from == null) {
      return null;
    }
    BlockPos nearest = RoguelikeDungeonSavedData.get(world)
        .findNearestPlacedDungeon(BlockPosMapper1_12.map(from));
    return nearest == null ? null : BlockPosMapper1_12.map(nearest);
  }

  @Override
  public Coord findNearestRoguelikeDungeon(Coord from) {
    if (world == null || world.isRemote || from == null) {
      return null;
    }
    return Dungeon.locateAndEnsureNearest(
        this,
        from,
        new StructureGenerationEvent(world, getDimension()),
        new StructurePartsGenerationEvent(world, getDimension()));
  }

  @Override
  public Coord getRoguelikeDungeonInChunk(int chunkX, int chunkZ) {
    if (world == null || world.isRemote) {
      return null;
    }
    BlockPos tower = RoguelikeDungeonSavedData.get(world).findTowerInChunk(chunkX, chunkZ);
    return tower == null ? null : BlockPosMapper1_12.map(tower);
  }

  @Override
  public boolean hasQueuedDungeonInChunk(int chunkX, int chunkZ) {
    return DungeonGenerationScheduler.hasJobInChunk(world, chunkX, chunkZ);
  }

  @Override
  public String toString() {
    return getStats().entrySet().stream()
        .map(pair -> pair.getKey().toString() + ": " + pair.getValue() + "\n")
        .collect(Collectors.joining());
  }

}
