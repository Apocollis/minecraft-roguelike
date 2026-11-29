package greymerk.roguelike.dungeon;

import com.github.fnar.minecraft.block.BlockType;
import com.github.fnar.roguelike.events.GenerationEvents;
import com.github.fnar.roguelike.events.GenerationPartsEvent;
import com.github.fnar.util.ReportThisIssueException;
import com.github.fnar.util.TimedCallable;
import com.github.fnar.util.TimedTask;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.IntStream;

import greymerk.roguelike.config.RogueConfig;
import greymerk.roguelike.dungeon.settings.DungeonSettings;
import greymerk.roguelike.dungeon.settings.SettingIdentifier;
import greymerk.roguelike.dungeon.settings.SettingsRandom;
import greymerk.roguelike.dungeon.settings.SettingsResolver;
import greymerk.roguelike.dungeon.settings.SpawnCriteria;
import greymerk.roguelike.dungeon.towers.TowerType;
import greymerk.roguelike.theme.Theme;
import greymerk.roguelike.worldgen.Bounded;
import greymerk.roguelike.worldgen.ChunkArea;
import greymerk.roguelike.worldgen.ChunkFootprint;
import greymerk.roguelike.worldgen.Coord;
import greymerk.roguelike.worldgen.VanillaStructure;
import greymerk.roguelike.worldgen.WorldEditor;
import greymerk.roguelike.worldgen.filter.Filter;
import greymerk.roguelike.worldgen.shapes.RectSolid;

import static java.lang.Math.PI;
import static java.lang.Math.cos;
import static java.lang.Math.sin;

public class Dungeon {

  public static final int NUM_LAYERS = 10;
  public static final int VERTICAL_SPACING = 10;
  /** Horizontal radius around the origin kept free for the entrance tower; an estimate, not read from the tower type. */
  public static final int TOWER_CLEARANCE = 12;
  public static final int TOPLEVEL = 50;
  public static final int CHUNK_SIZE = 16;
  public static final int BOTTOM_OF_WORLD_HEIGHT = 5;
  private static final int TOWER_FOOTPRINT_CHUNKS = 4;

  public static final String MOD_ID = "roguelike";
  private static final Logger logger = LogManager.getLogger(MOD_ID);

  private Coord origin;
  private final List<DungeonLevel> levels = new ArrayList<>();
  private final WorldEditor editor;

  private static GenerationEvents generationEvents;
  private static GenerationPartsEvent generationPartsEvents;

  public Dungeon(WorldEditor editor) {
    this.editor = editor;
    try {
      RogueConfig.reload(false);
    } catch (Exception e) {
      // do nothing
    }
  }

  public static void generateInChunkIfPossible(WorldEditor editor, int chunkX, int chunkZ, GenerationEvents structureEvenBus, GenerationPartsEvent partsEventBus) {
    generationEvents = structureEvenBus;
    generationPartsEvents = partsEventBus;
    if (!isDungeonChunk(editor, chunkX, chunkZ)) {
      return;
    }
    new TimedTask("Dungeon.generateInChunk()", () -> generateInChunk(editor, chunkX, chunkZ)).run();
  }

  private static void generateInChunk(WorldEditor editor, int chunkX, int chunkZ) {
    logger.info("Trying to spawn dungeon at chunkX {} and chunkZ {}...", chunkX, chunkZ);
    Dungeon dungeon = new Dungeon(editor);
    Optional<Coord> coord = new TimedCallable<>("Dungeon.selectLocation()", () -> dungeon.selectLocation(editor.getRandom(), chunkX * CHUNK_SIZE, chunkZ * CHUNK_SIZE)).call();
    if (!coord.isPresent()) {
      return;
    }

    Optional<DungeonSettings> settings = dungeon.getDungeonSettingsMaybe(coord.get());
    if (!settings.isPresent()) {
      return;
    }

    if (generationEvents.eventSuggest(settings.get().getId(), coord.get())) {
      dungeon.timedGenerate(settings.get(), coord.get());
    }
  }

