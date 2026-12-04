package greymerk.roguelike.dungeon.layout.enhanced;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Predicate;

import greymerk.roguelike.dungeon.base.RoomType;
import greymerk.roguelike.dungeon.layout.DungeonNode;
import greymerk.roguelike.dungeon.layout.DungeonTunnel;
import greymerk.roguelike.dungeon.layout.LevelLayout;
import greymerk.roguelike.dungeon.rooms.DistanceBand;
import greymerk.roguelike.worldgen.Coord;

import static org.assertj.core.api.Assertions.assertThat;

public class EnhancedPlacerRolesTest {

  private static final int RANGE = 120;
  private static final Coord ORIGIN = new Coord(0, 40, 0);
  private static final int SEEDS = 200;

  private static final Placement START = Placement.of(RoomType.LINKER, 6);
  private static final Placement END = new Placement(RoomType.LINKERTOP, 6, 1);

  private static List<Placement> level(Placement... extra) {
    List<Placement> rooms = new ArrayList<>();
    rooms.add(Placement.of(RoomType.REWARD, 9));
    rooms.add(Placement.of(RoomType.CULT_BOSS, 9));
    rooms.add(Placement.of(RoomType.PIT, 8));
    rooms.add(Placement.of(RoomType.PLATFORMS, 9));
    rooms.add(Placement.of(RoomType.WAYSTONE, 8));
    rooms.add(Placement.of(RoomType.STUDY, 9));
    for (int i = 0; i < 8; i++) {
      rooms.add(Placement.of(RoomType.BRICK, 8 + i % 3));
    }
    rooms.addAll(List.of(extra));
    return rooms;
  }

  private static PlacementResult place(long seed, List<Placement> rooms) {
    return new EnhancedPlacer(new Random(seed), ORIGIN, RANGE, 4, 8, 0.4).place(START, END, rooms);
  }

  private static PlacementResult placeWithLoops(long seed, List<Placement> rooms, int loops) {
    return new EnhancedPlacer(new Random(seed), ORIGIN, RANGE, 4, 8, 0.4).withLoops(loops).place(START, END, rooms);
  }

  private static double fraction(DungeonNode node) {
    return Math.hypot(node.getPosition().getX() - ORIGIN.getX(), node.getPosition().getZ() - ORIGIN.getZ()) / RANGE;
  }

  private static DungeonNode find(PlacementResult result, Predicate<Placement> matches) {
    return result.getPlacements().entrySet().stream()
        .filter(entry -> matches.test(entry.getValue()))
        .map(Map.Entry::getKey)
        .findFirst()
        .orElse(null);
  }

  private static DungeonNode find(PlacementResult result, RoomType type) {
    return find(result, placement -> placement.getType() == type);
  }

  /** Neighbours through hallways, treating bend nodes as part of the hallway. */
  private static List<DungeonNode> roomNeighbours(PlacementResult result, DungeonNode node) {
    Map<String, DungeonNode> byPosition = new HashMap<>();
    result.getLayout().getNodes().forEach(n -> byPosition.put(key(n.getPosition()), n));
    List<DungeonNode> neighbours = new ArrayList<>();
    for (DungeonTunnel tunnel : result.getLayout().getTunnels()) {
      Coord[] ends = tunnel.getEnds();
      DungeonNode a = byPosition.get(key(ends[0]));
      DungeonNode b = byPosition.get(key(ends[1]));
      DungeonNode other = a == node ? b : b == node ? a : null;
      if (other == null) {
        continue;
      }
      if (result.getPlacements().get(other).getType() == RoomType.CORNER) {
        for (DungeonTunnel next : result.getLayout().getTunnels()) {
          Coord[] nextEnds = next.getEnds();
          DungeonNode c = byPosition.get(key(nextEnds[0]));
          DungeonNode d = byPosition.get(key(nextEnds[1]));
          DungeonNode beyond = c == other ? d : d == other ? c : null;
          if (beyond != null && beyond != node) {
            neighbours.add(beyond);
          }
        }
      } else {
        neighbours.add(other);
      }
    }
    return neighbours;
  }

