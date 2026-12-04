package greymerk.roguelike.dungeon.layout;

import com.google.common.collect.Lists;

import org.junit.Test;

import java.util.List;

import greymerk.roguelike.dungeon.base.BaseRoom;
import greymerk.roguelike.dungeon.base.RoomType;
import greymerk.roguelike.worldgen.Coord;
import greymerk.roguelike.worldgen.Direction;

import static org.assertj.core.api.Assertions.assertThat;

public class LevelLayoutTest {

  private static final int Y = 50;

  private final BaseRoom study = RoomType.STUDY.newSingleRoomSetting().instantiate(null, null);

  private static DungeonNode leaf(int x, int z) {
    return new DungeonNode(Lists.newArrayList(Direction.WEST), new Coord(x, Y, z));
  }

  private static LevelLayout layoutWithEdges() {
    LevelLayout layout = new LevelLayout();
    layout.setStart(new DungeonNode(Lists.newArrayList(Direction.EAST, Direction.WEST), new Coord(0, Y, 0)));
    layout.setEnd(new DungeonNode(Lists.newArrayList(Direction.EAST), new Coord(0, Y, 200)));
    return layout;
  }

  @Test
  public void getBestFit_study_choosesLeafWhoseOnlyTunnelIsItsOwn() {
    LevelLayout layout = layoutWithEdges();
    DungeonNode candidate = leaf(40, 0);
    layout.addNode(candidate);
    layout.addTunnel(new DungeonTunnel(new Coord(0, Y, 0), new Coord(40, Y, 0)));

    assertThat(layout.getBestFit(study)).isSameAs(candidate);
  }

  @Test
  public void getBestFit_study_rejectsLeafWithAForeignTunnelThroughItsFootprint() {
    LevelLayout layout = layoutWithEdges();
    DungeonNode candidate = leaf(40, 0);
    layout.addNode(candidate);
    layout.addTunnel(new DungeonTunnel(new Coord(0, Y, 0), new Coord(40, Y, 0)));
    // another branch runs north-south straight through the candidate
    layout.addTunnel(new DungeonTunnel(new Coord(40, Y, -30), new Coord(40, Y, 30)));

    assertThat(layout.getBestFit(study)).isNull();
  }

  @Test
  public void getBestFit_study_skipsBlockedLeafForAClearOne() {
    LevelLayout layout = layoutWithEdges();
    DungeonNode blocked = leaf(40, 0);
    DungeonNode clear = leaf(100, 100);
    layout.addNode(blocked);
    layout.addNode(clear);
    layout.addTunnel(new DungeonTunnel(new Coord(0, Y, 0), new Coord(40, Y, 0)));
    layout.addTunnel(new DungeonTunnel(new Coord(40, Y, -30), new Coord(40, Y, 30)));
    layout.addTunnel(new DungeonTunnel(new Coord(100, Y, 0), new Coord(100, Y, 100)));

    assertThat(layout.getBestFit(study)).isSameAs(clear);
  }

  private static BaseRoom room(RoomType type) {
    return type.newSingleRoomSetting().instantiate(null, null);
  }

  private static DungeonNode hub(int x, int z) {
    return new DungeonNode(Lists.newArrayList(Direction.EAST, Direction.WEST), new Coord(x, Y, z));
  }

  private static void connect(LevelLayout layout, DungeonNode a, DungeonNode b) {
    layout.addTunnel(new DungeonTunnel(a.getPosition(), b.getPosition()));
  }

  /** start - a - b - c - d in a line 60 apart, side branch s off a, end node unconnected far away. */
  private static final class Chain {
    final LevelLayout layout = layoutWithEdges();
    final DungeonNode start = layout.getStart();
    final DungeonNode side = hub(60, 60);
    final DungeonNode a = hub(60, 0);
    final DungeonNode b = hub(120, 0);
    final DungeonNode c = hub(180, 0);
    final DungeonNode d = hub(240, 0);

    Chain() {
      layout.addNode(side);
      layout.addNode(a);
      layout.addNode(b);
      layout.addNode(c);
      layout.addNode(d);
      connect(layout, start, a);
      connect(layout, a, b);
      connect(layout, b, c);
      connect(layout, c, d);
      connect(layout, a, side);
    }
  }

