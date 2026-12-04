package greymerk.roguelike.dungeon.rooms;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import lombok.EqualsAndHashCode;

/**
 * Where a room wants to sit in an ENHANCED level, as a fraction of the level's range measured from
 * the entrance room: 0 is the entrance, 1 is the edge of the level. {@code farthest} is a goal
 * rather than a band: the room should be the outermost node of the level.
 */
@EqualsAndHashCode
public final class DistanceBand {

  private static final double THIRD = 1.0 / 3.0;
  private static final double NUMBER_TOLERANCE = 0.1;

  public static final DistanceBand NEAR = new DistanceBand(0, THIRD, false);
  public static final DistanceBand MIDDLE = new DistanceBand(THIRD, 2 * THIRD, false);
  public static final DistanceBand FAR = new DistanceBand(2 * THIRD, 1, false);
  public static final DistanceBand FARTHEST = new DistanceBand(1, 1, true);

  private final double min;
  private final double max;
  private final boolean farthest;

  private DistanceBand(double min, double max, boolean farthest) {
    this.min = min;
    this.max = max;
    this.farthest = farthest;
  }

  public static DistanceBand between(double min, double max) {
    if (min < 0 || max > 1 || min > max) {
      throw new IllegalArgumentException(
          "distance band must satisfy 0 <= min <= max <= 1, but was min=" + min + " max=" + max);
    }
    return new DistanceBand(min, max, false);
  }

  /** A number v means "around v of the range": v plus or minus 0.1, kept within 0 to 1. */
  public static DistanceBand around(double fraction) {
    if (fraction < 0 || fraction > 1) {
      throw new IllegalArgumentException("distance must be between 0 and 1, but was " + fraction);
    }
    return new DistanceBand(
        Math.max(0, fraction - NUMBER_TOLERANCE),
        Math.min(1, fraction + NUMBER_TOLERANCE),
        false);
  }

  public static DistanceBand named(String name) {
    switch (name.toLowerCase()) {
      case "near":
        return NEAR;
      case "middle":
        return MIDDLE;
      case "far":
        return FAR;
      case "farthest":
        return FARTHEST;
      default:
        throw new IllegalArgumentException(
            "unknown distance '" + name + "'; use near, middle, far, farthest, a number from 0 to 1, or {min, max}");
    }
  }

  /** Accepts a name, a number from 0 to 1, or an object with {@code min} and {@code max}. */
  public static DistanceBand parse(JsonElement json) {
    if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isString()) {
      return named(json.getAsString());
    }
    if (json.isJsonPrimitive() && json.getAsJsonPrimitive().isNumber()) {
      return around(json.getAsDouble());
    }
    if (json.isJsonObject()) {
      JsonObject object = json.getAsJsonObject();
      if (!object.has("min") || !object.has("max")) {
        throw new IllegalArgumentException("distance object needs both 'min' and 'max'");
      }
      return between(object.get("min").getAsDouble(), object.get("max").getAsDouble());
    }
    throw new IllegalArgumentException("distance must be a name, a number from 0 to 1, or {min, max}");
  }

  public double getMin() {
    return min;
  }

  public double getMax() {
    return max;
  }

  public boolean isFarthest() {
    return farthest;
  }

  public boolean contains(double fraction) {
    return fraction >= min && fraction <= max;
  }

  /** 0 inside the band, otherwise how far outside it the fraction is. */
  public double gapTo(double fraction) {
    if (fraction < min) {
      return min - fraction;
    }
    if (fraction > max) {
      return fraction - max;
    }
    return 0;
  }

  @Override
  public String toString() {
    return farthest ? "farthest" : "[" + min + ", " + max + "]";
  }
}
