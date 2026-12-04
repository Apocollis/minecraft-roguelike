package greymerk.roguelike.dungeon.layout.enhanced;

import java.util.List;
import java.util.Map;

import greymerk.roguelike.dungeon.layout.DungeonNode;
import greymerk.roguelike.dungeon.layout.LevelLayout;

/**
 * The finished layout plus what each node is for. Bend nodes (small corner rooms joining the two
 * legs of an L-shaped hallway) appear in {@link #placements} with type CORNER.
 */
public final class PlacementResult {

  private final LevelLayout layout;
  private final Map<DungeonNode, Placement> placements;
  private final List<Placement> dropped;

  PlacementResult(LevelLayout layout, Map<DungeonNode, Placement> placements, List<Placement> dropped) {
    this.layout = layout;
    this.placements = placements;
    this.dropped = dropped;
  }

  public LevelLayout getLayout() {
    return layout;
  }

  public Map<DungeonNode, Placement> getPlacements() {
    return placements;
  }

  /** Requested rooms that found no legal spot within the attempt budget. */
  public List<Placement> getDropped() {
    return dropped;
  }
}
