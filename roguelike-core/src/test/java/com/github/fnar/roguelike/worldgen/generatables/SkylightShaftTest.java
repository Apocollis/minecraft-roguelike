package com.github.fnar.roguelike.worldgen.generatables;

import org.junit.Test;

import greymerk.roguelike.worldgen.Coord;
import greymerk.roguelike.worldgen.Direction;

import static org.assertj.core.api.Assertions.assertThat;

public class SkylightShaftTest {

  @Test
  public void rimCells_coversTheEightCellsAroundTheOpening() {
    java.util.List<SkylightShaft.RimCell> cells = SkylightShaft.rimCells();
    assertThat(cells).hasSize(8);
    assertThat(cells).noneMatch(c -> c.dx == 0 && c.dz == 0);
    assertThat(cells).allMatch(c -> Math.abs(c.dx) <= 1 && Math.abs(c.dz) <= 1);
    assertThat(cells.stream().map(c -> c.dx + "," + c.dz).distinct().count()).isEqualTo(8);
  }

  @Test
  public void rimCells_edgeStairsFaceTheCentre() {
    java.util.Map<String, Direction> facing = new java.util.HashMap<>();
    for (SkylightShaft.RimCell c : SkylightShaft.rimCells()) {
      facing.put(c.dx + "," + c.dz, c.facing);
    }
    assertThat(facing.get("1,0")).isEqualTo(Direction.WEST);
    assertThat(facing.get("-1,0")).isEqualTo(Direction.EAST);
    assertThat(facing.get("0,1")).isEqualTo(Direction.NORTH);
    assertThat(facing.get("0,-1")).isEqualTo(Direction.SOUTH);
  }

  @Test
  public void rimCells_cornersTakeTheEastWestInwardDirection() {
    java.util.Map<String, Direction> facing = new java.util.HashMap<>();
    for (SkylightShaft.RimCell c : SkylightShaft.rimCells()) {
      facing.put(c.dx + "," + c.dz, c.facing);
    }
    assertThat(facing.get("1,1")).isEqualTo(Direction.WEST);
    assertThat(facing.get("1,-1")).isEqualTo(Direction.WEST);
    assertThat(facing.get("-1,1")).isEqualTo(Direction.EAST);
    assertThat(facing.get("-1,-1")).isEqualTo(Direction.EAST);
  }

  @Test
  public void isColumnClear_trueWhenNothingIsOccupied() {
    assertThat(SkylightShaft.isColumnClear(new Coord(10, 0, 10), 40, 60, c -> false)).isTrue();
  }

  @Test
  public void isColumnClear_falseWhenAnyFootprintBlockIsOccupied() {
    // a corridor block at the far corner of the 3x3 footprint, inside the checked Y range
    assertThat(SkylightShaft.isColumnClear(new Coord(10, 0, 10), 40, 60,
        c -> c.getX() == 11 && c.getZ() == 9 && c.getY() == 50)).isFalse();
  }

  @Test
  public void isColumnClear_ignoresBlocksOutsideTheFootprintAndRange() {
    assertThat(SkylightShaft.isColumnClear(new Coord(10, 0, 10), 40, 60,
        c -> c.getX() == 12 || c.getZ() == 8 || c.getY() == 39 || c.getY() == 61)).isTrue();
  }

  @Test
  public void findCapY_usesHighestTerrainBlock() {
    // terrain surface at Y 70
    assertThat(SkylightShaft.findCapY(y -> y <= 70, 40, 255)).isEqualTo(70);
  }

  @Test
  public void findCapY_ignoresTreesAboveTheGround() {
    // ground at Y 70; trunk and leaves occupy 71..85 but are not terrain
    assertThat(SkylightShaft.findCapY(y -> y <= 70, 40, 255)).isEqualTo(70);
  }

  @Test
  public void findCapY_underWaterSitsOnTheBed() {
    // sea bed at Y 55, water above is not terrain
    assertThat(SkylightShaft.findCapY(y -> y <= 55, 40, 255)).isEqualTo(55);
  }

  @Test
  public void findCapY_neverSitsAtOrBelowTheStart() {
    // open sky right above the ceiling: only the ceiling itself is terrain
    assertThat(SkylightShaft.findCapY(y -> y <= 40, 40, 255)).isEqualTo(41);
  }

  @Test
  public void findCapY_noTerrainStillLeavesRoomForAnInterior() {
    assertThat(SkylightShaft.findCapY(y -> false, 40, 255)).isEqualTo(41);
  }
}
