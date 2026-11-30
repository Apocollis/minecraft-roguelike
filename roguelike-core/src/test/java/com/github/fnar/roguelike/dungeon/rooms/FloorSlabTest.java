package com.github.fnar.roguelike.dungeon.rooms;

import com.github.fnar.minecraft.block.BlockType;

import org.junit.Test;

import static org.assertj.core.api.Assertions.assertThat;

public class FloorSlabTest {

  @Test
  public void planksMapToTheirSlab() {
    assertThat(FloorSlab.slabTypeFor(BlockType.OAK_PLANK)).isEqualTo(BlockType.OAK_SLAB);
    assertThat(FloorSlab.slabTypeFor(BlockType.SPRUCE_PLANK)).isEqualTo(BlockType.SPRUCE_SLAB);
  }

  @Test
  public void stoneBricksMapToStoneBrickSlab() {
    assertThat(FloorSlab.slabTypeFor(BlockType.STONE_BRICKS)).isEqualTo(BlockType.STONE_BRICK_SLAB);
  }

  @Test
  public void unknownOrMissingFloorFallsBackToStoneSlab() {
    assertThat(FloorSlab.slabTypeFor(BlockType.GLOWSTONE)).isEqualTo(BlockType.STONE_SLAB);
    assertThat(FloorSlab.slabTypeFor(null)).isEqualTo(BlockType.STONE_SLAB);
  }
}
