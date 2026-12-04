package greymerk.roguelike.dungeon.layout;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import greymerk.roguelike.dungeon.Dungeon;
import greymerk.roguelike.dungeon.base.BaseRoom;
import greymerk.roguelike.dungeon.base.RoomType;
import greymerk.roguelike.worldgen.Bounded;
import greymerk.roguelike.worldgen.Coord;
import greymerk.roguelike.worldgen.Direction;

public class LevelLayout {

  private final List<DungeonNode> nodes = new ArrayList<>();
  private final List<DungeonTunnel> tunnels = new ArrayList<>();
  private DungeonNode start;
  private DungeonNode end;
  private Random random = new Random(0);

  public DungeonNode getStart() {
    return start;
  }

  public void setStart(DungeonNode start) {
    this.start = start;
    addNode(start);
  }

  public DungeonNode getEnd() {
    return end;
  }

  public void setEnd(DungeonNode end) {
    this.end = end;
    addNode(end);
  }

  public void addNode(DungeonNode node) {
    nodes.add(node);
  }

  public void addTunnel(DungeonTunnel tunnel) {
    tunnels.add(tunnel);
  }

  public void addTunnels(List<DungeonTunnel> tunnels) {
    this.tunnels.addAll(tunnels);
  }

  public List<DungeonNode> getNodes() {
    return nodes;
  }

  public List<DungeonTunnel> getTunnels() {
    return tunnels;
  }

  public void setStartEnd(Random rand, DungeonNode start) {
    this.start = start;
    this.end = start;

    int attempts = 0;
    do {
      end = nodes.get(rand.nextInt(nodes.size()));
      attempts++;
    } while (end == this.start || start.getDistance(end) > (16 + attempts * 2));


    // todo: experiment with alternative layout start selection
//    end = nodes.stream().filter(node -> node != start).max(Comparator.comparingDouble(node -> node.getDistance(start))).orElse(start);
//    end = nodes.stream().filter(node -> node != start)
//        .max(Comparator.comparingDouble(node -> largestXZDistance(start, node))).orElse(start);

//    int attemptsRemaining = 3;
//    while (end == start && attemptsRemaining > 0) {
//      attemptsRemaining--;
//      end = nodes.get(nodes.size() - 1);
//    }
  }

  private int largestXZDistance(DungeonNode start, DungeonNode node) {
    return Math.abs(start.getPosition().getX() - node.getPosition().getX()) + Math.abs(start.getPosition().getZ() - node.getPosition().getZ());
  }

  private boolean anyTunnelsOverlap(DungeonNode node, int size) {
    return getTunnels().stream()
        .anyMatch(tunnel -> node.overlaps(size, tunnel));
  }

  public void setRandom(Random random) {
    this.random = random;
  }

  public DungeonNode getBestFit(BaseRoom room) {
    RoomType type = room.getRoomType();
    if (room.requiresSingleEntrance()) {
      return findSingleEntranceNode(room).orElse(null);
    }
    Optional<DungeonNode> placed = findPlacementPreference(room, type);
    if (placed.isPresent()) {
      return placed.get();
    }
    if (room.prefersMultipleEntrances()) {
      Optional<DungeonNode> intersection = findIntersectionNode(room);
      if (intersection.isPresent()) {
        return intersection.get();
      }
    }
    return findFirstNonOverlappingNode(room)
        .orElseGet(this::findFirstConnectingNode);
  }

  /** Empty blocks left between a spur room and the room it hangs off, before extra spacing. */
  private static final int SPUR_GAP = 6;
  private static final int[] SPUR_EXTRA_SPACING = {0, 6, 12, 18};