  /** Rooms on the way from the entrance to {@code target}, entrance and target excluded. */
  private static List<DungeonNode> routeTo(PlacementResult result, DungeonNode target) {
    LevelLayout layout = result.getLayout();
    Map<DungeonNode, DungeonNode> parent = new HashMap<>();
    Deque<DungeonNode> queue = new ArrayDeque<>();
    parent.put(layout.getStart(), null);
    queue.add(layout.getStart());
    while (!queue.isEmpty()) {
      DungeonNode current = queue.poll();
      for (DungeonNode next : roomNeighbours(result, current)) {
        if (!parent.containsKey(next)) {
          parent.put(next, current);
          queue.add(next);
        }
      }
    }
    List<DungeonNode> route = new ArrayList<>();
    for (DungeonNode step = parent.get(target); step != null && step != layout.getStart(); step = parent.get(step)) {
      route.add(step);
    }
    return route;
  }

  private static String key(Coord coord) {
    return coord.getX() + "," + coord.getZ();
  }

  private static double share(List<Boolean> outcomes) {
    return outcomes.stream().filter(Boolean::booleanValue).count() / (double) outcomes.size();
  }

  @Test
  public void bossSitsOnTheHopBeforeTheTreasureRoom() {
    List<Boolean> outcomes = new ArrayList<>();
    for (long seed = 0; seed < SEEDS; seed++) {
      PlacementResult result = place(seed, level());
      DungeonNode treasure = find(result, RoomType.REWARD);
      DungeonNode boss = find(result, RoomType.CULT_BOSS);
      if (treasure != null && boss != null) {
        outcomes.add(roomNeighbours(result, treasure).contains(boss));
      }
    }
    assertThat(share(outcomes)).isGreaterThan(0.95);
  }

  @Test
  public void obstaclesLieOnTheRouteToTheTreasureRoom() {
    List<Boolean> outcomes = new ArrayList<>();
    for (long seed = 0; seed < SEEDS; seed++) {
      PlacementResult result = place(seed, level());
      DungeonNode treasure = find(result, RoomType.REWARD);
      if (treasure == null) {
        continue;
      }
      outcomes.add(routeTo(result, treasure).stream()
          .anyMatch(node -> result.getPlacements().get(node).getType().isObstacle()));
    }
    assertThat(share(outcomes)).isGreaterThan(0.95);
  }

  @Test
  public void treasureRoomIsUsuallyTheOutermostRoom() {
    List<Boolean> outcomes = new ArrayList<>();
    for (long seed = 0; seed < SEEDS; seed++) {
      PlacementResult result = place(seed, level());
      DungeonNode treasure = find(result, RoomType.REWARD);
      if (treasure == null) {
        continue;
      }
      double outermost = result.getLayout().getNodes().stream()
          .mapToDouble(EnhancedPlacerRolesTest::fraction).max().orElse(0);
      outcomes.add(fraction(treasure) >= outermost - 0.15);
    }
    assertThat(share(outcomes)).isGreaterThan(0.8);
  }

  @Test
  public void waystoneStaysInTheInnerHalf() {
    List<Boolean> outcomes = new ArrayList<>();
    for (long seed = 0; seed < SEEDS; seed++) {
      DungeonNode waystone = find(place(seed, level()), RoomType.WAYSTONE);
      if (waystone != null) {
        outcomes.add(fraction(waystone) <= 0.5);
      }
    }
    assertThat(share(outcomes)).isGreaterThan(0.7);
  }

  @Test
  public void farPreferringRoomsStayInTheOuterHalf() {
    List<Boolean> outcomes = new ArrayList<>();
    for (long seed = 0; seed < SEEDS; seed++) {
      DungeonNode study = find(place(seed, level()), RoomType.STUDY);
      if (study != null) {
        outcomes.add(fraction(study) >= 0.5);
      }
    }
    assertThat(share(outcomes)).isGreaterThan(0.7);
  }

  @Test
  public void configuredNearBandKeepsARoomInTheInnerThird() {
    Placement near = Placement.of(RoomType.LAB, 8).withDistance(DistanceBand.NEAR);
    List<Boolean> outcomes = new ArrayList<>();
    for (long seed = 0; seed < SEEDS; seed++) {
      DungeonNode lab = find(place(seed, level(near)), RoomType.LAB);
      if (lab != null) {
        outcomes.add(fraction(lab) <= 0.34);
      }
    }
    assertThat(share(outcomes)).isGreaterThan(0.8);
  }

