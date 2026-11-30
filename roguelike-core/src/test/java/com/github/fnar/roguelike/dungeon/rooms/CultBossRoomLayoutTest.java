package com.github.fnar.roguelike.dungeon.rooms;

import org.junit.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

public class CultBossRoomLayoutTest {

  @Test
  public void layoutHasTheExpectedBlocksPerRole() {
    Map<String, Long> counts = CultBossRoom.layout().stream()
        .collect(Collectors.groupingBy(b -> b.role, Collectors.counting()));
    assertThat(counts).containsEntry("PILLAR", 156L)
        .containsEntry("WALL", 205L)
        .containsEntry("STAIR", 64L)
        .containsEntry("FLOOR_SLAB", 56L)
        .containsEntry("LIGHT", 12L)
        .containsEntry("BLOCK", 1L);
  }

  @Test
  public void everyBlockIsInsideTheFifteenByFifteenShell() {
    assertThat(CultBossRoom.layout()).allMatch(b ->
        Math.abs(b.dx) <= 7 && Math.abs(b.dz) <= 7 && b.dy >= 0 && b.dy <= 8);
  }

  @Test
  public void goldBlockIsAtTheCentreAtFloorLevel() {
    List<CultBossRoom.LayoutBlock> specials = CultBossRoom.layout().stream()
        .filter(b -> b.role.equals("BLOCK")).collect(Collectors.toList());
    assertThat(specials).hasSize(1);
    CultBossRoom.LayoutBlock gold = specials.get(0);
    assertThat(gold.name).isEqualTo("chisel:blockgold");
    assertThat(gold.dx).isZero();
    assertThat(gold.dy).isZero();
    assertThat(gold.dz).isZero();
  }

  @Test
  public void stairsHaveAHorizontalFacing() {
    assertThat(CultBossRoom.layout().stream().filter(b -> b.role.equals("STAIR")))
        .allMatch(b -> List.of("NORTH", "SOUTH", "EAST", "WEST").contains(b.facing));
  }

  @Test
  public void floorSlabsAreOnTheFloorRow() {
    assertThat(CultBossRoom.layout().stream().filter(b -> b.role.equals("FLOOR_SLAB")))
        .allMatch(b -> b.dy == 0);
  }

  @Test
  public void cornerSpawnersAreDiagonallyFiveAwayAtTheCentreSpawnersElevation() {
    List<String> offsets = CultBossRoom.cornerSpawnerOffsets().stream()
        .map(o -> o[0] + "," + o[1] + "," + o[2]).collect(Collectors.toList());
    assertThat(offsets).containsExactlyInAnyOrder("5,1,5", "5,1,-5", "-5,1,5", "-5,1,-5");
  }

  @Test
  public void cornerSpawnerCellsAreAirAboveALedge() {
    // each corner cell must not collide with any layout block, and a ledge block sits below it
    for (int[] o : CultBossRoom.cornerSpawnerOffsets()) {
      assertThat(CultBossRoom.layout()).noneMatch(b -> b.dx == o[0] && b.dy == o[1] && b.dz == o[2]);
      assertThat(CultBossRoom.layout()).anyMatch(b -> b.dx == o[0] && b.dy == o[1] - 1 && b.dz == o[2]);
    }
  }

  @Test
  public void eightBannersHangOnTheWallEitherSideOfEachEntrance() {
    List<int[]> offsets = CultBossRoom.bannerOffsets();
    assertThat(offsets.stream().map(o -> o[0] + "," + o[2]).distinct().count()).isEqualTo(8);
    for (int[] o : offsets) {
      // two cells beside the gap centre, one in from the wall
      assertThat(Math.max(Math.abs(o[0]), Math.abs(o[2]))).isEqualTo(6);
      assertThat(Math.min(Math.abs(o[0]), Math.abs(o[2]))).isEqualTo(2);
    }
  }

  @Test
  public void bannerCellsAreFreeAndBackedByTheWall() {
    for (int[] o : CultBossRoom.bannerOffsets()) {
      assertThat(CultBossRoom.layout()).noneMatch(b -> b.dx == o[0] && b.dy == o[1] && b.dz == o[2]);
      int backX = Integer.signum(o[0]) * (Math.abs(o[0]) == 6 ? 7 : Math.abs(o[0]));
      int backZ = Integer.signum(o[2]) * (Math.abs(o[2]) == 6 ? 7 : Math.abs(o[2]));
      assertThat(CultBossRoom.layout()).anyMatch(b -> b.dx == backX && b.dy == o[1] && b.dz == backZ);
    }
  }
}
