package greymerk.roguelike.dungeon.layout.enhanced;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

import greymerk.roguelike.dungeon.base.RoomType;
import greymerk.roguelike.dungeon.layout.DungeonNode;
import greymerk.roguelike.dungeon.layout.DungeonTunnel;
import greymerk.roguelike.dungeon.layout.LevelLayout;
import greymerk.roguelike.dungeon.rooms.DistanceBand;
import greymerk.roguelike.worldgen.Coord;
import greymerk.roguelike.worldgen.Direction;

/**
 * Places rooms first, then joins each new room to the layout with a straight or L-shaped hallway
 * chosen so that no room overlaps another and no hallway passes through a room it does not serve.
 *
 * <p>Hallways run centre to centre and are axis aligned. An L-shaped hallway is two straight legs
 * meeting at a small bend node (a CORNER room). Each node has at most one hallway per side.
 *
 * <p>Rooms are placed in this order so that later rooms can be positioned relative to earlier
 * ones: waystone, far-preferring rooms (each behind an obstacle when one is left), everything
 * else (honouring any configured distance), rooms that asked to be the farthest, and finally the
 * treasure route: obstacles, then the cult boss, then the treasure room, pushed outward from the
 * outermost room so the boss sits on the hop before the treasure and the obstacles lie on the way.
 */
public class EnhancedPlacer {

  public static final int BEND_RADIUS = 5;
  /** Blocks of clearance kept either side of a hallway centre line. */
  private static final int HALLWAY_CLEARANCE = 3;
  private static final int ATTEMPTS = 80;
  /** Valid spots compared before the best one for a distance goal is taken. */
  private static final int CANDIDATES = 8;
  /** How many of the outermost rooms an outward push may hang a new room from. */
  private static final int OUTWARD_PARENTS = 4;
  /** How many of the outermost candidate parents a single-entrance room chooses between per tier. */
  private static final int LEAF_PARENTS = 6;
  /** A hallway is five blocks wide; beside a single-entrance room it may come this close. */
  private static final int HALLWAY_HALF_WIDTH = 2;
  /** How far out from the centre of a keep-clear room (Mess Hall) other hallways must stay. */
  private static final int KEEP_CLEAR_REACH = 14;
  /** The longest extra loop hallway. */
  private static final int LOOP_MAX_LENGTH = 50;
  private static final int ROUTE_OBSTACLES = 2;
  private static final int ROUTE_ATTEMPTS = 8;

  private static final DistanceBand WAYSTONE_BAND = DistanceBand.between(0, 0.5);
  private static final DistanceBand FAR_ROOM_BAND = DistanceBand.between(0.5, 1);

  private final Random random;
  private final Coord origin;
  private final int range;
  private final int gap;
  private final int spread;
  private final double bendChance;
  private int loops;
  private Slot exitSlot;

  private final List<Slot> slots = new ArrayList<>();
  private final List<Leg> legs = new ArrayList<>();
  private final List<Proposal> committed = new ArrayList<>();

  /**
   * @param range      rooms stay within this many blocks (XZ) of {@code origin}
   * @param gap        minimum empty blocks between room footprints
   * @param spread     extra random blocks added to each hop, 0 to spread
   * @param bendChance chance a hallway is L-shaped rather than straight
   */
  public EnhancedPlacer(Random random, Coord origin, int range, int gap, int spread, double bendChance) {
    this.random = random;
    this.origin = origin.copy();
    this.range = range;
    this.gap = gap;
    this.spread = spread;
    this.bendChance = bendChance;
  }

  /** Extra hallways to add between rooms that are already connected, so the level is not a pure tree. */
  public EnhancedPlacer withLoops(int count) {
    this.loops = Math.max(0, count);
    return this;
  }

  /**
   * Places {@code start} at the origin, {@code end} adjacent to it (the exit stairs sit near the
   * entrance), then each of {@code rooms} following the order described on the class.
   */
  public PlacementResult place(Placement start, Placement end, List<Placement> rooms) {
    slots.clear();
    legs.clear();
    committed.clear();
    Slot startSlot = new Slot(origin.getX(), origin.getZ(), start, false);
    slots.add(startSlot);
    exitSlot = null;

    List<Placement> dropped = new ArrayList<>();
    placeAll(new ArrayList<>(rooms), dropped);
    exitSlot = placeExit(end);
    if (exitSlot == null) {
      throw new IllegalStateException("Could not place the exit room away from the entrance");
    }
    addLoops();
    return buildResult(dropped);
  }