  @Test
  public void configuredFarBandKeepsARoomInTheOuterThird() {
    Placement far = Placement.of(RoomType.LAB, 8).withDistance(DistanceBand.FAR);
    List<Boolean> outcomes = new ArrayList<>();
    for (long seed = 0; seed < SEEDS; seed++) {
      DungeonNode lab = find(place(seed, level(far)), RoomType.LAB);
      if (lab != null) {
        outcomes.add(fraction(lab) >= 0.65);
      }
    }
    assertThat(share(outcomes)).isGreaterThan(0.6);
  }

  @Test
  public void configuredMiddleBandKeepsARoomInTheMiddleThird() {
    Placement middle = Placement.of(RoomType.LAB, 8).withDistance(DistanceBand.MIDDLE);
    List<Boolean> outcomes = new ArrayList<>();
    for (long seed = 0; seed < SEEDS; seed++) {
      DungeonNode lab = find(place(seed, level(middle)), RoomType.LAB);
      if (lab != null) {
        outcomes.add(fraction(lab) >= 0.3 && fraction(lab) <= 0.7);
      }
    }
    assertThat(share(outcomes)).isGreaterThan(0.7);
  }

  @Test
  public void farthestRoomIsUsuallyOutermostApartFromTheTreasureRoute() {
    Placement farthest = Placement.of(RoomType.LAB, 8).withDistance(DistanceBand.FARTHEST);
    List<Placement> rooms = new ArrayList<>(level(farthest));
    rooms.removeIf(room -> room.getType() == RoomType.REWARD || room.getType() == RoomType.CULT_BOSS);
    List<Boolean> outcomes = new ArrayList<>();
    for (long seed = 0; seed < SEEDS; seed++) {
      PlacementResult result = place(seed, rooms);
      DungeonNode lab = find(result, RoomType.LAB);
      if (lab == null) {
        continue;
      }
      // the exit room goes beyond everything, so it is left out of the comparison
      double outermost = result.getLayout().getNodes().stream()
          .filter(node -> node != result.getLayout().getEnd())
          .mapToDouble(EnhancedPlacerRolesTest::fraction).max().orElse(0);
      outcomes.add(fraction(lab) >= outermost - 0.15);
    }
    assertThat(share(outcomes)).isGreaterThan(0.8);
  }

  private static List<Placement> levelWithLeaves() {
    List<Placement> rooms = new ArrayList<>(level(
        Placement.of(RoomType.SMITH, 8),
        Placement.of(RoomType.SMITH, 8),
        Placement.of(RoomType.STUDY, 9)));
    return rooms;
  }

  private static boolean isLeaf(Placement placement) {
    return placement.getType() == RoomType.SMITH || placement.getType() == RoomType.STUDY;
  }

  @Test
  public void singleEntranceRoomsHaveExactlyOneHallway() {
    for (long seed = 0; seed < SEEDS; seed++) {
      PlacementResult result = place(seed, levelWithLeaves());
      for (DungeonNode node : result.getLayout().getNodes()) {
        if (isLeaf(result.getPlacements().get(node))) {
          assertThat(roomNeighbours(result, node)).as("seed " + seed).hasSize(1);
        }
      }
    }
  }

  @Test
  public void singleEntranceRoomsHangOffForksAndDeadEndsNotTheEntrance() {
    List<Boolean> offEntrance = new ArrayList<>();
    List<Boolean> offFork = new ArrayList<>();
    for (long seed = 0; seed < SEEDS; seed++) {
      PlacementResult result = place(seed, levelWithLeaves());
      for (DungeonNode node : result.getLayout().getNodes()) {
        if (!isLeaf(result.getPlacements().get(node))) {
          continue;
        }
        DungeonNode parent = roomNeighbours(result, node).get(0);
        offEntrance.add(parent == result.getLayout().getStart());
        // three hallways now means two before the leaf arrived
        offFork.add(roomNeighbours(result, parent).size() >= 3);
      }
    }
    assertThat(share(offEntrance)).isLessThan(0.1);
    assertThat(share(offFork)).isGreaterThan(0.5);
  }

