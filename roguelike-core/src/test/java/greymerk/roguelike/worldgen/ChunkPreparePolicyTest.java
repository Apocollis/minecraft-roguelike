package greymerk.roguelike.worldgen;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import greymerk.roguelike.dungeon.TickBudget;

import static org.assertj.core.api.Assertions.assertThat;

public class ChunkPreparePolicyTest {

  /** A world: chunks are ungenerated until loaded; loads populate nothing; populate needs +X/+Z/+XZ loaded. */
  private static final class FakeReservation implements ChunkReservation {
    final Map<Long, ChunkLoadState> states = new HashMap<>();
    final Set<Long> held = new HashSet<>();
    final List<String> calls = new ArrayList<>();
    final List<Long> suppressedOnNextLoad = new ArrayList<>();
    final Set<Long> refusePopulate = new HashSet<>();
    private final List<Long> suppressed = new ArrayList<>();

    @Override
    public void loadAndHold(int chunkX, int chunkZ) {
      loadSuppressed(chunkX, chunkZ);
    }

    @Override
    public void release() {
      held.clear();
    }

    @Override
    public ChunkLoadState stateOf(int chunkX, int chunkZ) {
      return states.getOrDefault(ChunkArea.pack(chunkX, chunkZ), ChunkLoadState.UNGENERATED);
    }

    @Override
    public void hold(int chunkX, int chunkZ) {
      held.add(ChunkArea.pack(chunkX, chunkZ));
    }

    @Override
    public void loadSuppressed(int chunkX, int chunkZ) {
      long chunk = ChunkArea.pack(chunkX, chunkZ);
      calls.add("load " + chunkX + "," + chunkZ);
      hold(chunkX, chunkZ);
      states.put(chunk, ChunkLoadState.LOADED_UNPOPULATED);
      suppressed.addAll(suppressedOnNextLoad);
      suppressedOnNextLoad.clear();
    }

    @Override
    public void populateAndHold(int chunkX, int chunkZ) {
      hold(chunkX, chunkZ);
      populateOne(chunkX, chunkZ);
    }

    @Override
    public void populateOne(int chunkX, int chunkZ) {
      long chunk = ChunkArea.pack(chunkX, chunkZ);
      calls.add("populate " + chunkX + "," + chunkZ);
      assertThat(isLoaded(chunkX + 1, chunkZ) && isLoaded(chunkX, chunkZ + 1) && isLoaded(chunkX + 1, chunkZ + 1))
          .as("populate neighbours of %d,%d loaded", chunkX, chunkZ).isTrue();
      if (!refusePopulate.contains(chunk)) {
        states.put(chunk, ChunkLoadState.LOADED_POPULATED);
      }
    }

    @Override
    public List<Long> drainSuppressed() {
      List<Long> out = new ArrayList<>(suppressed);
      suppressed.clear();
      return out;
    }

    long heavyCalls() {
      return calls.size();
    }
  }

  private static ChunkFootprint footprint() {
    Set<Long> inner = new LinkedHashSet<>();
    Set<Long> all = new LinkedHashSet<>();
    ChunkArea.addBox(inner, 0, 0, 15, 15, 0);
    ChunkArea.addBox(all, 0, 0, 15, 15, 1);
    return new ChunkFootprint(all, inner);
  }

  private static TickBudget allowingTick() {
    return greymerk.roguelike.dungeon.TickBudgetsForTest.allowing();
  }

  private static int runUntilDone(ChunkPreparePolicy policy, int maxTicks) {
    for (int tick = 1; tick <= maxTicks; tick++) {
      if (policy.tick(allowingTick())) {
        return tick;
      }
    }
    return -1;
  }

  @Test
  public void populatesEveryFootprintChunkIncludingTheRim() {
    FakeReservation world = new FakeReservation();
    ChunkFootprint footprint = footprint();
    ChunkPreparePolicy policy = new ChunkPreparePolicy(world, footprint, 600);

    int ticks = runUntilDone(policy, 100);

    assertThat(ticks).isPositive();
    assertThat(world.held).containsAll(footprint.getAll());
    for (long chunk : footprint.getAll()) {
      assertThat(world.stateOf(ChunkArea.chunkX(chunk), ChunkArea.chunkZ(chunk))).isEqualTo(ChunkLoadState.LOADED_POPULATED);
    }
    // The +X/+Z rim is also populated, and its +X/+Z/+XZ precondition neighbours were loaded and held.
    assertThat(world.stateOf(1, 0)).isEqualTo(ChunkLoadState.LOADED_POPULATED);
    assertThat(world.stateOf(0, 1)).isEqualTo(ChunkLoadState.LOADED_POPULATED);
    assertThat(world.stateOf(1, 1)).isEqualTo(ChunkLoadState.LOADED_POPULATED);
    assertThat(world.isLoaded(2, 0)).isTrue();
    assertThat(world.isLoaded(0, 2)).isTrue();
    assertThat(world.isLoaded(2, 2)).isTrue();
  }

