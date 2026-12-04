package greymerk.roguelike.dungeon.base;

import com.github.fnar.minecraft.block.BlockType;
import com.github.fnar.minecraft.block.SingleBlockBrush;
import com.github.fnar.minecraft.block.normal.StairsBlock;
import com.github.fnar.minecraft.block.spawner.MobType;
import com.github.fnar.minecraft.block.spawner.Spawner;
import com.github.fnar.minecraft.block.spawner.SpawnerSettings;
import com.github.fnar.roguelike.worldgen.generatables.thresholds.Threshold;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

import greymerk.roguelike.dungeon.Dungeon;
import greymerk.roguelike.dungeon.rooms.DistanceBand;
import greymerk.roguelike.dungeon.rooms.RoomSetting;
import greymerk.roguelike.dungeon.settings.LevelSettings;
import greymerk.roguelike.dungeon.settings.SettingsResolver;
import greymerk.roguelike.theme.BlockSet;
import greymerk.roguelike.theme.Theme;
import greymerk.roguelike.treasure.loot.ChestType;
import greymerk.roguelike.worldgen.BlockBrush;
import greymerk.roguelike.worldgen.Coord;
import greymerk.roguelike.worldgen.Direction;
import greymerk.roguelike.worldgen.WorldEditor;
import greymerk.roguelike.worldgen.shapes.IShape;
import greymerk.roguelike.worldgen.shapes.RectSolid;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode
public abstract class BaseRoom {

  private final RoomSetting roomSetting;
  protected final LevelSettings levelSettings;
  protected final WorldEditor worldEditor;
  // wallsDist is how far out to go to draw the walls
  protected int wallDist = 9;
  // depth is how far down to move to draw the floor
  protected int depth = 1;
  // ceiling height is the distance from the center origin to ceiling
  protected int ceilingHeight = Dungeon.VERTICAL_SPACING - depth - 1;

  // Set by level layout after the node is chosen: sides with another hallway behind the wall, and
  // how far out a hallway crosses the straight line through a side's wall.
  @EqualsAndHashCode.Exclude
  private Set<Direction> neighbouredSides = new HashSet<>();
  @EqualsAndHashCode.Exclude
  private Map<Direction, Integer> hallwaysAhead = new HashMap<>();

  public void setSurroundings(Set<Direction> neighbouredSides, Map<Direction, Integer> hallwaysAhead) {
    this.neighbouredSides = neighbouredSides;
    this.hallwaysAhead = hallwaysAhead;
  }

  protected Set<Direction> getNeighbouredSides() {
    return neighbouredSides;
  }

  protected Map<Direction, Integer> getHallwaysAhead() {
    return hallwaysAhead;
  }

  public BaseRoom(RoomSetting roomSetting, LevelSettings levelSettings, WorldEditor worldEditor) {
    this.roomSetting = roomSetting;
    this.levelSettings = levelSettings;
    this.worldEditor = worldEditor;
  }

  public BaseRoom generate(Coord at, List<Direction> entrances) {
    generateWalls(at, entrances);
    generateFloor(at, entrances);
    generateCeiling(at, entrances);
    generateDecorations(at, entrances);
    generateDoorways(at, entrances);
    return this;
  }

  protected void generateWalls(Coord at, List<Direction> entrances) {
    IShape wallsRect = at.newHollowRect(getWallDist())
        .withHeight(getHeight())
        .down(getDepth());
    primaryWallBrush().fill(worldEditor, wallsRect, false, true);
  }

  protected void generateFloor(Coord at, List<Direction> entrances) {
    primaryFloorBrush().fill(worldEditor, at.newRect(getWallDist()).down(getDepth()));
  }

  protected void generateCeiling(Coord at, List<Direction> entrances) {
    primaryWallBrush().fill(worldEditor, at.newRect(getWallDist()).up(getCeilingHeight()));
  }

  protected void generateDecorations(Coord at, List<Direction> entrances) {

  }

  protected void generateDoorways(Coord origin, List<Direction> entrances) {
    generateDoorways(origin, entrances, getWallDist());
  }

