package com.github.fnar.minecraft.compat;

import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.fml.common.Loader;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Random;

import static greymerk.roguelike.dungeon.Dungeon.MOD_ID;

/**
 * Gives a freshly placed Astral Sorcery collector crystal the state its ancient shrine crystals
 * have. The shrine does the same thing in a tile callback:
 * {@code TileCollectorCrystal.onPlace(randomMajorConstellation, null, maxRockProperties, null, ROCK_CRYSTAL)}.
 * Reflection keeps Astral Sorcery an optional dependency.
 */
public final class AstralCollectorCrystal1_12 {

  private static final Logger logger = LogManager.getLogger(MOD_ID);
  private static final String ASTRAL_SORCERY_MOD_ID = "astralsorcery";
  private static final String BASE = "hellfirepvp.astralsorcery.common.";

  private static boolean initialized;
  private static Class<?> tileClass;
  private static Method onPlaceMethod;
  private static Method majorConstellationsMethod;
  private static Method maxRockPropertiesMethod;
  private static Object rockCrystalType;

  private AstralCollectorCrystal1_12() {
  }

  private static synchronized void initReflection() {
    if (initialized) {
      return;
    }
    initialized = true;
    if (!Loader.isModLoaded(ASTRAL_SORCERY_MOD_ID)) {
      return;
    }
    try {
      tileClass = Class.forName(BASE + "tile.network.TileCollectorCrystal");
      Class<?> weakConstellation = Class.forName(BASE + "constellation.IWeakConstellation");
      Class<?> minorConstellation = Class.forName(BASE + "constellation.IMinorConstellation");
      Class<?> crystalProperties = Class.forName(BASE + "item.crystal.CrystalProperties");
      Class<?> crystalType = Class.forName(BASE + "block.network.BlockCollectorCrystalBase$CollectorCrystalType");

      onPlaceMethod = tileClass.getMethod("onPlace",
          weakConstellation, minorConstellation, crystalProperties, java.util.UUID.class, crystalType);
      majorConstellationsMethod = Class.forName(BASE + "constellation.ConstellationRegistry")
          .getMethod("getMajorConstellations");
      maxRockPropertiesMethod = crystalProperties.getMethod("getMaxRockProperties");
      rockCrystalType = Enum.valueOf(crystalType.asSubclass(Enum.class), "ROCK_CRYSTAL");
    } catch (Throwable t) {
      logger.warn("Could not initialize Astral Sorcery reflection hooks: {}", t.toString());
      onPlaceMethod = null;
    }
  }

  /** Returns true if the tile was initialised. */
  public static boolean initialize(TileEntity tile, Random random) {
    if (tile == null || random == null || !Loader.isModLoaded(ASTRAL_SORCERY_MOD_ID)) {
      return false;
    }
    if (!initialized) {
      initReflection();
    }
    if (onPlaceMethod == null || !tileClass.isInstance(tile)) {
      return false;
    }
    try {
      List<?> constellations = (List<?>) majorConstellationsMethod.invoke(null);
      if (constellations == null || constellations.isEmpty()) {
        logger.warn("Astral Sorcery has no major constellations registered; leaving the crystal uninitialised");
        return false;
      }
      Object constellation = constellations.get(random.nextInt(constellations.size()));
      Object properties = maxRockPropertiesMethod.invoke(null);
      onPlaceMethod.invoke(tile, constellation, null, properties, null, rockCrystalType);
      return true;
    } catch (Throwable t) {
      logger.warn("Could not initialise Astral Sorcery collector crystal: {}", t.toString());
      return false;
    }
  }
}
