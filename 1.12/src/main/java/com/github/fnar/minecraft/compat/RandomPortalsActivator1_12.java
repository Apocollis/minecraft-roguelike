package com.github.fnar.minecraft.compat;

import com.github.fnar.minecraft.world.BlockPosMapper1_12;

import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.Loader;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

import greymerk.roguelike.worldgen.Coord;

import static greymerk.roguelike.dungeon.Dungeon.MOD_ID;

public final class RandomPortalsActivator1_12 {

  private static final Logger logger = LogManager.getLogger(MOD_ID);
  private static final String RANDOM_PORTALS_MOD_ID = "randomportals";

  private static boolean initialized;
  private static Method hasGroupMethod;
  private static Method getPortalTypeMethod;
  private static Constructor<?> activatorConstructor;
  private static Method forcePortalTypeMethod;
  private static Method setUserCreatedMethod;
  private static Method activateMethod;

  private RandomPortalsActivator1_12() {
  }

  private static synchronized void initReflection() {
    if (initialized) {
      return;
    }
    initialized = true;
    if (!Loader.isModLoaded(RANDOM_PORTALS_MOD_ID)) {
      return;
    }
    try {
      Class<?> portalTypes = Class.forName("com.therandomlabs.randomportals.api.config.PortalTypes");
      hasGroupMethod = portalTypes.getMethod("hasGroup", String.class);
      getPortalTypeMethod = portalTypes.getMethod("get", int.class, String.class);

      Class<?> activatorClass = Class.forName("com.therandomlabs.randomportals.api.netherportal.NetherPortalActivator");
      Class<?> portalTypeClass = Class.forName("com.therandomlabs.randomportals.api.config.PortalType");
      activatorConstructor = activatorClass.getConstructor();
      forcePortalTypeMethod = activatorClass.getMethod("forcePortalType", portalTypeClass);
      setUserCreatedMethod = activatorClass.getMethod("setUserCreated", boolean.class);
      activateMethod = activatorClass.getMethod("activate", World.class, BlockPos.class, ItemStack.class);
    } catch (Throwable t) {
      logger.warn("Could not initialize RandomPortals reflection hooks: {}", t.toString());
      hasGroupMethod = null;
    }
  }

  public static boolean activate(World world, Coord inner, String groupId) {
    if (world == null || world.isRemote || groupId == null || groupId.isEmpty()) {
      return false;
    }
    if (!Loader.isModLoaded(RANDOM_PORTALS_MOD_ID)) {
      return false;
    }
    if (!initialized) {
      initReflection();
    }
    if (hasGroupMethod == null) {
      return false;
    }
    try {
      Boolean hasGroup = (Boolean) hasGroupMethod.invoke(null, groupId);
      if (hasGroup == null || !hasGroup) {
        logger.warn("RandomPortals group '{}' is not loaded; leaving dungeon portal unlit", groupId);
        return false;
      }

      Object portalType = getPortalTypeMethod.invoke(null, world.provider.getDimension(), groupId);
      if (portalType == null) {
        logger.warn("RandomPortals group '{}' has no type for dimension {}", groupId, world.provider.getDimension());
        return false;
      }

      Object activator = activatorConstructor.newInstance();
      forcePortalTypeMethod.invoke(activator, portalType);
      setUserCreatedMethod.invoke(activator, false);

      BlockPos pos = BlockPosMapper1_12.map(inner);
      Object portal = activateMethod.invoke(activator, world, pos, ItemStack.EMPTY);
      return portal != null;
    } catch (Throwable t) {
      logger.warn("Could not activate RandomPortals group '{}': {}", groupId, t.toString());
      return false;
    }
  }
}