  public static boolean isDungeonChunk(WorldEditor editor, int chunkX, int chunkZ) {
    if (!RogueConfig.DUNGEONS_SPAWN_ENABLED.getBoolean()) {
      return false;
    }
    if (!SpawnCriteria.isValidDimension(editor.getDimension())) {
      return false;
    }
    // When classic generation is enabled, use legacy random spawn rules
    if (RogueConfig.ENABLE_CLASSIC_GENERATION.getBoolean()) {
      return isSpawnFrequencyHit(chunkX, chunkZ)
          && isSpawnChanceHit(chunkX, chunkZ);
    }
    // Default: Use grid spawning
    return isGridSpawnHit(editor, chunkX, chunkZ);
  }

  private static boolean isSpawnFrequencyHit(int chunkX, int chunkZ) {
    int frequency = getSpawnFrequency();
    return chunkX % frequency == 0
        && chunkZ % frequency == 0;
  }

  private static int getSpawnFrequency() {
    return 3 * Math.max(2, RogueConfig.DUNGEONS_SPAWN_FREQUENCY.getInt());
  }

  private static boolean isSpawnChanceHit(int chunkX, int chunkZ) {
    double spawnChance = RogueConfig.DUNGEONS_SPAWN_CHANCE.getDouble();
    Random rand = new Random(Objects.hash(chunkX, chunkZ, 31));
    return rand.nextFloat() < spawnChance;
  }

  private static boolean isGridSpawnHit(WorldEditor editor, int chunkX, int chunkZ) {
    int minSpacing = RogueConfig.GRID_MIN_CHUNK_DISTANCE.getInt();
    int maxSpacing = RogueConfig.GRID_MAX_CHUNK_DISTANCE.getInt();
    if (minSpacing >= maxSpacing) {
      maxSpacing = minSpacing + 1;
    }
    if (maxSpacing <= 0) maxSpacing = 32;

    int gridX = chunkX < 0 ? (chunkX - maxSpacing + 1) / maxSpacing : chunkX / maxSpacing;
    int gridZ = chunkZ < 0 ? (chunkZ - maxSpacing + 1) / maxSpacing : chunkZ / maxSpacing;

    long seed = editor.getSeed();
    Random rand = new Random(
        gridX * 341873128712L +
        gridZ * 132897987541L +
        seed +
        RogueConfig.GRID_SEED_OFFSET.getInt()
    );

    int offsetMax = maxSpacing - minSpacing;
    if (offsetMax <= 0) offsetMax = 1;

    int offsetX = rand.nextInt(offsetMax);
    int offsetZ = rand.nextInt(offsetMax);

    int targetChunkX = gridX * maxSpacing + offsetX;
    int targetChunkZ = gridZ * maxSpacing + offsetZ;

    return chunkX == targetChunkX && chunkZ == targetChunkZ;
  }

  /**
   * Grid dungeon chunks nearest to the player first. Used by {@code /locate}
   * to find a legal placement, then queue generation if that site is not built yet.
   */
  public static List<int[]> collectGridDungeonChunks(long seed, int currentChunkX, int currentChunkZ) {
    int maxSpacing = RogueConfig.GRID_MAX_CHUNK_DISTANCE.getInt();
    if (maxSpacing <= 0) maxSpacing = 32;
    int minSpacing = RogueConfig.GRID_MIN_CHUNK_DISTANCE.getInt();
    if (minSpacing >= maxSpacing) minSpacing = maxSpacing - 1;
    if (minSpacing < 0) minSpacing = 0;
    int offsetMax = maxSpacing - minSpacing;
    if (offsetMax <= 0) offsetMax = 1;

    int currentGridX = currentChunkX < 0 ? (currentChunkX - maxSpacing + 1) / maxSpacing : currentChunkX / maxSpacing;
    int currentGridZ = currentChunkZ < 0 ? (currentChunkZ - maxSpacing + 1) / maxSpacing : currentChunkZ / maxSpacing;

    List<int[]> chunks = new ArrayList<>();
    for (int distance = 0; distance <= 100; distance++) {
      for (int x = -distance; x <= distance; x++) {
        boolean isEdgeX = Math.abs(x) == distance;
        for (int z = -distance; z <= distance; z++) {
          boolean isEdgeZ = Math.abs(z) == distance;
          if (!isEdgeX && !isEdgeZ) continue;

          int cellX = currentGridX + x;
          int cellZ = currentGridZ + z;
          Random rand = new Random(
              cellX * 341873128712L +
              cellZ * 132897987541L +
              seed +
              RogueConfig.GRID_SEED_OFFSET.getInt()
          );
          chunks.add(new int[]{
              cellX * maxSpacing + rand.nextInt(offsetMax),
              cellZ * maxSpacing + rand.nextInt(offsetMax)
          });
        }
      }
    }
    chunks.sort((a, b) -> Double.compare(
        distSq(a[0] - currentChunkX, a[1] - currentChunkZ),
        distSq(b[0] - currentChunkX, b[1] - currentChunkZ)));
    return chunks;
  }