  @Test
  public void hopDepths_countTunnelHopsFromTheEntrance() {
    Chain chain = new Chain();

    assertThat(chain.layout.hopDepths().get(chain.start)).isEqualTo(0);
    assertThat(chain.layout.hopDepths().get(chain.d)).isEqualTo(4);
    assertThat(chain.layout.hopDepths().get(chain.side)).isEqualTo(2);
    assertThat(chain.layout.hopDepths()).doesNotContainKey(chain.layout.getEnd());
  }

  @Test
  public void pathFromStart_listsNodesAfterTheEntranceUpToTheTarget() {
    Chain chain = new Chain();

    assertThat(chain.layout.pathFromStart(chain.c)).containsExactly(chain.a, chain.b, chain.c);
  }

  @Test
  public void getBestFit_reward_choosesTheFarthestNodeFromTheEntrance() {
    Chain chain = new Chain();

    assertThat(chain.layout.getBestFit(room(RoomType.REWARD))).isSameAs(chain.d);
  }

  @Test
  public void getBestFit_cultBoss_choosesTheHopBeforeTheTreasureRoom() {
    Chain chain = new Chain();
    chain.d.setDungeon(room(RoomType.REWARD));

    assertThat(chain.layout.getBestFit(room(RoomType.CULT_BOSS))).isSameAs(chain.c);
  }

  @Test
  public void getBestFit_cultBoss_stepsBackOneHopWhenThePreviousHopIsTaken() {
    Chain chain = new Chain();
    chain.d.setDungeon(room(RoomType.REWARD));
    chain.c.setDungeon(room(RoomType.CORNER));

    assertThat(chain.layout.getBestFit(room(RoomType.CULT_BOSS))).isSameAs(chain.b);
  }

  @Test
  public void getBestFit_cultBoss_neverTakesTheEntranceRoom() {
    LevelLayout layout = layoutWithEdges();
    DungeonNode only = hub(60, 0);
    DungeonNode other = hub(60, 60);
    layout.addNode(other);
    layout.addNode(only);
    connect(layout, layout.getStart(), only);
    only.setDungeon(room(RoomType.REWARD));

    // the hop before the treasure room is the entrance, so the boss places like any room
    assertThat(layout.getBestFit(room(RoomType.CULT_BOSS))).isSameAs(other);
  }

  @Test
  public void getBestFit_waystone_choosesTheNodeNearestTheCentre() {
    Chain chain = new Chain();

    // node centroid is about (94, 37); the side branch at (60, 60) is closest
    assertThat(chain.layout.getBestFit(room(RoomType.WAYSTONE))).isSameAs(chain.side);
  }

  @Test
  public void getBestFit_farRoom_choosesFromTheDeeperHalf() {
    for (long seed = 0; seed < 20; seed++) {
      Chain chain = new Chain();
      chain.layout.setRandom(new java.util.Random(seed));

      DungeonNode chosen = chain.layout.getBestFit(room(RoomType.ASTRAL_OBSERVATORY));

      // five candidates: the deeper half is three nodes, never the entrance-adjacent one
      assertThat(chosen).isNotSameAs(chain.a);
    }
  }

  @Test
  public void getBestFit_obstacle_prefersTheRouteToTheTreasureRoom() {
    Chain chain = new Chain();
    chain.d.setDungeon(room(RoomType.REWARD));

    // side comes first in node order, but is off the route a-b-c
    assertThat(chain.layout.getBestFit(room(RoomType.PIT))).isSameAs(chain.a);
  }

  /** A hallway 8 blocks either side of the point {@code distance} out from {@code node} on {@code side}. */
  private static DungeonTunnel hallwayBehind(DungeonNode node, Direction side, int distance) {
    Coord centre = node.getPosition().translate(side, distance);
    Direction along = side.orthogonals()[0];
    return new DungeonTunnel(
        centre.copy().translate(along, 8),
        centre.copy().translate(along.reverse(), 8));
  }

  @Test
  public void sidesWithNeighbours_reportsASideWithAForeignHallwayBehindTheWall() {
    LevelLayout layout = layoutWithEdges();
    DungeonNode node = hub(60, 0);
    layout.addNode(node);
    layout.addTunnel(hallwayBehind(node, Direction.NORTH, 11));

    assertThat(layout.sidesWithNeighbours(node)).containsExactly(Direction.NORTH);
  }