  /**
   * The exit goes in last, as a dead end hung off the outermost room that can take it: the level's
   * far end. It may hang off any room but the entrance (the treasure and boss rooms included); the
   * entrance is used only when nothing else can take it.
   */
  private Slot placeExit(Placement end) {
    Slot entrance = slots.get(0);
    List<Slot> parents = new ArrayList<>(parentsAnywhere());
    parents.remove(entrance);
    parents.sort(Comparator.comparingDouble(this::fraction).reversed());
    List<Slot> outer = parents.size() > OUTWARD_PARENTS ? new ArrayList<>(parents.subList(0, OUTWARD_PARENTS)) : parents;
    Proposal proposal = best(end, outer, null, true);
    if (proposal == null) {
      proposal = best(end, parents, null, true);
    }
    if (proposal == null && entrance.canTakeAnotherHallway()) {
      proposal = best(end, List.of(entrance), null, true);
    }
    if (proposal == null) {
      return null;
    }
    commit(proposal);
    return proposal.child;
  }

  private void placeAll(List<Placement> pool, List<Placement> dropped) {
    Placement treasure = takeFirst(pool, p -> p.getType() == RoomType.REWARD);
    Placement boss = treasure == null ? null : takeFirst(pool, p -> p.getType() == RoomType.CULT_BOSS);
    List<Placement> routeObstacles = new ArrayList<>();
    if (treasure != null) {
      for (int i = 0; i < ROUTE_OBSTACLES; i++) {
        Placement obstacle = takeFirst(pool, p -> p.getType().isObstacle());
        if (obstacle != null) {
          routeObstacles.add(obstacle);
        }
      }
    }
    List<Placement> waystones = takeAll(pool, p -> p.getType() == RoomType.WAYSTONE);
    List<Placement> farRooms = takeAll(pool, p -> p.getType().prefersFarFromEntrance()
        && !p.getDistance().map(DistanceBand::isFarthest).orElse(false));
    List<Placement> farthest = takeAll(pool, p -> p.getDistance().map(DistanceBand::isFarthest).orElse(false));

    // the skeleton first: rooms that can have several hallways give later rooms something to
    // hang off; single-entrance rooms are leaves and come after
    List<Placement> hubs = takeAll(pool, p -> p.getMaxHallways() > 1 && !p.getType().isObstacle());
    // inner bands first, while the space near the centre is free; outer bands last, after the
    // plain rooms have grown the level outward enough to reach them
    hubs.sort(Comparator.comparingDouble(hub -> {
      DistanceBand band = bandOf(hub);
      if (band == null) {
        return 1.0;
      }
      return band.getMin() < 0.2 ? 0.0 : 2.0 + band.getMin();
    }));
    for (Placement hub : hubs) {
      placeOne(hub, bandOf(hub), dropped);
    }
    for (Placement waystone : waystones) {
      placeOne(waystone, bandOf(waystone), dropped);
    }
    for (Placement farRoom : farRooms) {
      DistanceBand band = bandOf(farRoom);
      Placement obstacle = takeFirst(pool, p -> p.getType().isObstacle());
      if (obstacle != null) {
        // an obstacle on the way: placed in the lower part of the room's band, the room behind it
        Slot gate = placeOne(obstacle, approachBand(band), dropped);
        if (gate != null) {
          placeBehind(farRoom, gate, band, dropped);
          continue;
        }
      }
      placeOne(farRoom, band, dropped);
    }
    for (Placement room : pool) {
      placeOne(room, bandOf(room), dropped);
    }
    for (Placement room : farthest) {
      placeOutward(room, dropped);
    }
    if (treasure != null) {
      placeTreasureRoute(routeObstacles, boss, treasure, dropped);
    }
  }


