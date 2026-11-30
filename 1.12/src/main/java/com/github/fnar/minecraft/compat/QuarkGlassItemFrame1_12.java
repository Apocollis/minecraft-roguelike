package com.github.fnar.minecraft.compat;

import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItemFrame;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.Loader;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import static greymerk.roguelike.dungeon.Dungeon.MOD_ID;

/**
 * Spawns a Quark glass item frame holding an item. The frame is an {@code EntityItemFrame}
 * subclass, built by reflection so Quark stays an optional dependency.
 */
public final class QuarkGlassItemFrame1_12 {

  private static final Logger logger = LogManager.getLogger(MOD_ID);
  private static final String CLASS = "vazkii.quark.decoration.entity.EntityGlassItemFrame";

  private QuarkGlassItemFrame1_12() {
  }

  /**
   * @param pos    the air cell the frame occupies
   * @param facing the side the frame faces; it hangs on the wall behind, opposite this side
   * @return true if the frame was spawned
   */
  public static boolean place(World world, BlockPos pos, EnumFacing facing, ItemStack item) {
    if (world == null || !Loader.isModLoaded("quark")) {
      return false;
    }
    try {
      Entity frame = (Entity) Class.forName(CLASS)
          .getConstructor(World.class, BlockPos.class, EnumFacing.class)
          .newInstance(world, pos, facing);
      if (!(frame instanceof EntityItemFrame)) {
        return false;
      }
      ((EntityItemFrame) frame).setDisplayedItem(item);
      return world.spawnEntity(frame);
    } catch (Throwable t) {
      logger.warn("Could not place Quark glass item frame at {}: {}", pos, t.toString());
      return false;
    }
  }
}