  @Test
  public void loadOrderListsEveryChunkTheLoadPassWillTouchNearestFirst() {
    ChunkFootprint footprint = footprint();
    ChunkPreparePolicy policy = new ChunkPreparePolicy(new FakeReservation(), footprint, 600);

    List<Long> order = policy.loadOrder();

    assertThat(order).doesNotHaveDuplicates().containsAll(footprint.getAll());
    // the +X, +Z and +XZ neighbours of the populate set, one past the footprint edge
    int maxX = footprint.getAll().stream().mapToInt(ChunkArea::chunkX).max().getAsInt();
    assertThat(order).contains(ChunkArea.pack(maxX + 1, 0));
    double previous = -1;
    for (long chunk : order) {
      double distance = Math.hypot(ChunkArea.chunkCenter(ChunkArea.chunkX(chunk)), ChunkArea.chunkCenter(ChunkArea.chunkZ(chunk)));
      assertThat(distance).isGreaterThanOrEqualTo(previous);
      previous = distance;
    }
  }

  @Test
  public void loadOrderIsCappedAtTheTerrainRequestLimit() {
    Set<Long> inner = new LinkedHashSet<>();
    Set<Long> all = new LinkedHashSet<>();
    ChunkArea.addBox(inner, 0, 0, 600, 600, 0);
    ChunkArea.addBox(all, 0, 0, 600, 600, 1);
    ChunkPreparePolicy policy = new ChunkPreparePolicy(new FakeReservation(), new ChunkFootprint(all, inner), 600);

    assertThat(policy.loadOrder()).hasSize(ChunkPreparePolicy.MAX_TERRAIN_REQUEST);
  }

  @Test
  public void atMostOneHeavyStepPerTick() {
    FakeReservation world = new FakeReservation();
    ChunkPreparePolicy policy = new ChunkPreparePolicy(world, footprint(), 600);

    for (int tick = 1; tick <= 30 && !policy.tick(allowingTick()); tick++) {
      assertThat(world.heavyCalls()).isLessThanOrEqualTo(tick);
    }
  }

  @Test
  public void populatesAChunkOnceItsNeighboursAreLoaded() {
    FakeReservation world = new FakeReservation();
    ChunkFootprint footprint = footprint();
    ChunkPreparePolicy policy = new ChunkPreparePolicy(world, footprint, 600);

    runUntilDone(policy, 100);

    int lastLoad = -1;
    int firstPopulate = Integer.MAX_VALUE;
    for (int i = 0; i < world.calls.size(); i++) {
      String call = world.calls.get(i);
      if (call.startsWith("load")) {
        lastLoad = i;
      } else {
        firstPopulate = Math.min(firstPopulate, i);
        int comma = call.indexOf(',');
        int x = Integer.parseInt(call.substring("populate ".length(), comma));
        int z = Integer.parseInt(call.substring(comma + 1));
        assertLoadedBefore(world.calls, x + 1, z, i);
        assertLoadedBefore(world.calls, x, z + 1, i);
        assertLoadedBefore(world.calls, x + 1, z + 1, i);
      }
    }
    assertThat(firstPopulate).isLessThan(lastLoad);
    assertThat(world.calls).contains("populate 1,0", "populate 0,1", "populate 1,1", "populate 1,-1", "populate -1,1");
  }

  @Test
  public void overspendBehindRunsSeveralHeavyStepsUntilTheSliceIsSpent() {
    FakeReservation world = new FakeReservation();
    ChunkPreparePolicy policy = new ChunkPreparePolicy(world, footprint(), 600);

    TickBudget wide = greymerk.roguelike.dungeon.TickBudgetsForTest.overspendBehind(42_000_000L, 200_000_000L);
    assertThat(policy.tick(wide)).isTrue();
    assertThat(world.heavyCalls()).isGreaterThan(1);

    FakeReservation stepped = new FakeReservation();
    ChunkPreparePolicy oneByOne = new ChunkPreparePolicy(stepped, footprint(), 600);
    assertThat(oneByOne.tick(greymerk.roguelike.dungeon.TickBudgetsForTest.overspendBehind(1L, 200_000_000L))).isFalse();
    assertThat(stepped.heavyCalls()).isEqualTo(1);
  }