  /**
   * Adds up to {@code loops} hallways between rooms that are already connected, where two rooms
   * face each other on a straight clear line. Only rooms reachable from the entrance without
   * passing an obstacle take part, so a loop never lets a player walk around an obstacle (it may
   * end at one: a second way to reach it); the treasure and boss rooms, single-entrance rooms and
   * keep-clear rooms are left out.
   */
  private void addLoops() {
    if (loops <= 0) {
      return;
    }
    List<Slot> candidates = new ArrayList<>();
    for (Slot slot : reachableWithoutObstacles()) {
      if (loopable(slot)) {
        candidates.add(slot);
      }
    }
    List<Slot[]> pairs = new ArrayList<>();
    for (int i = 0; i < candidates.size(); i++) {
      for (int j = i + 1; j < candidates.size(); j++) {
        pairs.add(new Slot[]{candidates.get(i), candidates.get(j)});
      }
    }
    // nearest first: short hallways fit most often; the shuffle breaks ties reproducibly
    java.util.Collections.shuffle(pairs, random);
    pairs.sort(Comparator.comparingInt(pair -> Math.abs(pair[0].x - pair[1].x) + Math.abs(pair[0].z - pair[1].z)));
    int added = 0;
    for (Slot[] pair : pairs) {
      if (added >= loops) {
        break;
      }
      if (addLoop(pair[0], pair[1])) {
        added++;
      }
    }
  }

  private boolean loopable(Slot slot) {
    RoomType type = slot.placement.getType();
    return !slot.bend
        && slot != exitSlot
        && type != RoomType.REWARD
        && type != RoomType.CULT_BOSS
        && !slot.placement.isKeepClear()
        && slot.placement.getMaxHallways() > 1;
  }

  private List<Slot> reachableWithoutObstacles() {
    List<Slot> reached = new ArrayList<>();
    java.util.ArrayDeque<Slot> queue = new java.util.ArrayDeque<>();
    reached.add(slots.get(0));
    queue.add(slots.get(0));
    while (!queue.isEmpty()) {
      Slot current = queue.poll();
      for (Leg leg : legs) {
        Slot next = leg.a == current ? leg.b : leg.b == current ? leg.a : null;
        if (next != null && !reached.contains(next)) {
          reached.add(next);
          // an obstacle can be the end of a loop (a second way to it) but nothing past it counts
          if (!next.placement.getType().isObstacle()) {
            queue.add(next);
          }
        }
      }
    }
    return reached;
  }

  private boolean addLoop(Slot a, Slot b) {
    if (!a.canTakeAnotherHallway() || !b.canTakeAnotherHallway()) {
      return false;
    }
    for (Leg leg : legs) {
      if (leg.a == a && leg.b == b || leg.a == b && leg.b == a) {
        return false;
      }
    }
    if (a.x == b.x || a.z == b.z) {
      return addStraightLoop(a, b);
    }
    // not on a common line: join them through a bend, trying both corners in random order
    int[][] corners = {{b.x, a.z}, {a.x, b.z}};
    int first = random.nextInt(2);
    return addBentLoop(a, b, corners[first][0], corners[first][1])
        || addBentLoop(a, b, corners[1 - first][0], corners[1 - first][1]);
  }

  private boolean addStraightLoop(Slot a, Slot b) {
    int length = Math.abs(a.x - b.x) + Math.abs(a.z - b.z);
    Direction side = directionToward(a, b.x, b.z);
    if (length > LOOP_MAX_LENGTH || side == null
        || a.entrances.contains(side) || b.entrances.contains(side.reverse())) {
      return false;
    }
    Leg leg = new Leg(a, b);
    if (!fits(List.of(), List.of(leg))) {
      return false;
    }
    a.entrances.add(side);
    b.entrances.add(side.reverse());
    legs.add(leg);
    return true;
  }

  private boolean addBentLoop(Slot a, Slot b, int cornerX, int cornerZ) {
    int length = Math.abs(a.x - b.x) + Math.abs(a.z - b.z);
    Direction fromA = directionToward(a, cornerX, cornerZ);
    Slot bend = new Slot(cornerX, cornerZ, new Placement(RoomType.CORNER, BEND_RADIUS, 2), true);
    Direction fromB = directionToward(b, cornerX, cornerZ);
    if (length > LOOP_MAX_LENGTH + LOOP_MAX_LENGTH / 2 || fromA == null || fromB == null
        || a.entrances.contains(fromA) || b.entrances.contains(fromB)) {
      return false;
    }
    Leg first = new Leg(a, bend);
    Leg second = new Leg(bend, b);
    if (!fits(List.of(bend), List.of(first, second))) {
      return false;
    }
    bend.entrances.add(fromA.reverse());
    bend.entrances.add(fromB.reverse());
    a.entrances.add(fromA);
    b.entrances.add(fromB);
    slots.add(bend);
    legs.add(first);
    legs.add(second);
    return true;
  }