  /**
   * Adds a new room node on a one-hallway spur off an existing room and gives it {@code room}, for
   * a room that no existing node suits. Rooms that already fork are tried first, outermost first;
   * rooms that cannot take another door are skipped. The spur stays within {@code range} blocks of
   * the level's start and clear of every other room and hallway. Returns the new node, or null
   * when no side anywhere has space.
   */
  public DungeonNode growSpur(BaseRoom room, int range) {
    List<DungeonNode> parents = nodes.stream()
        .filter(node -> node != end)
        .filter(this::canTakeAnotherDoor)
        .sorted(Comparator
            .comparing((DungeonNode node) -> node.getEntrances().size() >= 3 ? 0 : 1)
            .thenComparing(Comparator.comparingDouble((DungeonNode node) -> node.getDistance(start)).reversed()))
        .collect(Collectors.toList());
    for (DungeonNode parent : parents) {
      List<Direction> sides = new ArrayList<>(Direction.CARDINAL);
      sides.removeAll(parent.getEntrances());
      java.util.Collections.shuffle(sides, random);
      for (int extra : SPUR_EXTRA_SPACING) {
        for (Direction side : sides) {
          DungeonNode child = trySpur(parent, side, room, range, extra);
          if (child != null) {
            return child;
          }
        }
      }
    }
    return null;
  }

  private boolean canTakeAnotherDoor(DungeonNode node) {
    BaseRoom room = node.getRoom();
    if (node.getEntrances().size() >= Direction.CARDINAL.size()) {
      return false;
    }
    return room == null
        || !(room.requiresSingleEntrance() || room.getRoomType().prefersCleanSides());
  }

  private DungeonNode trySpur(DungeonNode parent, Direction side, BaseRoom room, int range, int extraSpacing) {
    int distance = parent.getSize() + room.getSize() + DungeonNode.ENCASING_SIZE + SPUR_GAP + extraSpacing;
    Coord position = parent.getPosition().translate(side, distance);
    DungeonNode child = new DungeonNode(new ArrayList<>(List.of(side.reverse())), position);
    child.setDungeon(room);

    double fromStart = Math.hypot(
        position.getX() - start.getPosition().getX(),
        position.getZ() - start.getPosition().getZ());
    if (fromStart > range) {
      return null;
    }
    if (overlaps(child, child.getSize())) {
      return null;
    }
    DungeonTunnel tunnel = new DungeonTunnel(parent.getPosition(), position.copy());
    for (DungeonNode other : nodes) {
      if (other != parent && other.collide(tunnel)) {
        return null;
      }
    }
    for (DungeonTunnel other : tunnels) {
      if (!other.hasEnd(parent.getPosition()) && other.collide(tunnel)) {
        return null;
      }
    }
    parent.getEntrances().add(side);
    nodes.add(child);
    tunnels.add(tunnel);
    return child;
  }

  /** Distance out to the strip behind a room wall that is checked for other hallways. */
  private static final int BEHIND_WALL_CENTRE = 10;
  private static final int BEHIND_WALL_RADIUS = 4;
  /** A hallway centre line this close (in blocks from the room centre) can be joined by a doorway. */
  private static final int MAX_DOORWAY_REACH = 12;

  /**
   * Non-entrance sides of {@code node} with a hallway of another branch running behind the wall.
   * Tunnels that end at the node itself are ignored.
   */
  public Set<Direction> sidesWithNeighbours(DungeonNode node) {
    Set<Direction> sides = new LinkedHashSet<>();
    for (Direction side : Direction.CARDINAL) {
      if (node.getEntrances().contains(side)) {
        continue;
      }
      Bounded strip = node.getPosition().translate(side, BEHIND_WALL_CENTRE)
          .down()
          .newRect(BEHIND_WALL_RADIUS)
          .withHeight(Dungeon.VERTICAL_SPACING);
      boolean blocked = tunnels.stream()
          .filter(tunnel -> !node.connectsTo(tunnel))
          .anyMatch(tunnel -> tunnel.collide(strip));
      if (blocked) {
        sides.add(side);
      }
    }
    return sides;
  }

  /**
   * For each non-entrance side, how far out from the room centre another branch's hallway crosses
   * the straight line through that wall, if within doorway reach. Absent when there is none.
   */
  public Map<Direction, Integer> hallwaysStraightAhead(DungeonNode node) {
    Map<Direction, Integer> reach = new HashMap<>();
    for (Direction side : Direction.CARDINAL) {
      if (node.getEntrances().contains(side)) {
        continue;
      }
      for (int distance = BEHIND_WALL_CENTRE; distance <= MAX_DOORWAY_REACH; distance++) {
        String probe = key(node.getPosition().translate(side, distance));
        boolean hallwayHere = tunnels.stream()
            .filter(tunnel -> !node.connectsTo(tunnel))
            .anyMatch(tunnel -> tunnel.getTunnel().stream().anyMatch(coord -> key(coord).equals(probe)));
        if (hallwayHere) {
          reach.put(side, distance);
          break;
        }
      }
    }
    return reach;
  }