  private static double distSq(int dx, int dz) {
    return (double) dx * dx + (double) dz * dz;
  }

  /**
   * Find the nearest grid dungeon chunk position using spiral search over grid
   * cells, picking the closest dungeon chunk to the player (not merely the
   * first spiral ring entry).
   */
  public static int[] findNearestGridDungeon(long seed, int currentChunkX, int currentChunkZ) {
    List<int[]> chunks = collectGridDungeonChunks(seed, currentChunkX, currentChunkZ);
    return chunks.isEmpty() ? null : chunks.get(0);
  }

  private static final int LOCATE_MAX_SITE_CHECKS = 16;

  /**
   * Nearest legal dungeon: an already-placed tower in a grid cell, a queued job,
   * or the nearest grid site that {@link #canGenerateDungeonHere} accepts.
   * Unbuilt legal sites are queued so {@code /locate} works before the player visits.
   */
  public static Coord locateAndEnsureNearest(
      WorldEditor editor,
      Coord from,
      GenerationEvents events,
      GenerationPartsEvent parts) {
    if (editor == null || from == null) {
      return null;
    }
    if (RogueConfig.ENABLE_CLASSIC_GENERATION.getBoolean()) {
      return editor.findNearestPlacedRoguelikeDungeon(from);
    }

    generationEvents = events;
    generationPartsEvents = parts;

    Dungeon dungeon = new Dungeon(editor);
    int siteChecks = 0;
    int fromChunkX = from.getX() >> 4;
    int fromChunkZ = from.getZ() >> 4;

    for (int[] chunk : collectGridDungeonChunks(editor.getSeed(), fromChunkX, fromChunkZ)) {
      int chunkX = chunk[0];
      int chunkZ = chunk[1];

      Coord placed = editor.getRoguelikeDungeonInChunk(chunkX, chunkZ);
      if (placed != null) {
        return placed;
      }
      if (editor.hasQueuedDungeonInChunk(chunkX, chunkZ)) {
        return chunkCenter(chunkX, chunkZ);
      }
      if (siteChecks >= LOCATE_MAX_SITE_CHECKS) {
        continue;
      }
      siteChecks++;

      Coord center = chunkCenter(chunkX, chunkZ);
      if (!dungeon.canGenerateDungeonHere(center)) {
        logger.info("Locate skipped illegal dungeon site at chunkX {} chunkZ {}.", chunkX, chunkZ);
        continue;
      }
      if (dungeon.queueIfPossible(center, events, parts)) {
        return center;
      }
    }
    return editor.findNearestPlacedRoguelikeDungeon(from);
  }

  private static Coord chunkCenter(int chunkX, int chunkZ) {
    return new Coord((chunkX << 4) + 8, TOPLEVEL, (chunkZ << 4) + 8);
  }

  private boolean queueIfPossible(Coord coord, GenerationEvents events, GenerationPartsEvent parts) {
    generationEvents = events;
    generationPartsEvents = parts;
    Optional<DungeonSettings> settings = getDungeonSettingsMaybe(coord);
    if (!settings.isPresent()) {
      logger.info("Locate found a grid site at {} but no dungeon settings were valid.", coord);
      return false;
    }
    if (events != null && !events.eventSuggest(settings.get().getId(), coord)) {
      return false;
    }
    timedGenerate(settings.get(), coord);
    return true;
  }

