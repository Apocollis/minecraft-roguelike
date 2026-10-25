package com.github.fnar.minecraft.item.mapper;

import com.github.fnar.minecraft.block.BlockType;
import com.github.fnar.minecraft.item.BlockItem;
import com.github.fnar.minecraft.item.CouldNotMapItemException;
import com.github.fnar.minecraft.item.Sapling;

import net.minecraft.item.ItemStack;

public class SaplingMapper1_12 extends BaseItemMapper1_12<Sapling> {
  @Override
  public Class<Sapling> getClazz() {
    return Sapling.class;
  }

  @Override
  public ItemStack map(Sapling sapling) throws CouldNotMapItemException {
    return new BlockItemMapper1_12().map(mapToBlock(sapling));
  }

  private BlockItem mapToBlock(Sapling item) throws CouldNotMapItemException {
    return switch (item.getWood()) {
      case OAK -> BlockType.OAK_SAPLING.asItem();
      case SPRUCE -> BlockType.SPRUCE_SAPLING.asItem();
      case BIRCH -> BlockType.BIRCH_SAPLING.asItem();
      case JUNGLE -> BlockType.JUNGLE_SAPLING.asItem();
      case ACACIA -> BlockType.ACACIA_SAPLING.asItem();
      case DARK_OAK -> BlockType.DARK_OAK_SAPLING.asItem();
      default -> throw new CouldNotMapItemException(item);
    };
  }

}