  private boolean hasCleanSides(DungeonNode node) {
    int nonDoors = Direction.CARDINAL.size() - (int) node.getEntrances().stream().distinct().count();
    int clean = nonDoors - sidesWithNeighbours(node).size();
    return clean >= Math.min(2, nonDoors);
  }

  private Optional<DungeonNode> findPlacementPreference(BaseRoom room, RoomType type) {
    if (type.prefersCleanSides()) {
      return emptyFittingNodes(room).filter(this::hasCleanSides).findFirst();
    }
    if (type == RoomType.REWARD) {
      Map<DungeonNode, Integer> depths = hopDepths();
      return emptyFittingNodes(room)
          .filter(depths::containsKey)
          .max(Comparator.comparingInt(depths::get));
    }
    if (type == RoomType.CULT_BOSS) {
      return findBossNode(room);
    }
    if (type == RoomType.WAYSTONE) {
      return findCentralNode(room);
    }
    if (type.prefersFarFromEntrance()) {
      return pickFromFarHalf(emptyFittingNodes(room).collect(Collectors.toList()));
    }
    if (type.isObstacle()) {
      return findObstacleNode(room, type);
    }
    return Optional.empty();
  }

  /** The hop before the treasure room, else one hop further back. */
  private Optional<DungeonNode> findBossNode(BaseRoom room) {
    Optional<DungeonNode> reward = nodesWithRoomType(RoomType.REWARD).findFirst();
    if (!reward.isPresent()) {
      return Optional.empty();
    }
    Map<DungeonNode, DungeonNode> parents = bfs().parents;
    List<DungeonNode> fitting = emptyFittingNodes(room).collect(Collectors.toList());
    DungeonNode candidate = parents.get(reward.get());
    for (int hop = 0; hop < 2 && candidate != null; hop++) {
      if (fitting.contains(candidate)) {
        return Optional.of(candidate);
      }
      candidate = parents.get(candidate);
    }
    return Optional.empty();
  }

  /** Nearest the XZ centre of all nodes; ties go to the shallower node. */
  private Optional<DungeonNode> findCentralNode(BaseRoom room) {
    if (nodes.isEmpty()) {
      return Optional.empty();
    }
    double cx = nodes.stream().mapToInt(node -> node.getPosition().getX()).average().orElse(0);
    double cz = nodes.stream().mapToInt(node -> node.getPosition().getZ()).average().orElse(0);
    Map<DungeonNode, Integer> depths = hopDepths();
    return emptyFittingNodes(room)
        .min(Comparator
            .comparingDouble((DungeonNode node) -> distanceSquared(node, cx, cz))
            .thenComparingInt(node -> depths.getOrDefault(node, Integer.MAX_VALUE)));
  }

  private static double distanceSquared(DungeonNode node, double cx, double cz) {
    double dx = node.getPosition().getX() - cx;
    double dz = node.getPosition().getZ() - cz;
    return dx * dx + dz * dz;
  }

  private Optional<DungeonNode> findObstacleNode(BaseRoom room, RoomType type) {
    Set<DungeonNode> route = routeToFarRooms();
    if (route.isEmpty()) {
      return Optional.empty();
    }
    List<DungeonNode> onRoute = emptyFittingNodes(room)
        .filter(route::contains)
        .collect(Collectors.toList());
    if (type.prefersMultipleEntrances()) {
      Optional<DungeonNode> intersection = onRoute.stream()
          .filter(node -> entranceCount(node) >= 2)
          .max(Comparator.comparingInt(this::entranceCount));
      if (intersection.isPresent()) {
        return intersection;
      }
    }
    return onRoute.stream().findFirst();
  }