  @Test
  public void catchUpWithoutOverspendDoesNoHeavyWorkUnlessForced() {
    FakeReservation refused = new FakeReservation();
    ChunkPreparePolicy waiting = new ChunkPreparePolicy(refused, footprint(), 600);
    assertThat(waiting.tick(greymerk.roguelike.dungeon.TickBudgetsForTest.behind())).isFalse();
    assertThat(refused.heavyCalls()).isZero();

    FakeReservation forcedWorld = new FakeReservation();
    ChunkPreparePolicy forced = new ChunkPreparePolicy(forcedWorld, footprint(), 600);
    assertThat(forced.tick(greymerk.roguelike.dungeon.TickBudgetsForTest.behindForced())).isFalse();
    assertThat(forcedWorld.heavyCalls()).isEqualTo(1);
    assertThat(forced.tick(greymerk.roguelike.dungeon.TickBudgetsForTest.behindForced())).isFalse();
    assertThat(forcedWorld.heavyCalls()).isEqualTo(2);
  }

  @Test
  public void fullTpsSliceRunsSeveralHeavyStepsUntilItIsSpent() {
    FakeReservation world = new FakeReservation();
    ChunkPreparePolicy policy = new ChunkPreparePolicy(world, footprint(), 600);

    TickBudget wide = greymerk.roguelike.dungeon.TickBudgetsForTest.fullTpsSlice(40_000_000L);
    assertThat(policy.tick(wide)).isTrue();
    assertThat(world.heavyCalls()).isGreaterThan(1);
    assertThat(world.stateOf(1, 0)).isEqualTo(ChunkLoadState.LOADED_POPULATED);

    FakeReservation stepped = new FakeReservation();
    ChunkPreparePolicy oneByOne = new ChunkPreparePolicy(stepped, footprint(), 600);
    assertThat(oneByOne.tick(greymerk.roguelike.dungeon.TickBudgetsForTest.fullTpsSlice(1L))).isFalse();
    assertThat(stepped.heavyCalls()).isEqualTo(1);
    assertThat(oneByOne.tick(greymerk.roguelike.dungeon.TickBudgetsForTest.fullTpsSlice(1L))).isFalse();
    assertThat(stepped.heavyCalls()).isEqualTo(2);
  }

  private static void assertLoadedBefore(List<String> calls, int x, int z, int populateIndex) {
    int loadedAt = calls.indexOf("load " + x + "," + z);
    assertThat(loadedAt).isNotNegative();
    assertThat(loadedAt).isLessThan(populateIndex);
  }

  @Test
  public void alreadyLoadedChunksAreHeldWithoutAHeavyStep() {
    FakeReservation world = new FakeReservation();
    ChunkFootprint footprint = footprint();
    for (int x = -1; x <= 2; x++) {
      for (int z = -1; z <= 2; z++) {
        world.states.put(ChunkArea.pack(x, z), ChunkLoadState.LOADED_POPULATED);
      }
    }
    ChunkPreparePolicy policy = new ChunkPreparePolicy(world, footprint, 600);

    assertThat(policy.tick(greymerk.roguelike.dungeon.TickBudgetsForTest.refusingHeavy())).isTrue();
    assertThat(world.calls).isEmpty();
    assertThat(world.held).containsAll(footprint.getAll());
  }

  @Test
  public void noHeavyStepWhileTheGateRefuses() {
    FakeReservation world = new FakeReservation();
    ChunkPreparePolicy policy = new ChunkPreparePolicy(world, footprint(), 600);

    for (int i = 0; i < 10; i++) {
      assertThat(policy.tick(greymerk.roguelike.dungeon.TickBudgetsForTest.refusingHeavy())).isFalse();
    }
    assertThat(world.calls).isEmpty();
  }

  @Test
  public void populatePassGivesUpAfterTheWait() {
    FakeReservation world = new FakeReservation();
    ChunkFootprint footprint = footprint();
    long stuck = ChunkArea.pack(0, 0);
    world.refusePopulate.add(stuck);
    ChunkPreparePolicy policy = new ChunkPreparePolicy(world, footprint, 20);

    int ticks = runUntilDone(policy, 200);

    assertThat(ticks).isPositive();
    assertThat(policy.getUnpopulatedAtTimeout()).containsExactly(stuck);
  }

