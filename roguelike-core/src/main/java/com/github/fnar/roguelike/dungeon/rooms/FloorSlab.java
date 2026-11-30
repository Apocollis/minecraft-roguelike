package com.github.fnar.roguelike.dungeon.rooms;

import com.github.fnar.minecraft.block.BlockType;
import com.github.fnar.minecraft.block.SingleBlockBrush;
import com.github.fnar.minecraft.block.normal.SlabBlock;

import greymerk.roguelike.worldgen.BlockBrush;

/** A bottom slab that matches a theme's floor block, for floor detailing. */
public final class FloorSlab {

  private FloorSlab() {
  }

  /** The slab block type for a floor block type; stone slab when there is no obvious match. */
  public static BlockType slabTypeFor(BlockType floor) {
    if (floor == null) {
      return BlockType.STONE_SLAB;
    }
    switch (floor) {
      case OAK_PLANK:
        return BlockType.OAK_SLAB;
      case SPRUCE_PLANK:
        return BlockType.SPRUCE_SLAB;
      case BIRCH_PLANK:
        return BlockType.BIRCH_SLAB;
      case JUNGLE_PLANK:
        return BlockType.JUNGLE_SLAB;
      case ACACIA_PLANK:
        return BlockType.ACACIA_SLAB;
      case DARK_OAK_PLANK:
        return BlockType.DARK_OAK_SLAB;
      case STONE_BRICKS:
        return BlockType.STONE_BRICK_SLAB;
      case COBBLESTONE:
        return BlockType.COBBLESTONE_SLAB;
      case SANDSTONE:
        return BlockType.SANDSTONE_SLAB;
      case RED_SANDSTONE:
        return BlockType.RED_SANDSTONE_SLAB;
      case BRICK:
        return BlockType.BRICK_SLAB;
      case QUARTZ:
        return BlockType.QUARTZ_SLAB;
      case PURPUR_BLOCK:
        return BlockType.PURPUR_SLAB;
      default:
        return BlockType.STONE_SLAB;
    }
  }

  /** A bottom slab for the given floor brush. */
  public static SlabBlock forFloor(BlockBrush floor) {
    BlockType floorType = floor instanceof SingleBlockBrush ? ((SingleBlockBrush) floor).getBlockType() : null;
    return new SlabBlock(slabTypeFor(floorType)).setTop(false);
  }
}