  /** Nodes on the way from the entrance to the treasure room, boss room and far-preferring rooms. */
  private Set<DungeonNode> routeToFarRooms() {
    Bfs bfs = bfs();
    Set<DungeonNode> route = new LinkedHashSet<>();
    for (DungeonNode node : nodes) {
      BaseRoom assigned = node.getRoom();
      if (assigned == null) {
        continue;
      }
      RoomType type = assigned.getRoomType();
      if (type != RoomType.REWARD && type != RoomType.CULT_BOSS && !type.prefersFarFromEntrance()) {
        continue;
      }
      DungeonNode step = node;
      while (step != null && bfs.parents.containsKey(step)) {
        step = bfs.parents.get(step);
        if (step != null && step != start && step != end && step.isNotYetGenerated()) {
          route.add(step);
        }
      }
    }
    return route;
  }

  /** Random node from the deeper half (by hop depth) of the candidates. */
  private Optional<DungeonNode> pickFromFarHalf(List<DungeonNode> candidates) {
    Map<DungeonNode, Integer> depths = hopDepths();
    List<DungeonNode> reachable = candidates.stream()
        .filter(depths::containsKey)
        .sorted(Comparator.comparingInt((DungeonNode node) -> depths.get(node)).reversed())
        .collect(Collectors.toList());
    if (reachable.isEmpty()) {
      return Optional.empty();
    }
    int farHalf = (reachable.size() + 1) / 2;
    return Optional.of(reachable.get(random.nextInt(farHalf)));
  }

  private Stream<DungeonNode> nodesWithRoomType(RoomType type) {
    return nodes.stream()
        .filter(node -> node.getRoom() != null && node.getRoom().getRoomType() == type);
  }

  /** Hops from the entrance room along tunnels; nodes the entrance cannot reach are absent. */
  public Map<DungeonNode, Integer> hopDepths() {
    return bfs().depths;
  }

  /** Nodes from the one after the entrance up to and including {@code node}; empty if unreachable. */
  public List<DungeonNode> pathFromStart(DungeonNode node) {
    Bfs bfs = bfs();
    LinkedList<DungeonNode> path = new LinkedList<>();
    if (!bfs.depths.containsKey(node)) {
      return path;
    }
    for (DungeonNode step = node; step != null && step != start; step = bfs.parents.get(step)) {
      path.addFirst(step);
    }
    return path;
  }

  private static final class Bfs {
    final Map<DungeonNode, Integer> depths = new HashMap<>();
    final Map<DungeonNode, DungeonNode> parents = new HashMap<>();
  }

  private Bfs bfs() {
    Bfs result = new Bfs();
    if (start == null) {
      return result;
    }
    Map<String, DungeonNode> byPosition = new HashMap<>();
    for (DungeonNode node : nodes) {
      byPosition.put(key(node.getPosition()), node);
    }
    Map<DungeonNode, List<DungeonNode>> adjacency = new HashMap<>();
    for (DungeonTunnel tunnel : tunnels) {
      Coord[] ends = tunnel.getEnds();
      DungeonNode a = byPosition.get(key(ends[0]));
      DungeonNode b = byPosition.get(key(ends[1]));
      if (a != null && b != null && a != b) {
        adjacency.computeIfAbsent(a, k -> new ArrayList<>()).add(b);
        adjacency.computeIfAbsent(b, k -> new ArrayList<>()).add(a);
      }
    }
    Deque<DungeonNode> queue = new ArrayDeque<>();
    result.depths.put(start, 0);
    queue.add(start);
    while (!queue.isEmpty()) {
      DungeonNode current = queue.poll();
      for (DungeonNode next : adjacency.getOrDefault(current, new ArrayList<>())) {
        if (!result.depths.containsKey(next)) {
          result.depths.put(next, result.depths.get(current) + 1);
          result.parents.put(next, current);
          queue.add(next);
        }
      }
    }
    return result;
  }

  private static String key(Coord coord) {
    return coord.getX() + "," + coord.getY() + "," + coord.getZ();
  }

  private Optional<DungeonNode> findIntersectionNode(BaseRoom room) {
    return emptyFittingNodes(room)
        .filter(node -> entranceCount(node) >= 2)
        .max(Comparator.comparingInt(this::entranceCount));
  }

