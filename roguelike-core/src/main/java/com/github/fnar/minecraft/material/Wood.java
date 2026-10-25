package com.github.fnar.minecraft.material;

import com.github.fnar.minecraft.block.BlockType;
import com.github.fnar.minecraft.block.SingleBlockBrush;
import com.github.fnar.minecraft.block.normal.SlabBlock;
import com.github.fnar.minecraft.block.normal.StairsBlock;
import com.github.fnar.minecraft.block.redstone.DoorBlock;
import com.github.fnar.minecraft.item.Sapling;

import java.util.Random;

import greymerk.roguelike.worldgen.BlockBrush;
import greymerk.roguelike.worldgen.Direction;

public enum Wood {

  OAK,
  SPRUCE,
  BIRCH,
  JUNGLE,
  ACACIA,
  DARK_OAK;

  public static Wood chooseRandom() {
    return values()[(int) (Math.random() * values().length)];
  }

  public static Wood chooseRandom(Random random) {
    return values()[random.nextInt(values().length)];
  }

  public Sapling asSapling() {
    return new Sapling(this);
  }

  private BlockType getLeavesBlockType() {
    return switch (this) {
      case OAK -> BlockType.OAK_LEAVES;
      case SPRUCE -> BlockType.SPRUCE_LEAVES;
      case BIRCH -> BlockType.BIRCH_LEAVES;
      case JUNGLE -> BlockType.JUNGLE_LEAVES;
      case ACACIA -> BlockType.ACACIA_LEAVES2;
      case DARK_OAK -> BlockType.DARK_OAK_LEAVES;
    };
  }

  public SingleBlockBrush getLeaves() {
    return getLeavesBlockType().getBrush();
  }

  public BlockType getPlanksBlockType() {
    return switch (this) {
      case OAK -> BlockType.OAK_PLANK;
      case SPRUCE -> BlockType.SPRUCE_PLANK;
      case BIRCH -> BlockType.BIRCH_PLANK;
      case JUNGLE -> BlockType.JUNGLE_PLANK;
      case ACACIA -> BlockType.ACACIA_PLANK;
      case DARK_OAK -> BlockType.DARK_OAK_PLANK;
    };
  }

  public SingleBlockBrush getPlanks() {
    return getPlanksBlockType().getBrush();
  }

  private BlockType getLogBlockType() {
    return switch (this) {
      case OAK -> BlockType.OAK_LOG;
      case SPRUCE -> BlockType.SPRUCE_LOG;
      case BIRCH -> BlockType.BIRCH_LOG;
      case JUNGLE -> BlockType.JUNGLE_LOG;
      case ACACIA -> BlockType.ACACIA_LOG;
      case DARK_OAK -> BlockType.DARK_OAK_LOG;
    };
  }

  public BlockBrush getLog() {
    return getLogBlockType().getBrush().setFacing(Direction.UP);
  }

  private BlockType getFenceBlockType() {
    return switch (this) {
      case OAK -> BlockType.OAK_FENCE;
      case SPRUCE -> BlockType.SPRUCE_FENCE;
      case BIRCH -> BlockType.BIRCH_FENCE;
      case JUNGLE -> BlockType.JUNGLE_FENCE;
      case ACACIA -> BlockType.ACACIA_FENCE;
      case DARK_OAK -> BlockType.DARK_OAK_FENCE;
    };
  }

  public SingleBlockBrush getFence() {
    return getFenceBlockType().getBrush();
  }

  private BlockType getStairsBlockType() {
    return switch (this) {
      case OAK -> BlockType.OAK_STAIRS;
      case SPRUCE -> BlockType.SPRUCE_STAIRS;
      case BIRCH -> BlockType.BIRCH_STAIRS;
      case JUNGLE -> BlockType.JUNGLE_STAIRS;
      case ACACIA -> BlockType.ACACIA_STAIRS;
      case DARK_OAK -> BlockType.DARK_OAK_STAIRS;
    };
  }

  public StairsBlock getStairs() {
    return switch (this) {
      case OAK -> StairsBlock.oak();
      case SPRUCE -> StairsBlock.spruce();
      case BIRCH -> StairsBlock.birch();
      case JUNGLE -> StairsBlock.jungle();
      case ACACIA -> StairsBlock.acacia();
      case DARK_OAK -> StairsBlock.darkOak();
    };
  }

  public BlockType getSlabsBlockType() {
    return switch (this) {
      case OAK -> BlockType.OAK_SLAB;
      case SPRUCE -> BlockType.SPRUCE_SLAB;
      case BIRCH -> BlockType.BIRCH_SLAB;
      case JUNGLE -> BlockType.JUNGLE_SLAB;
      case ACACIA -> BlockType.ACACIA_SLAB;
      case DARK_OAK -> BlockType.DARK_OAK_SLAB;
    };
  }

  public SlabBlock getSlabs() {
    return switch (this) {
      case OAK -> SlabBlock.oak();
      case SPRUCE -> SlabBlock.spruce();
      case BIRCH -> SlabBlock.birch();
      case JUNGLE -> SlabBlock.jungle();
      case ACACIA -> SlabBlock.acacia();
      case DARK_OAK -> SlabBlock.darkOak();
    };
  }

  public DoorBlock getDoor() {
    return switch (this) {
      case OAK -> DoorBlock.oak();
      case SPRUCE -> DoorBlock.spruce();
      case BIRCH -> DoorBlock.birch();
      case JUNGLE -> DoorBlock.jungle();
      case ACACIA -> DoorBlock.acacia();
      case DARK_OAK -> DoorBlock.darkOak();
    };
  }

  public BlockType getSaplingBlockType() {
    return switch (this) {
      case OAK -> BlockType.OAK_SAPLING;
      case SPRUCE -> BlockType.SPRUCE_SAPLING;
      case BIRCH -> BlockType.BIRCH_SAPLING;
      case JUNGLE -> BlockType.JUNGLE_SAPLING;
      case ACACIA -> BlockType.ACACIA_SAPLING;
      case DARK_OAK -> BlockType.DARK_OAK_SAPLING;
    };
  }

  public SingleBlockBrush getSapling() {
    return getSaplingBlockType().getBrush();
  }
}