  public static int getLevel(int y) {
    // Dynamic level calculation based on TOPLEVEL and VERTICAL_SPACING
    // Level 0 starts at TOPLEVEL (50), each subsequent level is 10 blocks lower
    int level = (TOPLEVEL - y) / VERTICAL_SPACING;
    return Math.clamp(level, 0, NUM_LAYERS - 1);
  }

  public void timedGenerate(DungeonSettings dungeonSettings, Coord coord) {
    DungeonBuildJob job = new DungeonBuildJob(
        editor,
        this,
        dungeonSettings,
        coord,
        generationEvents,
        generationPartsEvents);
    logger.info("Queuing dungeon generation for id {} at {}...", dungeonSettings.getId(), coord);
    editor.enqueueDungeonBuild(job);
  }

  public void generate(DungeonSettings dungeonSettings, Coord coord) {
    new DungeonBuildJob(editor, this, dungeonSettings, coord, generationEvents, generationPartsEvents)
        .runToCompletion();
  }

  void beginBuild(Coord coord, DungeonSettings dungeonSettings) {
    origin = coord.copy().setY(TOPLEVEL);
    levels.clear();
    editor.getOrCreateDungeonWaystoneName(origin);
    int numLevels = dungeonSettings.getNumLevels();
    IntStream.range(0, numLevels)
        .mapToObj(dungeonSettings::getLevelSettings)
        .map(levelSettings -> levelSettings.withDungeonLevelCount(numLevels))
        .map(DungeonLevel::new)
        .forEach(levels::add);
  }

  void postLevelBoundingBoxes(GenerationPartsEvent eventBus, SettingIdentifier id) {
    if (eventBus == null) {
      return;
    }
    for (DungeonLevel level : levels) {
      if (level.layout != null) {
        eventBus.eventParts(id, level.layout.getLevelBoundingBox());
      }
    }
  }

  /**
   * Chunks the build needs. Inner: chunks touched by a layout box, plus the tower area around the
   * origin; this is the write set. The footprint adds a one-chunk margin and populates the whole
   * footprint (loading each chunk's +X/+Z/+XZ neighbours as the vanilla precondition, and also
   * populating any neighbor just outside the footprint that is already loaded unpopulated).
   * Foundation columns stay inside the bottom level's footprint.
   */
  ChunkFootprint getFootprint() {
    Set<Long> all = new LinkedHashSet<>();
    Set<Long> inner = new LinkedHashSet<>();
    ChunkArea.addChunkRadius(inner, origin.getX(), origin.getZ(), TOWER_FOOTPRINT_CHUNKS - 1);
    ChunkArea.addChunkRadius(all, origin.getX(), origin.getZ(), TOWER_FOOTPRINT_CHUNKS);
    for (DungeonLevel level : levels) {
      if (level.layout == null) {
        continue;
      }
      for (Bounded box : level.layout.getBoundingBoxes()) {
        Coord start = box.getStart();
        Coord end = box.getEnd();
        ChunkArea.addBox(inner, start.getX(), start.getZ(), end.getX(), end.getZ(), 0);
        ChunkArea.addBox(all, start.getX(), start.getZ(), end.getX(), end.getZ(), 1);
      }
    }
    return new ChunkFootprint(all, inner);
  }

  private int findGroundY(Coord coord) {
    Coord cursor = coord.copy().setY(RogueConfig.UPPERLIMIT.getInt());
    while (cursor.getY() > RogueConfig.LOWERLIMIT.getInt() && !editor.isValidGroundBlock(cursor)) {
      cursor.down();
    }
    int y = cursor.getY();
    if (y <= RogueConfig.LOWERLIMIT.getInt() || y > 240) {
      return 68;
    }
    return y;
  }


  private Optional<Coord> selectLocation(Random rand, int x, int z) {
    // For grid spawning, center the dungeon at the chunk center
    if (!RogueConfig.ENABLE_CLASSIC_GENERATION.getBoolean()) {
      Coord centered = new Coord(x + 8, 0, z + 8);
      if (canGenerateDungeonHere(centered)) {
        return Optional.of(centered);
      }
      return Optional.empty();
    }
    // Classic random location selection
    int attempts = RogueConfig.DUNGEONS_SPAWN_ATTEMPTS.getInt();
    return IntStream.range(0, attempts)
        .mapToObj(i -> getNearbyCoord(rand, x, z))
        .filter(this::canGenerateDungeonHere)
        .findFirst();
  }

