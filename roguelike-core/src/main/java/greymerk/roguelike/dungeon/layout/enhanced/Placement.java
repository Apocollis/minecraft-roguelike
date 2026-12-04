package greymerk.roguelike.dungeon.layout.enhanced;

import java.util.Optional;

import greymerk.roguelike.dungeon.base.RoomType;
import greymerk.roguelike.dungeon.rooms.DistanceBand;

/**
 * A room the ENHANCED layout is asked to place: its type, footprint radius (half-width in blocks,
 * including the encasing), how many hallways it may have, and optionally where in the level it
 * wants to sit (from the room definition's {@code distance}).
 */
public final class Placement {

  private final RoomType type;
  private final int radius;
  private final int maxHallways;
  private final Optional<DistanceBand> distance;
  private final boolean keepClear;

  public Placement(RoomType type, int radius, int maxHallways) {
    this(type, radius, maxHallways, Optional.empty(), false);
  }

  public Placement(RoomType type, int radius, int maxHallways, Optional<DistanceBand> distance) {
    this(type, radius, maxHallways, distance, false);
  }

  private Placement(RoomType type, int radius, int maxHallways, Optional<DistanceBand> distance, boolean keepClear) {
    this.type = type;
    this.radius = radius;
    this.maxHallways = maxHallways;
    this.distance = distance;
    this.keepClear = keepClear;
  }

  /**
   * Single-entrance room types get one hallway, everything else up to four. Room types that need
   * solid walls (the Mess Hall's fireplace and supplies) keep other hallways away from their sides.
   */
  public static Placement of(RoomType type, int radius) {
    return new Placement(type, radius, type.requiresSingleEntrance() ? 1 : 4, Optional.empty(), type.prefersCleanSides());
  }

  public Placement withDistance(DistanceBand band) {
    return new Placement(type, radius, maxHallways, Optional.of(band), keepClear);
  }

  /** True when no hallway but its own may run behind its walls. */
  public boolean isKeepClear() {
    return keepClear;
  }

  public RoomType getType() {
    return type;
  }

  public int getRadius() {
    return radius;
  }

  public int getMaxHallways() {
    return maxHallways;
  }

  public Optional<DistanceBand> getDistance() {
    return distance;
  }

  @Override
  public String toString() {
    return type + "(r" + radius + distance.map(band -> ", " + band).orElse("") + ")";
  }
}