  /** The cardinal direction from {@code from} to a point on its row or column, or null. */
  private static Direction directionToward(Slot from, int x, int z) {
    for (Direction direction : Direction.CARDINAL) {
      if (dx(direction) == Integer.signum(x - from.x) && dz(direction) == Integer.signum(z - from.z)
          && (x == from.x || z == from.z) && (x != from.x || z != from.z)) {
        return direction;
      }
    }
    return null;
  }

  private void placeTreasureRoute(List<Placement> obstacles, Placement boss, Placement treasure, List<Placement> dropped) {
    List<Placement> chain = new ArrayList<>(obstacles);
    if (boss != null) {
      chain.add(boss);
    }
    Optional<DistanceBand> explicit = treasure.getDistance().filter(band -> !band.isFarthest());

    // try the route off the outermost rooms first, then off random rooms; a route that cannot be
    // completed is undone so its rooms are not left stranded
    for (int attempt = 0; attempt < ROUTE_ATTEMPTS; attempt++) {
      boolean lastAttempt = attempt == ROUTE_ATTEMPTS - 1;
      int checkpoint = committed.size();
      List<Placement> failed = new ArrayList<>();
      Slot previous = null;
      boolean complete = true;
      for (Placement step : chain) {
        Slot placed;
        if (previous != null) {
          placed = placeBehind(step, previous, null, failed);
        } else if (attempt == 0) {
          placed = placeOutward(step, failed);
        } else {
          placed = commitOrDrop(step, best(step, parentsAnywhere(), null, true), failed);
        }
        if (placed == null) {
          complete = false;
          break;
        }
        previous = placed;
      }
      Slot treasureSlot = null;
      if (complete) {
        if (previous != null) {
          treasureSlot = placeBehind(treasure, previous, explicit.orElse(null), failed);
        } else {
          treasureSlot = explicit.isPresent()
              ? placeOne(treasure, explicit.get(), failed)
              : placeOutward(treasure, failed);
        }
        complete = treasureSlot != null;
      }
      boolean outermost = complete && (explicit.isPresent() || fraction(treasureSlot) >= outermostFractionExcluding(treasureSlot) - 0.1);
      if (complete && (outermost || lastAttempt)) {
        dropped.addAll(failed);
        return;
      }
      rollback(checkpoint);
    }
    // no route could be completed: place the rooms wherever they fit rather than lose them
    for (Placement step : chain) {
      placeOne(step, bandOf(step), dropped);
    }
    placeOne(treasure, bandOf(treasure), dropped);
  }

  private double outermostFractionExcluding(Slot excluded) {
    double outermost = 0;
    for (Slot slot : slots) {
      if (slot != excluded) {
        outermost = Math.max(outermost, fraction(slot));
      }
    }
    return outermost;
  }

  private void rollback(int checkpoint) {
    while (committed.size() > checkpoint) {
      Proposal undone = committed.remove(committed.size() - 1);
      undone.parent.entrances.remove(undone.side);
      slots.removeAll(undone.newSlots);
      legs.removeAll(undone.newLegs);
    }
  }

  /** Configured distance if any, else the built-in default for the room's role, else none. */
  private static DistanceBand bandOf(Placement room) {
    if (room.getDistance().isPresent()) {
      DistanceBand band = room.getDistance().get();
      return band.isFarthest() ? null : band;
    }
    if (room.getType() == RoomType.WAYSTONE) {
      return WAYSTONE_BAND;
    }
    if (room.getType().prefersFarFromEntrance()) {
      return FAR_ROOM_BAND;
    }
    return null;
  }

  /** A band just short of {@code band}, where an obstacle guarding a room in it can sit. */
  private static DistanceBand approachBand(DistanceBand band) {
    if (band == null) {
      return DistanceBand.between(0, 1);
    }
    return DistanceBand.between(Math.max(0, band.getMin() - 0.2), Math.max(0, band.getMin()));
  }

  private Slot placeOne(Placement room, DistanceBand band, List<Placement> dropped) {
    if (isLeaf(room)) {
      return commitOrDrop(room, bestLeafSpot(room, band), dropped);
    }
    Proposal best = best(room, parentsAnywhere(), band, false);
    return commitOrDrop(room, best, dropped);
  }

