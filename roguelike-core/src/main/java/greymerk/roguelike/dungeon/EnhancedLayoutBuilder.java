package greymerk.roguelike.dungeon;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

import greymerk.roguelike.dungeon.base.BaseRoom;
import greymerk.roguelike.dungeon.base.RoomIterator;
import greymerk.roguelike.dungeon.base.RoomType;
import greymerk.roguelike.dungeon.layout.DungeonNode;
import greymerk.roguelike.dungeon.layout.LevelLayout;
import greymerk.roguelike.dungeon.layout.enhanced.EnhancedPlacer;
import greymerk.roguelike.dungeon.layout.enhanced.Placement;
import greymerk.roguelike.dungeon.layout.enhanced.PlacementResult;
import greymerk.roguelike.dungeon.settings.LevelSettings;
import greymerk.roguelike.worldgen.Coord;
import greymerk.roguelike.worldgen.WorldEditor;

/**
 * Builds an ENHANCED level: the room batch is drawn first, each room is placed with its real
 * footprint and the hallways are added to connect them. Returns empty (so the caller falls back to
 * CLASSIC) when a room the level cannot do without finds no place: the treasure room, the cult
 * boss, or any declared single room.
 */
public class EnhancedLayoutBuilder {

  private static final Logger logger = LogManager.getLogger(Dungeon.MOD_ID);

  /** One extra loop hallway per this many rooms. */
  private static final int ROOMS_PER_LOOP = 4;
  private static final double BEND_CHANCE = 0.3;
  private static final int MIN_GAP = 4;
  /** Hallway length grows with scatter: the empty gap between rooms is MIN_GAP + scatter/6, plus up to scatter/4. */
  private static final int GAP_DIVISOR = 6;
  private static final int SPREAD_DIVISOR = 4;

  private final LevelSettings settings;
  private final WorldEditor editor;
  private String failure;

  public EnhancedLayoutBuilder(LevelSettings settings, WorldEditor editor) {
    this.settings = settings;
    this.editor = editor;
  }

  /** Why the last {@link #build} returned empty, or null. */
  public String getFailure() {
    return failure;
  }

  public Optional<LevelLayout> build(Coord start, Random random) {
    Set<BaseRoom> singles = Collections.newSetFromMap(new IdentityHashMap<>());
    List<BaseRoom> batch = RoomAssigner.drawBatch(settings, new RoomIterator(settings, editor), singles);

    Map<Placement, BaseRoom> roomOf = new IdentityHashMap<>();
    List<Placement> placements = new ArrayList<>();
    for (BaseRoom room : batch) {
      Placement placement = Placement.of(room.getRoomType(), room.getSize() + DungeonNode.ENCASING_SIZE);
      if (room.getDistance().isPresent()) {
        placement = placement.withDistance(room.getDistance().get());
      }
      roomOf.put(placement, room);
      placements.add(placement);
    }

    BaseRoom entranceRoom = RoomType.LINKER.newSingleRoomSetting().instantiate(settings, editor);
    BaseRoom exitRoom = RoomType.LINKERTOP.newSingleRoomSetting().instantiate(settings, editor);
    Placement startPlacement = Placement.of(RoomType.LINKER, entranceRoom.getSize() + DungeonNode.ENCASING_SIZE);
    Placement endPlacement = new Placement(RoomType.LINKERTOP, exitRoom.getSize() + DungeonNode.ENCASING_SIZE, 1);

    int scatter = settings.getScatter();
    PlacementResult result;
    try {
      result = new EnhancedPlacer(random, start, reach(), MIN_GAP + scatter / GAP_DIVISOR, scatter / SPREAD_DIVISOR, BEND_CHANCE)
          .withLoops(batch.size() / ROOMS_PER_LOOP)
          .place(startPlacement, endPlacement, placements);
    } catch (IllegalStateException e) {
      failure = e.getMessage();
      logger.warn("Level {}: ENHANCED layout failed ({}); using CLASSIC", settings.getLevel(), e.getMessage());
      return Optional.empty();
    }

    for (Placement dropped : result.getDropped()) {
      BaseRoom room = roomOf.get(dropped);
      if (room != null && (singles.contains(room) || mustPlace(dropped.getType()))) {
        failure = "could not place " + dropped.getType();
        logger.warn("Level {}: ENHANCED could not place {}; using CLASSIC", settings.getLevel(), dropped.getType());
        return Optional.empty();
      }
    }

    LevelLayout layout = result.getLayout();
    layout.setRandom(random);
    RoomAssigner assigner = new RoomAssigner(settings, editor, layout);
    for (Map.Entry<DungeonNode, Placement> entry : result.getPlacements().entrySet()) {
      DungeonNode node = entry.getKey();
      Placement placement = entry.getValue();
      if (node == layout.getStart()) {
        node.setDungeon(entranceRoom);
      } else if (node == layout.getEnd()) {
        node.setDungeon(exitRoom);
      } else if (placement.getType() == RoomType.CORNER && !roomOf.containsKey(placement)) {
        assigner.attach(node, RoomType.CORNER.newSingleRoomSetting().instantiate(settings, editor));
      } else {
        assigner.attach(node, roomOf.get(placement));
      }
    }
    return Optional.of(layout);
  }

  /**
   * CLASSIC only stops growing new hallways past {@code range}, so its levels reach about half
   * again as far; ENHANCED places rooms with real footprints and needs the same room to breathe.
   */
  private int reach() {
    return settings.getRange() * 3 / 2;
  }

  private static boolean mustPlace(RoomType type) {
    return type == RoomType.REWARD || type == RoomType.CULT_BOSS;
  }
}