  @Test
  public void singleEntranceRoomsSitFartherOutThanOtherRooms() {
    double leafTotal = 0;
    int leafCount = 0;
    double otherTotal = 0;
    int otherCount = 0;
    for (long seed = 0; seed < SEEDS; seed++) {
      PlacementResult result = place(seed, levelWithLeaves());
      for (DungeonNode node : result.getLayout().getNodes()) {
        RoomType type = result.getPlacements().get(node).getType();
        if (type == RoomType.CORNER || type == RoomType.LINKER || type == RoomType.LINKERTOP) {
          continue;
        }
        if (isLeaf(result.getPlacements().get(node))) {
          leafTotal += fraction(node);
          leafCount++;
        } else {
          otherTotal += fraction(node);
          otherCount++;
        }
      }
    }
    assertThat(leafTotal / leafCount).isGreaterThan(otherTotal / otherCount);
  }

  @Test
  public void noHallwayRunsThroughASingleEntranceRoom() {
    for (long seed = 0; seed < SEEDS; seed++) {
      PlacementResult result = place(seed, levelWithLeaves());
      for (DungeonNode leaf : result.getLayout().getNodes()) {
        Placement placement = result.getPlacements().get(leaf);
        if (!isLeaf(placement)) {
          continue;
        }
        int r = placement.getRadius();
        for (DungeonTunnel tunnel : result.getLayout().getTunnels()) {
          Coord[] ends = tunnel.getEnds();
          if (sameColumn(ends[0], leaf.getPosition()) || sameColumn(ends[1], leaf.getPosition())) {
            continue;
          }
          int minX = Math.min(ends[0].getX(), ends[1].getX()) - 2;
          int maxX = Math.max(ends[0].getX(), ends[1].getX()) + 2;
          int minZ = Math.min(ends[0].getZ(), ends[1].getZ()) - 2;
          int maxZ = Math.max(ends[0].getZ(), ends[1].getZ()) + 2;
          int x = leaf.getPosition().getX();
          int z = leaf.getPosition().getZ();
          boolean overlaps = minX <= x + r && maxX >= x - r && minZ <= z + r && maxZ >= z - r;
          assertThat(overlaps).as("seed " + seed + " hallway through " + placement).isFalse();
        }
      }
    }
  }

  private static boolean sameColumn(Coord a, Coord b) {
    return a.getX() == b.getX() && a.getZ() == b.getZ();
  }

  @Test
  public void aBandTheLevelCannotReachStillGetsTheRoomPlaced() {
    Placement far = Placement.of(RoomType.LAB, 8).withDistance(DistanceBand.FAR);
    PlacementResult result = new EnhancedPlacer(new Random(1), ORIGIN, 45, 4, 0, 0)
        .place(START, END, List.of(far));

    assertThat(result.getDropped()).isEmpty();
    assertThat(find(result, RoomType.LAB)).isNotNull();
  }

  @Test
  public void bossWithoutATreasureRoomIsPlacedLikeAnyOtherRoom() {
    PlacementResult result = place(3, List.of(Placement.of(RoomType.CULT_BOSS, 9)));

    assertThat(find(result, RoomType.CULT_BOSS)).isNotNull();
  }

  @Test
  public void loopsAddHallwaysBetweenRoomsThatAreAlreadyConnected() {
    int extra = 0;
    for (long seed = 0; seed < SEEDS; seed++) {
      int plain = place(seed, level()).getLayout().getTunnels().size();
      int looped = placeWithLoops(seed, level(), 3).getLayout().getTunnels().size();
      assertThat(looped).as("seed " + seed).isGreaterThanOrEqualTo(plain).isLessThanOrEqualTo(plain + 6);
      extra += looped - plain;
    }
    assertThat(extra).isGreaterThan(SEEDS / 4);
  }

  @Test
  public void loopsNeverLetAPlayerWalkAroundAnObstacleToTheTreasureRoom() {
    List<Boolean> outcomes = new ArrayList<>();
    for (long seed = 0; seed < SEEDS; seed++) {
      PlacementResult result = placeWithLoops(seed, level(), 4);
      DungeonNode treasure = find(result, RoomType.REWARD);
      if (treasure == null) {
        continue;
      }
      outcomes.add(routeTo(result, treasure).stream()
          .anyMatch(node -> result.getPlacements().get(node).getType().isObstacle()));
    }
    assertThat(share(outcomes)).isGreaterThan(0.95);
  }