  /**
   * A single-entrance room has solid sides, so a hallway belonging to another branch must not run
   * through or beside its footprint. The tunnel that ends at the node itself is excluded by
   * {@link DungeonNode#overlaps(int, DungeonTunnel)}.
   */
  private Optional<DungeonNode> findSingleEntranceNode(BaseRoom room) {
    int size = room.getSize() + DungeonNode.ENCASING_SIZE;
    List<DungeonNode> fitting = emptyFittingNodes(room)
        .filter(node -> entranceCount(node) == 1)
        .filter(node -> !anyTunnelsOverlap(node, size))
        .collect(Collectors.toList());
    if (!fitting.isEmpty()) {
      if (room.getRoomType().prefersFarFromEntrance()) {
        Optional<DungeonNode> far = pickFromFarHalf(fitting);
        if (far.isPresent()) {
          return far;
        }
      }
      return Optional.of(fitting.get(0));
    }
    return emptyNodes()
        .filter(node -> entranceCount(node) == 1)
        .filter(node -> !anyTunnelsOverlap(node, size))
        .findFirst();
  }

  private Optional<DungeonNode> findFirstNonOverlappingNode(BaseRoom room) {
    return emptyFittingNodes(room).findFirst();
  }

  private Stream<DungeonNode> emptyFittingNodes(BaseRoom room) {
    int size = room.getSize() + DungeonNode.ENCASING_SIZE;
    return emptyNodes()
        .filter(node -> !node.hasOverlappingNode(size, getNodes()));
  }

  private Stream<DungeonNode> emptyNodes() {
    return getNodes().stream()
        .filter(this::isNotEdgeNode)
        .filter(DungeonNode::isNotYetGenerated);
  }

  private int entranceCount(DungeonNode node) {
    return (int) node.getEntrances().stream().distinct().count();
  }

  private DungeonNode findFirstConnectingNode() {
    return getNodes().stream()
        .filter(this::isNotEdgeNode)
        .filter(DungeonNode::isNotYetGenerated)
        .findFirst()
        .orElse(null);
  }

  private boolean overlaps(DungeonNode node, int size) {
    return anyTunnelsOverlap(node, size) || node.hasOverlappingNode(size, this.getNodes());
  }

  private boolean isNotEdgeNode(DungeonNode node) {
    return !isEdgeNode(node);
  }

  private boolean isEdgeNode(DungeonNode node) {
    return node == start || node == end;
  }

  public boolean hasEmptyRooms() {
    return nodes.stream()
        .filter(this::isNotEdgeNode)
        .anyMatch(DungeonNode::isNotYetGenerated);
  }

  public List<Bounded> getBoundingBoxes() {
    List<Bounded> boxes = new ArrayList<>();
    boxes.addAll(nodes);
    boxes.addAll(tunnels);
    return boxes;
  }

  public boolean isStartOrEnd(DungeonNode node) {
    return getStart() == node || node == getEnd();
  }

  public boolean containsRoomAt(Coord coord) {
    return getNodes().stream().anyMatch(node -> node.contains(coord));
  }

  public boolean containsTunnelAt(Coord coord) {
    return getTunnels().stream().anyMatch(tunnel -> tunnel.containsCoord(coord));
  }

  public List<Float> getLevelBoundingBox() {
    float maxX = Integer.MIN_VALUE;
    float maxY = Integer.MIN_VALUE;
    float maxZ = Integer.MIN_VALUE;
    float minX = Integer.MAX_VALUE;
    float minY = Integer.MAX_VALUE;
    float minZ = Integer.MAX_VALUE;
    for (DungeonTunnel tunnel : getTunnels()) {
      for (Coord tunnelCoords : tunnel.getTunnel()) {
        float x = tunnelCoords.getX();
        float y = tunnelCoords.getY();
        float z = tunnelCoords.getZ();
        if (x > maxX) {
          maxX = x;
        }
        if (y > maxY) {
          maxY = y;
        }
        if (z > maxZ) {
          maxZ = z;
        }
        if (x < minX) {
          minX = x;
        }
        if (y < minY) {
          minY = y;
        }
        if (z < minZ) {
          minZ = z;
        }
      }
    }
    return Arrays.asList(minX, minY, minZ, maxX, maxY, maxZ);
  }
}