  private static Coord getNearbyCoord(Random random, int x, int z) {
    int distance = random.nextInt(getSpawnRadius());
    double angle = random.nextDouble() * 2 * PI;
    int xOffset = (int) (cos(angle) * distance);
    int zOffset = (int) (sin(angle) * distance);
    return new Coord(x + xOffset, 0, z + zOffset);
  }

  private static int getSpawnRadius() {
    int spawnDiameter = getSpawnFrequency() * CHUNK_SIZE;
    return spawnDiameter / 2;
  }

  public boolean canGenerateDungeonHere(Coord coord) {
    Coord cursor = coord.copy().setY(RogueConfig.UPPERLIMIT.getInt());

    if (!editor.isAirBlock(cursor)
        || !canFindStartingCoord(cursor)
        || !isFreeOverhead(cursor)
        || !isSolidBelow(cursor)) {
      return false;
    }

    return !isTooCloseToStructures(coord);
  }

  private boolean isTooCloseToStructures(Coord coord) {
    Set<VanillaStructure> structuresToCheckDistanceTo = RogueConfig.vanillaStructuresToCheckDistanceTo();
    if (structuresToCheckDistanceTo.isEmpty()) {
      return false;
    }
    Predicate<VanillaStructure> structuresToAvoid = structure -> hasStructureTooCloseBy(coord, structure);
    return structuresToCheckDistanceTo.stream().anyMatch(structuresToAvoid);
  }

  private boolean hasStructureTooCloseBy(Coord coord, VanillaStructure structure) {
    int minimumDistanceRequired = structure == VanillaStructure.VILLAGE
        ? RogueConfig.SPAWN_MINIMUM_DISTANCE_FROM_VILLAGES.getInt()
        : RogueConfig.SPAWN_MINIMUM_DISTANCE_FROM_VANILLA_STRUCTURES.getInt();
    if (minimumDistanceRequired <= 0) {
      return false;
    }
    try {
      Coord structureCoord = editor.findNearestStructure(structure, coord, minimumDistanceRequired);
      if (structureCoord == null) {
        return false;
      }
      return coord.distance(structureCoord) < minimumDistanceRequired;
    } catch (Exception e) {
      logger.warn("Failed structure distance check for {}: {}", structure.name(), e.getMessage());
      return false;
    }
  }

  private boolean canFindStartingCoord(Coord cursor) {
    while (!editor.isValidGroundBlock(cursor)) {
      cursor.down();
      if (cursor.getY() < RogueConfig.LOWERLIMIT.getInt()) {
        return false;
      }
      //if (editor.isMaterialAt(Material.WATER, cursor)) {
      if (editor.isBlockOfTypeAt(BlockType.WATER_STILL,cursor)) {
        return false;
      }
    }
    return true;
  }

  private boolean isFreeOverhead(Coord cursor) {
    Coord start = cursor.copy().up(4).translate(new Coord(-4, 0, -4));
    Coord end = cursor.copy().up(4).translate(new Coord(4, 0, 4));

    for (Coord c : RectSolid.newRect(start, end)) {
      if (editor.isValidGroundBlock(c)) {
        return false;
      }
    }
    return true;
  }

  private boolean isSolidBelow(Coord cursor) {
    Coord start1 = cursor.copy().translate(new Coord(-4, -3, -4));
    Coord end1 = cursor.copy().translate(new Coord(4, -3, 4));
    int airCount = 0;
    for (Coord c : RectSolid.newRect(start1, end1)) {
      if (!editor.isValidGroundBlock(c)) {
        airCount++;
      }
      if (airCount > 8) {
        return false;
      }
    }
    return true;
  }

  private Optional<DungeonSettings> getDungeonSettingsMaybe(Coord coord) {
    if (RogueConfig.RANDOM.getBoolean()) {
      return Optional.of(new SettingsRandom(editor.getRandom()));
    }
    return SettingsResolver.getInstance(editor.getModLoader()).chooseRandom(editor, coord);
  }

  public Coord getPosition() {
    return origin.copy();
  }

  public List<DungeonLevel> getLevels() {
    return levels;
  }