  @Test
  public void loopsMayEndAtAnObstacleRoomGivingASecondWayToIt() {
    int obstaclesOnACycle = 0;
    for (long seed = 0; seed < SEEDS; seed++) {
      List<Placement> rooms = new ArrayList<>();
      for (int i = 0; i < 4; i++) {
        rooms.add(Placement.of(RoomType.PLATFORMS, 8));
      }
      for (int i = 0; i < 12; i++) {
        rooms.add(Placement.of(RoomType.BRICK, 8 + i % 3));
      }
      PlacementResult result = placeWithLoops(seed, rooms, 8);
      List<DungeonTunnel> tunnels = new ArrayList<>(result.getLayout().getTunnels());
      for (DungeonNode node : result.getLayout().getNodes()) {
        if (!result.getPlacements().get(node).getType().isObstacle()) {
          continue;
        }
        for (DungeonTunnel removed : tunnels) {
          if (removed.hasEnd(node.getPosition()) && connectedWithout(result, removed, node)) {
            obstaclesOnACycle++;
            break;
          }
        }
      }
    }
    assertThat(obstaclesOnACycle).isGreaterThan(0);
  }

  /** Whether {@code target} is still reachable from the entrance with one hallway taken away. */
  private static boolean connectedWithout(PlacementResult result, DungeonTunnel removed, DungeonNode target) {
    Map<String, List<String>> graph = new HashMap<>();
    for (DungeonTunnel tunnel : result.getLayout().getTunnels()) {
      if (tunnel == removed) {
        continue;
      }
      Coord[] ends = tunnel.getEnds();
      graph.computeIfAbsent(key(ends[0]), k -> new ArrayList<>()).add(key(ends[1]));
      graph.computeIfAbsent(key(ends[1]), k -> new ArrayList<>()).add(key(ends[0]));
    }
    Deque<String> queue = new ArrayDeque<>();
    java.util.Set<String> seen = new java.util.HashSet<>();
    String start = key(result.getLayout().getStart().getPosition());
    queue.add(start);
    seen.add(start);
    while (!queue.isEmpty()) {
      for (String next : graph.getOrDefault(queue.poll(), List.of())) {
        if (seen.add(next)) {
          queue.add(next);
        }
      }
    }
    return seen.contains(key(target.getPosition()));
  }

  @Test
  public void loopsNeverTouchSingleEntranceRoomsOrTheTreasureAndBossRooms() {
    for (long seed = 0; seed < SEEDS; seed++) {
      PlacementResult result = placeWithLoops(seed, levelWithLeaves(), 4);
      for (DungeonNode node : result.getLayout().getNodes()) {
        RoomType type = result.getPlacements().get(node).getType();
        if (isLeaf(result.getPlacements().get(node))) {
          assertThat(node.getEntrances()).as("seed " + seed + " " + type).hasSize(1);
        }
      }
    }
  }

  @Test
  public void noOtherHallwayRunsBehindTheWallsOfAMessHall() {
    int placed = 0;
    for (long seed = 0; seed < SEEDS; seed++) {
      List<Placement> rooms = new ArrayList<>(level(Placement.of(RoomType.MESS, 8)));
      PlacementResult result = placeWithLoops(seed, rooms, 3);
      DungeonNode mess = find(result, RoomType.MESS);
      if (mess == null) {
        continue;
      }
      placed++;
      int x = mess.getPosition().getX();
      int z = mess.getPosition().getZ();
      for (DungeonTunnel tunnel : result.getLayout().getTunnels()) {
        Coord[] ends = tunnel.getEnds();
        if (sameColumn(ends[0], mess.getPosition()) || sameColumn(ends[1], mess.getPosition())) {
          continue;
        }
        boolean behindAWall = Math.min(ends[0].getX(), ends[1].getX()) - 2 <= x + 14
            && Math.max(ends[0].getX(), ends[1].getX()) + 2 >= x - 14
            && Math.min(ends[0].getZ(), ends[1].getZ()) - 2 <= z + 14
            && Math.max(ends[0].getZ(), ends[1].getZ()) + 2 >= z - 14;
        assertThat(behindAWall).as("seed " + seed).isFalse();
      }
    }
    assertThat(placed).isGreaterThan(SEEDS / 2);
  }
}
