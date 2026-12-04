package greymerk.roguelike.dungeon;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

import greymerk.roguelike.dungeon.base.BaseRoom;
import greymerk.roguelike.dungeon.base.RoomIterator;
import greymerk.roguelike.dungeon.base.RoomType;
import greymerk.roguelike.dungeon.layout.DungeonNode;
import greymerk.roguelike.dungeon.layout.LevelLayout;
import greymerk.roguelike.dungeon.settings.LevelSettings;
import greymerk.roguelike.worldgen.WorldEditor;

/**
 * Fills a level's nodes with rooms. The batch holds every {@code single} room declared for the
 * level plus random rooms up to {@code numRooms}; it is placed by priority (treasure, boss,
 * waystone, far rooms, obstacles, the rest). A {@code single} room that no existing node suits is
 * never dropped: the layout grows a one-hallway spur off an existing room for it.
 */
public class RoomAssigner {

  private static final int MAX_SKIPS = 16;

  private final LevelSettings settings;
  private final WorldEditor editor;
  private final LevelLayout layout;

  private int spursGrown;

  public RoomAssigner(LevelSettings settings, WorldEditor editor, LevelLayout layout) {
    this.settings = settings;
    this.editor = editor;
    this.layout = layout;
  }

  public int getSpursGrown() {
    return spursGrown;
  }

  /** Assigns the rooms and returns the types of any single rooms that still could not be placed. */
  public List<RoomType> assign() {
    RoomIterator roomIterator = new RoomIterator(settings, editor);
    List<RoomType> lost = new ArrayList<>();
    Set<BaseRoom> singles = Collections.newSetFromMap(new IdentityHashMap<>());

    LinkedList<BaseRoom> queue = new LinkedList<>(drawBatch(settings, roomIterator, singles));
    int batchSize = queue.size();
    queue.sort(Comparator.comparingInt(room -> room.getRoomType().placementPriority()));

    int count = 0;
    int skips = 0;
    while (layout.hasEmptyRooms()) {
      boolean budgetLeft = count < batchSize;
      BaseRoom toGenerate;
      if (!budgetLeft) {
        toGenerate = RoomType.CORNER.newSingleRoomSetting().instantiate(settings, editor);
      } else if (!queue.isEmpty()) {
        toGenerate = queue.poll();
      } else {
        toGenerate = roomIterator.getDungeonRoom();
      }
      DungeonNode node = layout.getBestFit(toGenerate);
      if (node == null && singles.contains(toGenerate)) {
        placeOnSpur(toGenerate, lost);
        ++count;
        skips = 0;
        continue;
      }
      if (node == null) {
        skips++;
        if (skips > MAX_SKIPS) {
          toGenerate = RoomType.CORNER.newSingleRoomSetting().instantiate(settings, editor);
          node = layout.getBestFit(toGenerate);
          if (node == null) {
            break;
          }
          attach(node, toGenerate);
          ++count;
          skips = 0;
        }
        continue;
      }
      skips = 0;
      attach(node, toGenerate);
      ++count;
    }

    // singles still waiting when the nodes ran out
    for (BaseRoom room : queue) {
      if (singles.contains(room)) {
        placeOnSpur(room, lost);
      }
    }

    layout.getStart().setDungeon(RoomType.LINKER.newSingleRoomSetting().instantiate(settings, editor));
    layout.getEnd().setDungeon(RoomType.LINKERTOP.newSingleRoomSetting().instantiate(settings, editor));
    return lost;
  }

  /**
   * Draws the level's room batch: every declared single room, then random rooms up to numRooms.
   * The singles drawn are added to {@code singles}.
   */
  static List<BaseRoom> drawBatch(LevelSettings settings, RoomIterator roomIterator, Set<BaseRoom> singles) {
    int declaredSingles = settings.getRooms().getSingleRoomSettings().size();
    int batchSize = Math.max(settings.getNumRooms(), declaredSingles);
    List<BaseRoom> batch = new ArrayList<>();
    for (int i = 0; i < batchSize; i++) {
      boolean single = roomIterator.hasNext();
      BaseRoom room = roomIterator.getDungeonRoom();
      if (single) {
        singles.add(room);
      }
      batch.add(room);
    }
    return batch;
  }

  private void placeOnSpur(BaseRoom room, List<RoomType> lost) {
    DungeonNode node = layout.growSpur(room, settings.getRange());
    if (node == null) {
      lost.add(room.getRoomType());
      return;
    }
    spursGrown++;
    attach(node, room);
  }

  /** Puts {@code room} on {@code node} and records which sides have neighbouring hallways. */
  void attach(DungeonNode node, BaseRoom room) {
    node.setDungeon(room);
    room.setSurroundings(layout.sidesWithNeighbours(node), layout.hallwaysStraightAhead(node));
  }
}