  public void registerStructureBoxes() {
    if (origin == null) {
      return;
    }
    editor.registerDungeonStructure(origin, levels);
  }

  public void generateLayout(WorldEditor editor) {
    Coord start = getPosition();
    for (DungeonLevel level : getLevels()) {
      start = level.generateLayout(editor, start).down(Dungeon.VERTICAL_SPACING);
    }
    editor.setDungeonOccupancy(this::isOccupiedAbove);
  }

  /**
   * True if a room or tunnel of a level above {@code level}, or the entrance tower, occupies the
   * coordinate. Rooms use it to keep a shaft to the surface out of structures that are already
   * built (upper levels generate first) or that are built later (the tower).
   */
  private boolean isOccupiedAbove(Coord coord, int level) {
    if (origin != null
        && Math.abs(coord.getX() - origin.getX()) <= TOWER_CLEARANCE
        && Math.abs(coord.getZ() - origin.getZ()) <= TOWER_CLEARANCE) {
      return true;
    }
    for (int i = 0; i < Math.min(level, levels.size()); i++) {
      DungeonLevel upper = levels.get(i);
      if (upper.containsRoomAt(coord) || upper.containsTunnelAt(coord)) {
        return true;
      }
    }
    return false;
  }

  public void encase(WorldEditor editor) {
    runAll(encaseSteps(editor));
  }

  /** One step per layout box per level. */
  public List<Runnable> encaseSteps(WorldEditor editor) {
    List<Runnable> steps = new ArrayList<>();
    if (RogueConfig.ENCASE.getBoolean()) {
      getLevels().forEach(level -> steps.addAll(level.filterSteps(editor, Filter.get(Filter.ENCASE))));
    }
    return steps;
  }

  public void tunnel(WorldEditor editor) {
    runAll(tunnelSteps(editor));
  }

  /** One step per tunnel. */
  public List<Runnable> tunnelSteps(WorldEditor editor) {
    List<Runnable> steps = new ArrayList<>();
    getLevels().forEach(level -> steps.addAll(level.tunnelSteps(editor)));
    return steps;
  }

  public void generateSegments(WorldEditor editor) {
    runAll(segmentSteps(editor));
  }

  /** One step per tunnel. */
  public List<Runnable> segmentSteps(WorldEditor editor) {
    List<Runnable> steps = new ArrayList<>();
    getLevels().forEach(level -> steps.addAll(level.segmentSteps(editor)));
    return steps;
  }

  public void generateRooms() {
    runAll(roomSteps());
  }

  /** One step per room. */
  public List<Runnable> roomSteps() {
    List<Runnable> steps = new ArrayList<>();
    getLevels().forEach(level -> steps.addAll(level.roomSteps()));
    return steps;
  }

  public void linkLevels(WorldEditor editor) {
    runAll(linkSteps(editor));
  }

  /** One step per level, linking it to the level above. */
  public List<Runnable> linkSteps(WorldEditor editor) {
    List<Runnable> steps = new ArrayList<>();
    for (int i = 0; i < levels.size(); i++) {
      DungeonLevel level = levels.get(i);
      DungeonLevel previous = i == 0 ? null : levels.get(i - 1);
      steps.add(() -> level.generateLinkers(editor, previous));
    }
    return steps;
  }

  private static void runAll(List<Runnable> steps) {
    steps.forEach(Runnable::run);
  }

  public void generateTower(WorldEditor editor, DungeonSettings settings) {
    towerSteps(editor, settings).forEach(Runnable::run);
  }

  public List<Runnable> towerSteps(WorldEditor editor, DungeonSettings settings) {
    TowerType tower = settings.getTower().getType();
    Theme theme = settings.getTower().getTheme();
    Coord at = getPosition();
    return tower.instantiate(editor, theme).steps(at);
  }

  public void applyFilters(WorldEditor editor) {
    runAll(filterSteps(editor));
  }

  /** One step per filter per layout box per level. */
  public List<Runnable> filterSteps(WorldEditor editor) {
    List<Runnable> steps = new ArrayList<>();
    getLevels().forEach(level -> steps.addAll(level.applyFilterSteps(editor)));
    return steps;
  }
}