  /** A room with a single hallway: it can only ever end a branch. */
  private static boolean isLeaf(Placement room) {
    return room.getMaxHallways() == 1;
  }

  /**
   * The best spot for a single-entrance room. Parents are tried in tiers: outer junctions (rooms
   * already forking), outer dead ends (rooms with one hallway so far), outer rooms with a free
   * side, then any room with a free side. The first tier with a spot in the room's band (or any
   * spot, when it has no band) wins; otherwise the spot nearest the band.
   */
  private Proposal bestLeafSpot(Placement room, DistanceBand band) {
    Slot entrance = slots.get(0);
    List<Slot> junctions = new ArrayList<>();
    List<Slot> deadEnds = new ArrayList<>();
    List<Slot> open = parentsAnywhere();
    for (Slot slot : open) {
      if (slot == entrance) {
        continue;
      }
      if (slot.entrances.size() >= 2) {
        junctions.add(slot);
      } else {
        deadEnds.add(slot);
      }
    }
    boolean outer = band == null || band.getMin() >= 0.5;
    List<List<Slot>> tiers = List.of(
        outer ? outermost(junctions) : junctions,
        outer ? outermost(deadEnds) : deadEnds,
        outer ? outermost(open) : open,
        open);

    Proposal fallback = null;
    double fallbackGap = Double.MAX_VALUE;
    for (List<Slot> tier : tiers) {
      Proposal proposal = best(room, tier, band, true);
      if (proposal == null) {
        continue;
      }
      double gap = band == null ? 0 : band.gapTo(fraction(proposal.child));
      if (gap == 0) {
        return proposal;
      }
      if (gap < fallbackGap) {
        fallback = proposal;
        fallbackGap = gap;
      }
    }
    return fallback;
  }

  private List<Slot> outermost(List<Slot> candidates) {
    List<Slot> sorted = new ArrayList<>(candidates);
    sorted.sort(Comparator.comparingDouble(this::fraction).reversed());
    return sorted.size() > LEAF_PARENTS ? new ArrayList<>(sorted.subList(0, LEAF_PARENTS)) : sorted;
  }

  private Slot placeOutward(Placement room, List<Placement> dropped) {
    Proposal proposal = best(room, outermostParents(), null, true);
    if (proposal == null) {
      // the outermost rooms are against the range limit; push out from anywhere instead
      proposal = best(room, parentsAnywhere(), null, true);
    }
    return commitOrDrop(room, proposal, dropped);
  }

  /** Hangs {@code room} directly off {@code parent}, pushing outward unless a band is given. */
  private Slot placeBehind(Placement room, Slot parent, DistanceBand band, List<Placement> dropped) {
    List<Slot> parents = parent.canTakeAnotherHallway() ? List.of(parent) : List.of();
    return commitOrDrop(room, best(room, parents, band, band == null), dropped);
  }

  private Slot commitOrDrop(Placement room, Proposal proposal, List<Placement> dropped) {
    if (proposal == null) {
      dropped.add(room);
      return null;
    }
    commit(proposal);
    return proposal.child;
  }

  private List<Slot> parentsAnywhere() {
    List<Slot> parents = new ArrayList<>();
    for (Slot slot : slots) {
      if (slot.canTakeAnotherHallway()) {
        parents.add(slot);
      }
    }
    return parents;
  }

  private List<Slot> outermostParents() {
    List<Slot> parents = parentsAnywhere();
    parents.sort(Comparator.comparingDouble(this::fraction).reversed());
    return parents.size() > OUTWARD_PARENTS ? new ArrayList<>(parents.subList(0, OUTWARD_PARENTS)) : parents;
  }

