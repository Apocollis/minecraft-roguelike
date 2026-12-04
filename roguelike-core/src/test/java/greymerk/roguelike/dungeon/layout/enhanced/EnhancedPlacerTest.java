package greymerk.roguelike.dungeon.layout.enhanced;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import greymerk.roguelike.dungeon.base.RoomType;
import greymerk.roguelike.dungeon.layout.DungeonNode;
import greymerk.roguelike.dungeon.layout.DungeonTunnel;
import greymerk.roguelike.dungeon.layout.LevelLayout;
import greymerk.roguelike.worldgen.Coord;

import static org.assertj.core.api.Assertions.assertThat;

public class EnhancedPlacerTest {

  private static final int RANGE = 110;
  private static final int GAP = 4;
  private static final int SPREAD = 8;
  private static final Coord ORIGIN = new Coord(1000, 40, -500);

  private static final Placement START = Placement.of(RoomType.LINKER, 6);
  private static final Placement END = new Placement(RoomType.LINKERTOP, 6, 1);

  private static List<Placement> rooms() {
    List<Placement> rooms = new ArrayList<>();
    RoomType[] types = {
        RoomType.BRICK, RoomType.STUDY, RoomType.MESS, RoomType.PIT, RoomType.SMITH,
        RoomType.BRICK, RoomType.PLATFORMS, RoomType.STORAGE, RoomType.STUDY, RoomType.LAB,
        RoomType.BRICK, RoomType.CRYPT, RoomType.MESS, RoomType.PRISON, RoomType.BRICK,
        RoomType.FOUNTAIN, RoomType.STUDY, RoomType.REWARD};
    int radius = 7;
    for (RoomType type : types) {
      rooms.add(Placement.of(type, radius));
      radius = radius == 12 ? 7 : radius + 1;
    }
    return rooms;
  }

  private static PlacementResult placeWithSeed(long seed) {
    return new EnhancedPlacer(new Random(seed), ORIGIN, RANGE, GAP, SPREAD, 0.4)
        .place(START, END, rooms());
  }

  private static String key(Coord coord) {
    return coord.getX() + "," + coord.getZ();
  }

  private static Map<String, DungeonNode> byPosition(LevelLayout layout) {
    Map<String, DungeonNode> map = new java.util.HashMap<>();
    layout.getNodes().forEach(node -> map.put(key(node.getPosition()), node));
    return map;
  }

  @Test
  public void everyNodeIsReachableFromTheEntrance() {
    for (long seed = 0; seed < 300; seed++) {
      LevelLayout layout = placeWithSeed(seed).getLayout();
      Map<String, DungeonNode> nodes = byPosition(layout);

      Set<DungeonNode> seen = new HashSet<>();
      Deque<DungeonNode> queue = new ArrayDeque<>();
      seen.add(layout.getStart());
      queue.add(layout.getStart());
      while (!queue.isEmpty()) {
        DungeonNode current = queue.poll();
        for (DungeonTunnel tunnel : layout.getTunnels()) {
          Coord[] ends = tunnel.getEnds();
          DungeonNode a = nodes.get(key(ends[0]));
          DungeonNode b = nodes.get(key(ends[1]));
          DungeonNode next = a == current ? b : b == current ? a : null;
          if (next != null && seen.add(next)) {
            queue.add(next);
          }
        }
      }
      assertThat(seen).as("seed %d", seed).hasSameSizeAs(layout.getNodes());
    }
  }

  @Test
  public void hallwaysAreStraightAndAxisAligned() {
    for (long seed = 0; seed < 100; seed++) {
      for (DungeonTunnel tunnel : placeWithSeed(seed).getLayout().getTunnels()) {
        Coord[] ends = tunnel.getEnds();
        assertThat(ends[0].getX() == ends[1].getX() || ends[0].getZ() == ends[1].getZ())
            .as("seed %d", seed).isTrue();
      }
    }
  }

  @Test
  public void noTwoRoomsOverlap() {
    for (long seed = 0; seed < 300; seed++) {
      PlacementResult result = placeWithSeed(seed);
      List<DungeonNode> nodes = result.getLayout().getNodes();
      for (int i = 0; i < nodes.size(); i++) {
        for (int j = i + 1; j < nodes.size(); j++) {
          DungeonNode a = nodes.get(i);
          DungeonNode b = nodes.get(j);
          int reach = result.getPlacements().get(a).getRadius() + result.getPlacements().get(b).getRadius() + GAP;
          boolean overlap = Math.abs(a.getPosition().getX() - b.getPosition().getX()) < reach
              && Math.abs(a.getPosition().getZ() - b.getPosition().getZ()) < reach;
          assertThat(overlap).as("seed %d: %s and %s", seed, result.getPlacements().get(a), result.getPlacements().get(b)).isFalse();
        }
      }
    }
  }

