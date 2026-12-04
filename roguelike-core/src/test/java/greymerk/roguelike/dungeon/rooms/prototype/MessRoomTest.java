package greymerk.roguelike.dungeon.rooms.prototype;

import com.google.common.collect.Lists;

import org.junit.Test;

import java.util.Set;

import greymerk.roguelike.worldgen.Direction;

import static org.assertj.core.api.Assertions.assertThat;

public class MessRoomTest {

  @Test
  public void orderCleanSidesFirst_putsNeighbouredSidesLastKeepingOrder() {
    assertThat(MessRoom.orderCleanSidesFirst(
        Lists.newArrayList(Direction.NORTH, Direction.EAST, Direction.SOUTH),
        Set.of(Direction.NORTH)))
        .containsExactly(Direction.EAST, Direction.SOUTH, Direction.NORTH);
  }

  @Test
  public void orderCleanSidesFirst_leavesOrderAloneWhenNothingIsBehindTheWalls() {
    assertThat(MessRoom.orderCleanSidesFirst(
        Lists.newArrayList(Direction.WEST, Direction.NORTH),
        Set.of()))
        .containsExactly(Direction.WEST, Direction.NORTH);
  }
}