  /**
   * The best legal spot for {@code room} off one of {@code parents}: the one nearest the band, the
   * one farthest out when {@code outward}, or simply the first legal one when there is no goal.
   * A spot outside the band is still returned if none inside exists.
   */
  private Proposal best(Placement room, List<Slot> parents, DistanceBand band, boolean outward) {
    if (parents.isEmpty()) {
      return null;
    }
    boolean hasGoal = outward || band != null;
    Proposal best = null;
    double bestScore = Double.MAX_VALUE;
    int found = 0;
    for (int attempt = 0; attempt < ATTEMPTS && found < (hasGoal ? CANDIDATES : 1); attempt++) {
      Slot parent = parents.get(random.nextInt(parents.size()));
      Proposal proposal = propose(room, parent, random.nextDouble() < bendChance);
      if (proposal == null) {
        continue;
      }
      found++;
      double fraction = fraction(proposal.child);
      // inside a band, a request to push outward only breaks ties between spots equally near it
      double score = outward && band != null ? band.gapTo(fraction) - fraction * 0.01
          : outward ? -fraction : band != null ? band.gapTo(fraction) : 0;
      if (best == null || score < bestScore) {
        best = proposal;
        bestScore = score;
      }
    }
    return best;
  }

  private double fraction(Slot slot) {
    return range <= 0 ? 0 : Math.hypot(slot.x - origin.getX(), slot.z - origin.getZ()) / range;
  }

  /** One legal way to hang {@code room} off {@code parent} through a random free side, or null. */
  private Proposal propose(Placement room, Slot parent, boolean bent) {
    List<Direction> free = new ArrayList<>(Direction.CARDINAL);
    free.removeAll(parent.entrances);
    if (free.isEmpty()) {
      return null;
    }
    Direction side = free.get(random.nextInt(free.size()));

    List<Slot> newSlots = new ArrayList<>();
    List<Leg> newLegs = new ArrayList<>();

    Slot child;
    if (bent) {
      Direction turn = side.orthogonals()[random.nextInt(2)];
      int toBend = parent.radius() + BEND_RADIUS + gap + hop();
      Slot bend = new Slot(
          parent.x + dx(side) * toBend,
          parent.z + dz(side) * toBend,
          new Placement(RoomType.CORNER, BEND_RADIUS, 2),
          true);
      int toChild = BEND_RADIUS + room.getRadius() + gap + hop();
      child = new Slot(bend.x + dx(turn) * toChild, bend.z + dz(turn) * toChild, room, false);
      bend.entrances.add(side.reverse());
      bend.entrances.add(turn);
      child.entrances.add(turn.reverse());
      newSlots.add(bend);
      newSlots.add(child);
      newLegs.add(new Leg(parent, bend));
      newLegs.add(new Leg(bend, child));
    } else {
      int distance = parent.radius() + room.getRadius() + gap + hop();
      child = new Slot(parent.x + dx(side) * distance, parent.z + dz(side) * distance, room, false);
      child.entrances.add(side.reverse());
      newSlots.add(child);
      newLegs.add(new Leg(parent, child));
    }

    return fits(newSlots, newLegs) ? new Proposal(parent, side, child, newSlots, newLegs) : null;
  }

  private void commit(Proposal proposal) {
    committed.add(proposal);
    proposal.parent.entrances.add(proposal.side);
    slots.addAll(proposal.newSlots);
    legs.addAll(proposal.newLegs);
  }

  private int hop() {
    return spread > 0 ? random.nextInt(spread + 1) : 0;
  }

  private boolean fits(List<Slot> newSlots, List<Leg> newLegs) {
    List<Slot> allSlots = new ArrayList<>(slots);
    allSlots.addAll(newSlots);
    List<Leg> allLegs = new ArrayList<>(legs);
    allLegs.addAll(newLegs);

    for (Slot slot : newSlots) {
      if (Math.hypot(slot.x - origin.getX(), slot.z - origin.getZ()) > range) {
        return false;
      }
      for (Slot other : allSlots) {
        if (other != slot && footprintsTooClose(slot, other)) {
          return false;
        }
      }
      for (Leg leg : legs) {
        if (leg.crossesFootprint(slot)) {
          return false;
        }
      }
    }
    for (Leg leg : newLegs) {
      for (Slot slot : allSlots) {
        if (slot != leg.a && slot != leg.b && leg.crossesFootprint(slot)) {
          return false;
        }
      }
      for (Leg other : allLegs) {
        if (other != leg && !other.sharesSlotWith(leg) && other.tooCloseTo(leg)) {
          return false;
        }
      }
    }
    return true;
  }

  private boolean footprintsTooClose(Slot a, Slot b) {
    int reach = a.radius() + b.radius() + gap;
    return Math.abs(a.x - b.x) < reach && Math.abs(a.z - b.z) < reach;
  }