  protected void generateDoorways(Coord origin, List<Direction> entrances, int distanceFromOrigin) {
    entrances.forEach(direction ->
        Threshold.generateDoorway(
            worldEditor,
            levelSettings,
            origin.copy().translate(direction, distanceFromOrigin),
            direction));
  }

  protected void generateSpawner(Coord spawnerLocation, MobType... defaultMobs) {
    MobType[] mobTypes = defaultMobs.length > 0 ? defaultMobs : MobType.COMMON_MOBS;
    Spawner spawner = chooseSpawner(mobTypes);
    worldEditor.generateSpawner(spawner, spawnerLocation);
  }

  private Spawner chooseSpawner(MobType[] mobTypes) {
    Optional<SpawnerSettings> roomSpawnerSettings = getSpawnerSettings(roomSetting.getSpawnerId());
    if (roomSpawnerSettings.isPresent()) {
      SpawnerSettings spawnerSettings = roomSpawnerSettings.get();
      if (!spawnerSettings.isEmpty()) {
        return spawnerSettings.chooseOneAtRandom(random());
      }
    }
    SpawnerSettings levelSpawnerSettings = levelSettings.getSpawnerSettings();
    if (!levelSpawnerSettings.isEmpty()) {
      return levelSpawnerSettings.chooseOneAtRandom(random());
    }
    return MobType.asSpawner(mobTypes);
  }

  private Optional<SpawnerSettings> getSpawnerSettings(String spawnerId) {
    try {
      if (spawnerId != null) {
        return Optional.ofNullable(SettingsResolver.getInstance(worldEditor.getModLoader()).resolve(spawnerId))
            .map(dungeonSettings -> dungeonSettings.getLevelSettings(levelSettings.getLevel()))
            .map(LevelSettings::getSpawnerSettings);
      }
    } catch (Exception e) {
      e.printStackTrace();
    }
    return Optional.empty();
  }

  protected ChestType getChestTypeOrUse(ChestType defaultChestType) {
    return getRoomSetting().getChestType().orElse(defaultChestType);
  }

  public boolean prefersMultipleEntrances() {
    return getRoomSetting().getRoomType().prefersMultipleEntrances();
  }

  public boolean requiresSingleEntrance() {
    return getRoomSetting().getRoomType().requiresSingleEntrance();
  }

  /**
   * Floor and wall ring through cave air so theme liquid cannot spill out of an open cave.
   * {@code rimTopOffset} is how far below the room origin the rim stops (1 = one block down).
   */
  protected void sealLiquidBasin(Coord origin, int rimTopOffset) {
    int radius = getWallDist();
    int bottomOffset = getDepth();
    primaryFloorBrush().fill(worldEditor, RectSolid.newRect(
        origin.copy().translate(-radius, -bottomOffset, -radius),
        origin.copy().translate(radius, -bottomOffset, radius)
    ), true, false);

    BlockBrush wall = primaryWallBrush();
    wall.fill(worldEditor, RectSolid.newRect(
        origin.copy().translate(-radius, -bottomOffset, -radius),
        origin.copy().translate(radius, -rimTopOffset, -radius)
    ), true, true);
    wall.fill(worldEditor, RectSolid.newRect(
        origin.copy().translate(-radius, -bottomOffset, radius),
        origin.copy().translate(radius, -rimTopOffset, radius)
    ), true, true);
    wall.fill(worldEditor, RectSolid.newRect(
        origin.copy().translate(-radius, -bottomOffset, -(radius - 1)),
        origin.copy().translate(-radius, -rimTopOffset, radius - 1)
    ), true, true);
    wall.fill(worldEditor, RectSolid.newRect(
        origin.copy().translate(radius, -bottomOffset, -(radius - 1)),
        origin.copy().translate(radius, -rimTopOffset, radius - 1)
    ), true, true);
  }

  protected void fillBasinLiquid(Coord origin, int bottomOffset, int topOffset) {
    int radius = getWallDist() - 1;
    if (radius < 0) {
      return;
    }
    stillLiquidBrush().fill(worldEditor, RectSolid.newRect(
        origin.copy().translate(-radius, -bottomOffset, -radius),
        origin.copy().translate(radius, -topOffset, radius)
    ), true, false);
  }

