package com.github.fnar.roguelike.worldgen.generatables;

import com.github.fnar.minecraft.block.SingleBlockBrush;
import com.github.fnar.minecraft.block.normal.StairsBlock;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.Predicate;

import greymerk.roguelike.worldgen.BlockBrush;
import greymerk.roguelike.worldgen.Coord;
import greymerk.roguelike.worldgen.Direction;
import greymerk.roguelike.worldgen.WorldEditor;
import greymerk.roguelike.worldgen.shapes.RectSolid;

/**
 * A sealed 1x1 shaft from a room up to the surface. A 3x3 sleeve of wall brush replaces whatever
 * it meets (liquids, ore, leaves), the interior is cleared to air, and the centre block at the
 * surface is a cap that stays flush with the terrain.
 */
public class SkylightShaft {

  public static final int WORLD_TOP = 255;

  private final WorldEditor worldEditor;

  public SkylightShaft(WorldEditor worldEditor) {
    this.worldEditor = worldEditor;
  }

  /**
   * @param center the column to open
   * @param startY the lowest Y of the shaft, normally the room's ceiling plane
   * @param wall   brush for the sleeve and the ring around the cap
   * @param cap    brush for the centre block at the surface; it should let light through
   * @return the Y of the cap
   */
  public int generate(Coord center, int startY, BlockBrush wall, BlockBrush cap) {
    return generate(center, startY, wall, cap, null);
  }

  /**
   * As {@link #generate(Coord, int, BlockBrush, BlockBrush)}, and when {@code rim} is not null the
   * eight cells around the opening at {@code startY} become upside-down {@code rim} stairs facing
   * the centre, embedded in the ceiling plane.
   */
  public int generate(Coord center, int startY, BlockBrush wall, BlockBrush cap, StairsBlock rim) {
    int x = center.getX();
    int z = center.getZ();
    int capY = findCapY(y -> worldEditor.isTerrainBlock(new Coord(x, y, z)), startY, WORLD_TOP);

    wall.fill(worldEditor, RectSolid.newRect(
        new Coord(x - 1, startY, z - 1),
        new Coord(x + 1, capY, z + 1)
    ), true, true);

    SingleBlockBrush.AIR.fill(worldEditor, RectSolid.newRect(
        new Coord(x, startY, z),
        new Coord(x, capY - 1, z)
    ), true, true);

    cap.stroke(worldEditor, new Coord(x, capY, z), true, true);

    if (rim != null) {
      for (RimCell cell : rimCells()) {
        rim.setUpsideDown(true).setFacing(cell.facing);
        rim.stroke(worldEditor, new Coord(x + cell.dx, startY, z + cell.dz), true, true);
      }
    }
    return capY;
  }

  /** One cell of the rim ring around the opening, as an offset from the shaft centre. */
  static final class RimCell {
    final int dx;
    final int dz;
    final Direction facing;

    private RimCell(int dx, int dz, Direction facing) {
      this.dx = dx;
      this.dz = dz;
      this.facing = facing;
    }
  }

  /**
   * The eight cells around the opening. Each stair faces the centre. Edge cells face along their
   * own axis; corner cells have two inward directions and take the east/west one.
   */
  static List<RimCell> rimCells() {
    List<RimCell> cells = new ArrayList<>(8);
    for (int dx = -1; dx <= 1; dx++) {
      for (int dz = -1; dz <= 1; dz++) {
        if (dx == 0 && dz == 0) {
          continue;
        }
        Direction facing;
        if (dx != 0) {
          facing = dx > 0 ? Direction.WEST : Direction.EAST;
        } else {
          facing = dz > 0 ? Direction.NORTH : Direction.SOUTH;
        }
        cells.add(new RimCell(dx, dz, facing));
      }
    }
    return cells;
  }

  /**
   * True if no coordinate in the shaft's 3x3 footprint, from {@code fromY} to {@code toY}, is
   * occupied. Used to keep the sleeve out of structures that sit above the room.
   */
  public static boolean isColumnClear(Coord center, int fromY, int toY, Predicate<Coord> occupied) {
    for (int dx = -1; dx <= 1; dx++) {
      for (int dz = -1; dz <= 1; dz++) {
        for (int y = fromY; y <= toY; y++) {
          if (occupied.test(new Coord(center.getX() + dx, y, center.getZ() + dz))) {
            return false;
          }
        }
      }
    }
    return true;
  }

  /**
   * The cap sits on the highest terrain block at or above {@code startY}. Foliage, snow, plants
   * and liquid are not terrain, so under trees the cap is flush with the ground and under water it
   * is flush with the lake or sea bed. It is always at least one block above {@code startY} so the
   * shaft has room for an interior.
   */
  static int findCapY(IntPredicate isTerrainAtY, int startY, int maxY) {
    for (int y = maxY; y >= startY; y--) {
      if (isTerrainAtY.test(y)) {
        return Math.max(y, startY + 1);
      }
    }
    return startY + 1;
  }
}
