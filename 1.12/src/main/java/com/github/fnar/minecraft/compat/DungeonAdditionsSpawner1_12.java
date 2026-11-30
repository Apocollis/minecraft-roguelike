package com.github.fnar.minecraft.compat;

import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.fml.common.Loader;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Method;

import static greymerk.roguelike.dungeon.Dungeon.MOD_ID;

/**
 * Assigns a mob to a Dungeon Additions disappearing spawner ({@code da:end_spawner} and its
 * siblings). The obvious {@code setData(String, int, int)} overload is broken in the mod: it
 * builds the mob with {@code MobSpawnData(String)}, whose constructor never stores the id, so the
 * spawner holds a null id and crashes when a player comes near. This builds the mob with
 * {@code MobSpawnData(String, int)}, which does store it, and calls
 * {@code setData(MobSpawnData, int, int)}. It deliberately leaves the mob data's entity NBT unset:
 * with NBT, Dungeon Additions spawns the entity before its own placement checks, so every failed
 * attempt leaves a stray mob behind. Reflection keeps Dungeon Additions an optional dependency.
 */
public final class DungeonAdditionsSpawner1_12 {

  private static final Logger logger = LogManager.getLogger(MOD_ID);
  private static final String MOD = "da";
  private static final String MOB_DATA = "com.dungeon_additions.da.entity.logic.MobSpawnerLogic$MobSpawnData";
  private static final String TILE = "com.dungeon_additions.da.entity.tileEntity.TileEntityDisappearingSpawner";

  private DungeonAdditionsSpawner1_12() {
  }

  /** Returns true if the spawner was configured. */
  public static boolean configure(TileEntity tile, String entityId, int count, int activatingRange) {
    if (tile == null || !Loader.isModLoaded(MOD)) {
      return false;
    }
    try {
      Class<?> tileClass = Class.forName(TILE);
      if (!tileClass.isInstance(tile)) {
        logger.warn("Tile {} is not a Dungeon Additions disappearing spawner", tile.getClass().getName());
        return false;
      }
      Object logic = tileClass.getMethod("getSpawnerBaseLogic").invoke(tile);
      Class<?> mobDataClass = Class.forName(MOB_DATA);
      Object mobData = mobDataClass.getConstructor(String.class, int.class).newInstance(entityId, count);
      Method setData = logic.getClass().getMethod("setData", mobDataClass, int.class, int.class);
      setData.invoke(logic, mobData, count, activatingRange);
      tile.markDirty();
      return true;
    } catch (Throwable t) {
      logger.warn("Could not configure Dungeon Additions spawner: {}", t.toString());
      return false;
    }
  }
}
