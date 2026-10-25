package greymerk.roguelike.worldgen;

import com.google.common.collect.Lists;
import com.google.common.collect.Sets;

import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;


public enum Direction {

  NORTH(0, 0, -1),
  EAST(1, 0, 0),
  SOUTH(0, 0, 1),
  WEST(-1, 0, 0),
  UP(0, 1, 0),
  DOWN(0, -1, 0),
  ;

  private final int xDelta;
  private final int yDelta;
  private final int zDelta;

  Direction(int xDelta, int yDelta, int zDelta) {
    this.xDelta = xDelta;
    this.yDelta = yDelta;
    this.zDelta = zDelta;
  }

  public static Direction randomCardinal(Random random) {
    return CARDINAL.get(random.nextInt(CARDINAL.size()));
  }

  public static final List<Direction> CARDINAL = List.of(NORTH, EAST, SOUTH, WEST);

  public static Set<Direction> cardinals() {
    return Sets.newHashSet(CARDINAL);
  }

  public Coord translate(Coord coord) {
    return coord.translate(this.xDelta, this.yDelta, this.zDelta);
  }

  public Coord translate(Coord coord, int magnitude) {
    return coord.translate(
        this.xDelta * magnitude,
        this.yDelta * magnitude,
        this.zDelta * magnitude
    );
  }

  public Direction reverse() {
    return switch (this) {
      case NORTH -> SOUTH;
      case EAST -> WEST;
      case WEST -> EAST;
      case SOUTH -> NORTH;
      case UP -> DOWN;
      case DOWN -> UP;
    };
  }

  public Direction antiClockwise() {
    return switch (this) {
      case NORTH -> WEST;
      case EAST -> NORTH;
      case SOUTH -> EAST;
      case WEST -> SOUTH;
      default -> this;
    };
  }

  public Direction clockwise() {
    return switch (this) {
      case NORTH -> EAST;
      case EAST -> SOUTH;
      case SOUTH -> WEST;
      case WEST -> NORTH;
      default -> this;
    };
  }

  public Direction back() {
    return reverse();
  }

  public Direction left() {
    return antiClockwise();
  }

  public Direction right() {
    return clockwise();
  }

  public Direction[] orthogonals() {
    return new Direction[]{antiClockwise(), clockwise()};
  }

  public boolean isCardinal() {
    return CARDINAL.contains(this);
  }

}