  @Test
  public void sidesWithNeighbours_ignoresHallwaysThatEndAtTheNode() {
    LevelLayout layout = layoutWithEdges();
    DungeonNode node = hub(60, 0);
    layout.addNode(node);
    layout.addTunnel(new DungeonTunnel(node.getPosition(), node.getPosition().translate(Direction.NORTH, 40)));

    assertThat(layout.sidesWithNeighbours(node)).isEmpty();
  }

  @Test
  public void hallwaysStraightAhead_givesTheDistanceToACrossingHallway() {
    LevelLayout layout = layoutWithEdges();
    DungeonNode node = hub(60, 0);
    layout.addNode(node);
    layout.addTunnel(hallwayBehind(node, Direction.NORTH, 11));

    assertThat(layout.hallwaysStraightAhead(node)).containsEntry(Direction.NORTH, 11).hasSize(1);
  }

  @Test
  public void getBestFit_mess_prefersANodeWithSolidGroundBehindItsSides() {
    LevelLayout layout = layoutWithEdges();
    DungeonNode crowded = hub(60, 0);
    DungeonNode clear = hub(60, 100);
    layout.addNode(crowded);
    layout.addNode(clear);
    layout.addTunnel(hallwayBehind(crowded, Direction.NORTH, 11));

    assertThat(layout.getBestFit(room(RoomType.MESS))).isSameAs(clear);
  }

  @Test
  public void getBestFit_mess_stillPlacesWhenEveryNodeIsCrowded() {
    LevelLayout layout = layoutWithEdges();
    DungeonNode crowded = hub(60, 0);
    layout.addNode(crowded);
    layout.addTunnel(hallwayBehind(crowded, Direction.NORTH, 11));

    assertThat(layout.getBestFit(room(RoomType.MESS))).isSameAs(crowded);
  }

  @Test
  public void getBestFit_obstacle_fallsBackWhenNothingFarIsPlaced() {
    Chain chain = new Chain();

    assertThat(chain.layout.getBestFit(room(RoomType.PIT))).isSameAs(chain.side);
  }

  @Test
  public void growSpur_addsAOneHallwayRoomOffAnExistingRoom() {
    Chain chain = new Chain();
    int nodes = chain.layout.getNodes().size();
    int tunnels = chain.layout.getTunnels().size();
    BaseRoom extra = room(RoomType.STUDY);

    DungeonNode spur = chain.layout.growSpur(extra, 400);

    assertThat(spur).isNotNull();
    assertThat(chain.layout.getNodes()).hasSize(nodes + 1).contains(spur);
    assertThat(chain.layout.getTunnels()).hasSize(tunnels + 1);
    assertThat(spur.getEntrances()).hasSize(1);
    assertThat(spur.getRoom()).isSameAs(extra);
    assertThat(spur.hasOverlappingNode(spur.getSize(), chain.layout.getNodes())).isFalse();
    long forks = chain.layout.getNodes().stream().filter(node -> node.getEntrances().size() == 3).count();
    assertThat(forks).isGreaterThanOrEqualTo(1);
  }

  @Test
  public void growSpur_staysWithinTheRange() {
    Chain chain = new Chain();
    int nodes = chain.layout.getNodes().size();

    assertThat(chain.layout.growSpur(room(RoomType.STUDY), 20)).isNull();
    assertThat(chain.layout.getNodes()).hasSize(nodes);

    DungeonNode spur = chain.layout.growSpur(room(RoomType.STUDY), 300);
    assertThat(spur).isNotNull();
    assertThat(Math.hypot(spur.getPosition().getX(), spur.getPosition().getZ())).isLessThanOrEqualTo(300);
  }

  @Test
  public void growSpur_doesNotHangOffRoomsThatCannotTakeAnotherDoor() {
    Chain chain = new Chain();
    for (DungeonNode node : chain.layout.getNodes()) {
      node.setDungeon(room(node == chain.layout.getEnd() ? RoomType.BRICK : RoomType.STUDY));
    }

    assertThat(chain.layout.growSpur(room(RoomType.STUDY), 400)).isNull();
  }

  @Test
  public void growSpur_neverUsesTheExitRoomAsAParent() {
    LevelLayout layout = layoutWithEdges();
    layout.getStart().getEntrances().addAll(List.of(Direction.NORTH, Direction.SOUTH));

    assertThat(layout.growSpur(room(RoomType.STUDY), 400)).isNull();
  }
}
