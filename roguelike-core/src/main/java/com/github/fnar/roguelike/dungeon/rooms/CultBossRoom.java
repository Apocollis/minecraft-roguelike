package com.github.fnar.roguelike.dungeon.rooms;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import com.github.fnar.forge.ModLoader;
import com.github.fnar.minecraft.block.SingleBlockBrush;
import com.github.fnar.minecraft.block.normal.StairsBlock;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import greymerk.roguelike.dungeon.Dungeon;
import greymerk.roguelike.dungeon.base.BaseRoom;
import greymerk.roguelike.dungeon.rooms.RoomSetting;
import greymerk.roguelike.dungeon.settings.LevelSettings;
import greymerk.roguelike.worldgen.BlockBrush;
import greymerk.roguelike.worldgen.Coord;
import greymerk.roguelike.worldgen.Direction;
import greymerk.roguelike.worldgen.WorldEditor;

/**
 * A boss arena built from a Recurrent Complex layout ({@code cult_boss_layout.json}, regenerate
 * with {@code scripts/_emit_cult_boss_layout.py}) on the standard 15x15 shell. Blocks are stored
 * by theme role so the room follows the level theme. A gold block sits at the centre with a
 * Dungeon Additions disappearing spawner on top that summons a Thaumcraft cult leader.
 */
public class CultBossRoom extends BaseRoom {

  private static final Logger logger = LogManager.getLogger(Dungeon.MOD_ID);
  private static final List<LayoutBlock> LAYOUT = loadLayout();

  static final String SPAWNER_BLOCK = "da:end_spawner";
  static final String BOSS_ENTITY = "thaumcraft:cultistleader";
  private static final int BOSS_COUNT = 1;
  private static final int BOSS_ACTIVATION_RANGE = 24;
  private static final String GOLD = "chisel:blockgold";
  private static final int CORNER_DISTANCE = 5;
  static final String BANNER = "thaumcraft:banner_crimson_cult";
  /** Banners hang on the wall one cell from each entrance gap's edge: 6 from the centre, 2 to either side. */
  private static final int BANNER_DISTANCE = 6;
  private static final int BANNER_SIDE_OFFSET = 2;
  private static final int BANNER_HEIGHT = 2;

  public CultBossRoom(RoomSetting roomSetting, LevelSettings levelSettings, WorldEditor worldEditor) {
    super(roomSetting, levelSettings, worldEditor);
    this.wallDist = 7;
  }

  @Override
  protected void generateDecorations(Coord at, List<Direction> entrances) {
    BlockBrush slab = Optional.ofNullable(primaryTheme().getFloorSlab())
        .orElseGet(() -> FloorSlab.forFloor(primaryFloorBrush()));
    StairsBlock stair = primaryStairBrush().copy();
    for (LayoutBlock block : LAYOUT) {
      Coord coord = at.copy().translate(block.dx, block.dy, block.dz);
      switch (block.role) {
        case "WALL":
          primaryWallBrush().stroke(worldEditor, coord);
          break;
        case "PILLAR":
          primaryPillarBrush().stroke(worldEditor, coord);
          break;
        case "LIGHT":
          primaryLightBrush().stroke(worldEditor, coord);
          break;
        case "FLOOR_SLAB":
          slab.stroke(worldEditor, coord);
          break;
        case "STAIR":
          // 1.12 meta gives the world side a stair ascends toward; the brush's Direction is its mirror.
          stair.setUpsideDown(block.upsideDown).setFacing(Direction.valueOf(block.facing).reverse())
              .stroke(worldEditor, coord);
          break;
        default:
          generateNamedBlock(block, coord);
          break;
      }
    }
    generateBoss(at);
    generateCornerSpawners(at);
    generateBanners(at);
  }

  private void generateNamedBlock(LayoutBlock block, Coord coord) {
    String name = block.name;
    if (!isNameLoaded(name)) {
      if (!GOLD.equals(name)) {
        return;
      }
      name = "minecraft:gold_block";
    }
    namedBlock(name, GOLD.equals(block.name) && !isNameLoaded(GOLD) ? 0 : block.meta).stroke(worldEditor, coord);
  }

  /** The disappearing spawner goes directly on top of the centre block. */
  private void generateBoss(Coord at) {
    if (!isModLoaded("da") || !isModLoaded("thaumcraft")) {
      logger.warn("Cult boss room at {} needs Dungeon Additions and Thaumcraft for its spawner; "
          + "leaving the centre block bare", at);
      return;
    }
    Coord spawner = at.copy().up();
    namedBlock(SPAWNER_BLOCK, 0).stroke(worldEditor, spawner);
    if (!worldEditor.configureDisappearingSpawner(spawner, BOSS_ENTITY, BOSS_COUNT, BOSS_ACTIVATION_RANGE)) {
      logger.warn("Could not configure the disappearing spawner at {}", spawner);
    }
  }