  @Test
  public void deferredPopulateIsAttemptedAtMostOncePerTickAndDoesNotSpinOnOverspendSlice() {
    FakeReservation world = new FakeReservation();
    ChunkFootprint footprint = footprint();
    long deferred = ChunkArea.pack(0, 0);
    world.refusePopulate.add(deferred);
    ChunkPreparePolicy policy = new ChunkPreparePolicy(world, footprint, 600);

    // First 42 ms overspend tick: loads everything, attempts deferred chunk (0,0) once, still populates other ready chunks, then returns false.
    TickBudget overspend1 = greymerk.roguelike.dungeon.TickBudgetsForTest.overspendBehind(42_000_000L, 200_000_000L);
    assertThat(policy.tick(overspend1)).isFalse();
    long attemptsTick1 = world.calls.stream().filter("populate 0,0"::equals).count();
    assertThat(attemptsTick1).isEqualTo(1L);
    // Next ready chunks in that same tick still ran and became populated.
    assertThat(world.stateOf(1, 0)).isEqualTo(ChunkLoadState.LOADED_POPULATED);
    assertThat(world.stateOf(-1, -1)).isEqualTo(ChunkLoadState.LOADED_POPULATED);
    assertThat(world.stateOf(0, 0)).isEqualTo(ChunkLoadState.LOADED_UNPOPULATED);

    // Second 42 ms overspend tick while still deferred: attempts (0,0) once more and returns false without spinning.
    TickBudget overspend2 = greymerk.roguelike.dungeon.TickBudgetsForTest.overspendBehind(42_000_000L, 200_000_000L);
    assertThat(policy.tick(overspend2)).isFalse();
    long attemptsTick2 = world.calls.stream().filter("populate 0,0"::equals).count();
    assertThat(attemptsTick2).isEqualTo(2L);

    // Once unblocked, the next tick finishes it cleanly.
    world.refusePopulate.remove(deferred);
    TickBudget overspend3 = greymerk.roguelike.dungeon.TickBudgetsForTest.overspendBehind(42_000_000L, 200_000_000L);
    assertThat(policy.tick(overspend3)).isTrue();
    assertThat(world.stateOf(0, 0)).isEqualTo(ChunkLoadState.LOADED_POPULATED);
  }

  @Test
  public void waitsForAlreadyLoadedUnpopulatedNeighborOutsideFootprint() {
    FakeReservation world = new FakeReservation();
    ChunkFootprint footprint = footprint();
    // Neighbor (-2, 0) is just outside the (-1..1, -1..1) footprint and is already LOADED_UNPOPULATED (e.g. IdlePreload).
    long neighbor = ChunkArea.pack(-2, 0);
    world.states.put(neighbor, ChunkLoadState.LOADED_UNPOPULATED);
    world.refusePopulate.add(neighbor);

    ChunkPreparePolicy policy = new ChunkPreparePolicy(world, footprint, 600);

    // Run a wide overspend slice: all footprint chunks finish, but tick stays false because (-2, 0) is still LOADED_UNPOPULATED.
    TickBudget wide = greymerk.roguelike.dungeon.TickBudgetsForTest.overspendBehind(42_000_000L, 200_000_000L);
    assertThat(policy.tick(wide)).isFalse();
    assertThat(world.held).contains(neighbor);
    for (long chunk : footprint.getAll()) {
      assertThat(world.stateOf(ChunkArea.chunkX(chunk), ChunkArea.chunkZ(chunk))).isEqualTo(ChunkLoadState.LOADED_POPULATED);
    }
    assertThat(world.stateOf(-2, 0)).isEqualTo(ChunkLoadState.LOADED_UNPOPULATED);

    // Allow (-2, 0) to populate: the next tick completes prepare.
    world.refusePopulate.remove(neighbor);
    assertThat(policy.tick(allowingTick())).isTrue();
    assertThat(world.stateOf(-2, 0)).isEqualTo(ChunkLoadState.LOADED_POPULATED);
  }

  @Test
  public void suppressedChunksOutsideThePopulateSetGetOnePopulate() {
    FakeReservation world = new FakeReservation();
    ChunkFootprint footprint = footprint();
    // An outside chunk at -3,-3 (beyond the 1-chunk neighbor ring) whose populate a footprint load cancelled; its neighbours are loaded.
    long outside = ChunkArea.pack(-3, -3);
    world.states.put(outside, ChunkLoadState.LOADED_UNPOPULATED);
    world.states.put(ChunkArea.pack(-2, -3), ChunkLoadState.LOADED_POPULATED);
    world.states.put(ChunkArea.pack(-3, -2), ChunkLoadState.LOADED_POPULATED);
    world.states.put(ChunkArea.pack(-2, -2), ChunkLoadState.LOADED_POPULATED);
    world.suppressedOnNextLoad.add(outside);
    ChunkPreparePolicy policy = new ChunkPreparePolicy(world, footprint, 600);

    runUntilDone(policy, 100);

    assertThat(world.calls).contains("populate -3,-3");
    assertThat(world.calls.get(world.calls.size() - 1)).isEqualTo("populate -3,-3");
  }

  @Test
  public void alreadyLoadedUnpopulatedChunksDoNotTriggerConcurrentModification() {
    FakeReservation world = new FakeReservation();
    ChunkFootprint footprint = footprint();
    for (long chunk : footprint.getAll()) {
      world.states.put(chunk, ChunkLoadState.LOADED_UNPOPULATED);
    }
    ChunkPreparePolicy policy = new ChunkPreparePolicy(world, footprint, 600);

    int ticks = runUntilDone(policy, 100);
    assertThat(ticks).isPositive();
    assertThat(world.held).containsAll(footprint.getAll());
  }
}