  private PlacementResult buildResult(List<Placement> dropped) {
    int y = origin.getY();
    Map<Slot, DungeonNode> nodes = new LinkedHashMap<>();
    for (Slot slot : slots) {
      nodes.put(slot, new DungeonNode(new ArrayList<>(slot.entrances), new Coord(slot.x, y, slot.z)));
    }

    LevelLayout layout = new LevelLayout();
    layout.setStart(nodes.get(slots.get(0)));
    layout.setEnd(nodes.get(exitSlot));
    for (Slot slot : slots) {
      if (slot != slots.get(0) && slot != exitSlot) {
        layout.addNode(nodes.get(slot));
      }
    }
    for (Leg leg : legs) {
      layout.addTunnel(new DungeonTunnel(
          new Coord(leg.a.x, y, leg.a.z),
          new Coord(leg.b.x, y, leg.b.z)));
    }

    Map<DungeonNode, Placement> placements = new LinkedHashMap<>();
    slots.forEach(slot -> placements.put(nodes.get(slot), slot.placement));
    return new PlacementResult(layout, placements, dropped);
  }

  private static Placement takeFirst(List<Placement> pool, java.util.function.Predicate<Placement> matches) {
    for (int i = 0; i < pool.size(); i++) {
      if (matches.test(pool.get(i))) {
        return pool.remove(i);
      }
    }
    return null;
  }

  private static List<Placement> takeAll(List<Placement> pool, java.util.function.Predicate<Placement> matches) {
    List<Placement> taken = new ArrayList<>();
    for (java.util.Iterator<Placement> it = pool.iterator(); it.hasNext(); ) {
      Placement placement = it.next();
      if (matches.test(placement)) {
        taken.add(placement);
        it.remove();
      }
    }
    return taken;
  }

  private static int dx(Direction direction) {
    return new Coord(0, 0, 0).translate(direction, 1).getX();
  }

  private static int dz(Direction direction) {
    return new Coord(0, 0, 0).translate(direction, 1).getZ();
  }

  private static final class Proposal {
    final Slot parent;
    final Direction side;
    final Slot child;
    final List<Slot> newSlots;
    final List<Leg> newLegs;

    Proposal(Slot parent, Direction side, Slot child, List<Slot> newSlots, List<Leg> newLegs) {
      this.parent = parent;
      this.side = side;
      this.child = child;
      this.newSlots = newSlots;
      this.newLegs = newLegs;
    }
  }

  private static final class Slot {
    final int x;
    final int z;
    final Placement placement;
    final boolean bend;
    final List<Direction> entrances = new ArrayList<>();

    Slot(int x, int z, Placement placement, boolean bend) {
      this.x = x;
      this.z = z;
      this.placement = placement;
      this.bend = bend;
    }

    int radius() {
      return placement.getRadius();
    }

    boolean canTakeAnotherHallway() {
      return !bend && entrances.size() < Math.min(4, placement.getMaxHallways());
    }
  }

  private static final class Leg {
    final Slot a;
    final Slot b;

    Leg(Slot a, Slot b) {
      this.a = a;
      this.b = b;
    }

    boolean sharesSlotWith(Leg other) {
      return a == other.a || a == other.b || b == other.a || b == other.b;
    }

    int minX() {
      return Math.min(a.x, b.x);
    }

    int maxX() {
      return Math.max(a.x, b.x);
    }

    int minZ() {
      return Math.min(a.z, b.z);
    }

    int maxZ() {
      return Math.max(a.z, b.z);
    }

    boolean crossesFootprint(Slot slot) {
      if (slot == a || slot == b) {
        return false;
      }
      int r = slot.placement.isKeepClear() ? Math.max(slot.radius(), KEEP_CLEAR_REACH) : slot.radius();
      // a single-entrance room has no other doors, so a hallway may run right along its walls
      int c = slot.placement.getMaxHallways() == 1 ? HALLWAY_HALF_WIDTH : HALLWAY_CLEARANCE;
      return minX() - c <= slot.x + r && maxX() + c >= slot.x - r
          && minZ() - c <= slot.z + r && maxZ() + c >= slot.z - r;
    }

    boolean tooCloseTo(Leg other) {
      int c = HALLWAY_CLEARANCE;
      return minX() - c <= other.maxX() + c && maxX() + c >= other.minX() - c
          && minZ() - c <= other.maxZ() + c && maxZ() + c >= other.minZ() - c;
    }
  }
}