  /** Crimson cult banners either side of all four entrances, whether or not a corridor is attached. */
  private void generateBanners(Coord at) {
    if (!isModLoaded("thaumcraft")) {
      return;
    }
    for (Direction wall : Direction.CARDINAL) {
      for (Direction side : wall.orthogonals()) {
        Coord banner = at.copy().translate(wall, BANNER_DISTANCE).translate(side, BANNER_SIDE_OFFSET).up(BANNER_HEIGHT);
        namedBlock(BANNER, 0).stroke(worldEditor, banner);
        worldEditor.setThaumcraftWallBanner(banner, wall.reverse());
      }
    }
  }

  /** Offsets from the room origin of the eight banners. */
  static List<int[]> bannerOffsets() {
    List<int[]> offsets = new ArrayList<>();
    for (Direction wall : Direction.CARDINAL) {
      for (Direction side : wall.orthogonals()) {
        Coord c = new Coord(0, 0, 0).translate(wall, BANNER_DISTANCE).translate(side, BANNER_SIDE_OFFSET).up(BANNER_HEIGHT);
        offsets.add(new int[]{c.getX(), c.getY(), c.getZ()});
      }
    }
    return offsets;
  }

  /** Standard spawners on the four corner ledges; the mob type comes from the usual spawner settings. */
  private void generateCornerSpawners(Coord at) {
    for (int[] offset : cornerSpawnerOffsets()) {
      generateSpawner(at.copy().translate(offset[0], offset[1], offset[2]));
    }
  }

  /** Diagonally 5 away from the centre spawner, at its elevation (one above the centre block). */
  static List<int[]> cornerSpawnerOffsets() {
    return List.of(
        new int[]{CORNER_DISTANCE, 1, CORNER_DISTANCE},
        new int[]{CORNER_DISTANCE, 1, -CORNER_DISTANCE},
        new int[]{-CORNER_DISTANCE, 1, CORNER_DISTANCE},
        new int[]{-CORNER_DISTANCE, 1, -CORNER_DISTANCE});
  }

  private boolean isNameLoaded(String blockName) {
    int colon = blockName.indexOf(':');
    return colon <= 0 || "minecraft".equals(blockName.substring(0, colon))
        || isModLoaded(blockName.substring(0, colon));
  }

  private boolean isModLoaded(String modId) {
    ModLoader modLoader = worldEditor.getModLoader();
    return modLoader != null && modLoader.isModLoaded(modId);
  }

  private static SingleBlockBrush namedBlock(String name, int meta) {
    JsonObject json = new JsonObject();
    json.addProperty("name", name);
    json.addProperty("meta", meta);
    return new SingleBlockBrush(json);
  }

  /** One entry of the layout: an offset from the room origin and the role it plays. */
  static final class LayoutBlock {
    final String role;
    final int dx;
    final int dy;
    final int dz;
    final String facing;
    final boolean upsideDown;
    final String name;
    final int meta;

    private LayoutBlock(JsonObject o) {
      this.role = o.get("role").getAsString();
      this.dx = o.get("dx").getAsInt();
      this.dy = o.get("dy").getAsInt();
      this.dz = o.get("dz").getAsInt();
      this.facing = o.has("facing") ? o.get("facing").getAsString() : null;
      this.upsideDown = o.has("upsideDown") && o.get("upsideDown").getAsBoolean();
      this.name = o.has("name") ? o.get("name").getAsString() : null;
      this.meta = o.has("meta") ? o.get("meta").getAsInt() : 0;
    }
  }

  static List<LayoutBlock> layout() {
    return LAYOUT;
  }

  private static List<LayoutBlock> loadLayout() {
    InputStream stream = CultBossRoom.class.getResourceAsStream("cult_boss_layout.json");
    if (stream == null) {
      logger.error("cult_boss_layout.json is missing; the cult boss room will be an empty shell");
      return Collections.emptyList();
    }
    try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
      JsonArray array = new JsonParser().parse(reader).getAsJsonObject().getAsJsonArray("blocks");
      List<LayoutBlock> blocks = new ArrayList<>(array.size());
      for (JsonElement element : array) {
        blocks.add(new LayoutBlock(element.getAsJsonObject()));
      }
      return Collections.unmodifiableList(blocks);
    } catch (Exception e) {
      logger.error("Could not read cult_boss_layout.json: {}", e.toString());
      return Collections.emptyList();
    }
  }
}