  @Test
  public void noHallwayPassesThroughARoomItDoesNotServe() {
    for (long seed = 0; seed < 300; seed++) {
      PlacementResult result = placeWithSeed(seed);
      Map<String, DungeonNode> nodes = byPosition(result.getLayout());
      for (DungeonTunnel tunnel : result.getLayout().getTunnels()) {
        Coord[] ends = tunnel.getEnds();
        DungeonNode a = nodes.get(key(ends[0]));
        DungeonNode b = nodes.get(key(ends[1]));
        for (DungeonNode node : result.getLayout().getNodes()) {
          if (node == a || node == b) {
            continue;
          }
          int r = result.getPlacements().get(node).getRadius();
          int x = node.getPosition().getX();
          int z = node.getPosition().getZ();
          boolean through = Math.min(ends[0].getX(), ends[1].getX()) <= x + r
              && Math.max(ends[0].getX(), ends[1].getX()) >= x - r
              && Math.min(ends[0].getZ(), ends[1].getZ()) <= z + r
              && Math.max(ends[0].getZ(), ends[1].getZ()) >= z - r;
          assertThat(through).as("seed %d: hallway through %s", seed, result.getPlacements().get(node)).isFalse();
        }
      }
    }
  }

  @Test
  public void singleEntranceRoomsHaveExactlyOneHallway() {
    for (long seed = 0; seed < 300; seed++) {
      PlacementResult result = placeWithSeed(seed);
      for (Map.Entry<DungeonNode, Placement> entry : result.getPlacements().entrySet()) {
        if (entry.getValue().getType().requiresSingleEntrance()) {
          assertThat(entry.getKey().getEntrances()).as("seed %d %s", seed, entry.getValue()).hasSize(1);
        }
      }
    }
  }

  @Test
  public void entrancesMatchTheHallwaysTouchingEachNode() {
    for (long seed = 0; seed < 300; seed++) {
      LevelLayout layout = placeWithSeed(seed).getLayout();
      for (DungeonNode node : layout.getNodes()) {
        List<greymerk.roguelike.worldgen.Direction> expected = new ArrayList<>();
        for (DungeonTunnel tunnel : layout.getTunnels()) {
          tunnel.getEntrance(node.getPosition()).ifPresent(expected::add);
        }
        assertThat(node.getEntrances()).as("seed %d", seed).containsExactlyInAnyOrderElementsOf(expected);
        assertThat(node.getEntrances()).doesNotHaveDuplicates();
      }
    }
  }

  @Test
  public void roomsStayWithinRange() {
    for (long seed = 0; seed < 300; seed++) {
      for (DungeonNode node : placeWithSeed(seed).getLayout().getNodes()) {
        double distance = Math.hypot(
            node.getPosition().getX() - ORIGIN.getX(),
            node.getPosition().getZ() - ORIGIN.getZ());
        assertThat(distance).as("seed %d", seed).isLessThanOrEqualTo(RANGE);
      }
    }
  }

  @Test
  public void exitRoomIsADeadEndFarFromTheEntrance() {
    int far = 0;
    for (long seed = 0; seed < 100; seed++) {
      LevelLayout layout = placeWithSeed(seed).getLayout();
      Coord exit = layout.getEnd().getPosition();
      long exitTunnels = layout.getTunnels().stream().filter(tunnel -> tunnel.hasEnd(exit)).count();
      boolean joinedToEntrance = layout.getTunnels().stream().anyMatch(tunnel ->
          tunnel.hasEnd(layout.getStart().getPosition()) && tunnel.hasEnd(exit));
      assertThat(exitTunnels).as("seed %d exit hallways", seed).isEqualTo(1);
      assertThat(joinedToEntrance).as("seed %d exit beside entrance", seed).isFalse();

      double exitDistance = Math.hypot(exit.getX() - ORIGIN.getX(), exit.getZ() - ORIGIN.getZ());
      double farthest = layout.getNodes().stream()
          .mapToDouble(node -> Math.hypot(node.getPosition().getX() - ORIGIN.getX(), node.getPosition().getZ() - ORIGIN.getZ()))
          .max().orElse(0);
      if (exitDistance >= farthest * 0.7) {
        far++;
      }
    }
    assertThat(far).as("exits in the outer 30%% of the level, of 100").isGreaterThanOrEqualTo(90);
  }

  @Test
  public void bendNodesAreCornerRoomsWithTwoEntrances() {
    boolean sawBend = false;
    for (long seed = 0; seed < 100; seed++) {
      PlacementResult result = placeWithSeed(seed);
      for (Map.Entry<DungeonNode, Placement> entry : result.getPlacements().entrySet()) {
        if (entry.getValue().getType() == RoomType.CORNER) {
          sawBend = true;
          assertThat(entry.getKey().getEntrances()).hasSize(2);
        }
      }
    }
    assertThat(sawBend).isTrue();
  }

  @Test
  public void sameSeedGivesTheSameLayout() {
    for (long seed = 0; seed < 20; seed++) {
      List<String> first = positions(placeWithSeed(seed));
      List<String> second = positions(placeWithSeed(seed));
      assertThat(second).isEqualTo(first);
    }
  }

  @Test
  public void mostRequestedRoomsArePlaced() {
    int requested = rooms().size();
    int placedTotal = 0;
    for (long seed = 0; seed < 100; seed++) {
      placedTotal += requested - placeWithSeed(seed).getDropped().size();
    }
    assertThat(placedTotal / 100.0).isGreaterThan(requested * 0.8);
  }

  private static List<String> positions(PlacementResult result) {
    List<String> positions = new ArrayList<>();
    result.getLayout().getNodes().forEach(node -> positions.add(key(node.getPosition()) + node.getEntrances()));
    return positions;
  }
}