  protected BlockBrush stillLiquidBrush() {
    BlockBrush liquid = primaryLiquidBrush();
    if (liquid instanceof SingleBlockBrush) {
      BlockType type = ((SingleBlockBrush) liquid).getBlockType();
      if (type == BlockType.LAVA_FLOWING) {
        return BlockType.LAVA_STILL.getBrush();
      }
      if (type == BlockType.WATER_FLOWING) {
        return BlockType.WATER_STILL.getBrush();
      }
    }
    return liquid;
  }

  protected Theme theme() {
    return levelSettings.getTheme();
  }

  protected BlockSet primaryTheme() {
    return theme().getPrimary();
  }

  protected BlockSet secondaryTheme() {
    return theme().getSecondary();
  }

  protected BlockBrush primaryFloorBrush() {
    return primaryTheme().getFloor();
  }

  protected BlockBrush primaryLightBrush() {
    return primaryTheme().getLightBlock();
  }

  protected BlockBrush primaryLiquidBrush() {
    return primaryTheme().getLiquid();
  }

  protected BlockBrush primaryPillarBrush() {
    return primaryTheme().getPillar();
  }

  protected BlockBrush primaryPortalWallBrush() {
    return primaryTheme().getPortalWall();
  }

  protected StairsBlock primaryStairBrush() {
    return primaryTheme().getStair();
  }

  protected BlockBrush primaryWallBrush() {
    return primaryTheme().getWall();
  }

  protected BlockBrush primaryBarsBrush() {
    return primaryTheme().getBars();
  }

  protected BlockBrush primaryCropBrush() {
    return primaryTheme().getCrop();
  }

  protected BlockBrush primaryBookshelfBrush() {
    return primaryTheme().getBookshelf();
  }

  protected BlockBrush secondaryFloorBrush() {
    return secondaryTheme().getFloor();
  }

  protected BlockBrush secondaryLightBrush() {
    return secondaryTheme().getLightBlock();
  }

  protected BlockBrush secondaryLiquidBrush() {
    return secondaryTheme().getLiquid();
  }

  protected BlockBrush secondaryPillarBrush() {
    return secondaryTheme().getPillar();
  }

  protected StairsBlock secondaryStairBrush() {
    return secondaryTheme().getStair();
  }

  protected BlockBrush secondaryWallBrush() {
    return secondaryTheme().getWall();
  }

  protected BlockBrush secondaryBarsBrush() {
    return secondaryTheme().getBars();
  }

  protected Random random() {
    return worldEditor.getRandom();
  }

  protected Direction getEntrance(List<Direction> entrances) {
    return entrances.get(0);
  }

  protected Coord generateChestLocation(Coord origin) {
    Direction dir0 = Direction.randomCardinal(random());
    Direction dir1 = dir0.orthogonals()[random().nextBoolean() ? 0 : 1];
    return origin.copy()
        .translate(dir0, 3)
        .translate(dir1, 2);
  }

  public final int getSize() {
    // the 1 here is the center origin of the room
    return 1 + getWallDist();
  }

  protected final int getWallDist() {
    return wallDist;
  }

  public final int getHeight() {
    int depth = getDepth();
    int ceilingHeight = getCeilingHeight();
    return depth + (depth > 0 ? 1 : 0) +
        ceilingHeight + (ceilingHeight > 0 ? 1 : 0);
  }

  protected final int getCeilingHeight() {
    return ceilingHeight;
  }

  protected final int getDepth() {
    return depth;
  }

  public boolean isValidLocation(Coord at, Direction facing) {
    return at.newHollowRect(getWallDist())
        .withHeight(getHeight())
        .down(getDepth())
        .asList().stream()
        .allMatch(worldEditor::isSolidBlock);
  }

  public RoomType getRoomType() {
    return roomSetting.getRoomType();
  }

  /** Where in the level this room asks to sit, from its room definition (ENHANCED layouts only). */
  public Optional<DistanceBand> getDistance() {
    return roomSetting.getDistance();
  }

  protected RoomSetting getRoomSetting() {
    return roomSetting;
  }
}
