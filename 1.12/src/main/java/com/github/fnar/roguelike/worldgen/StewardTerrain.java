package com.github.fnar.roguelike.worldgen;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.apocollis.chunksteward.api.ChunkStewardAPI;

import greymerk.roguelike.dungeon.Dungeon;

/**
 * Chunk Steward's terrain request API (API_VERSION 8): worker threads generate requested chunks
 * ahead of the server thread's own loads. Every call to those two methods stays in this class.
 *
 * <p>The version is read reflectively: {@code ChunkStewardAPI.API_VERSION} is a compile-time
 * constant, so a plain comparison would be folded to {@code true} against the compile jar and
 * guard nothing against an older Steward. The direct calls live in {@link Calls}, which the JVM
 * loads only after {@link #available()} has passed, so an older jar never meets a missing method.
 */
public final class StewardTerrain {

  static final int REQUIRED_API_VERSION = 8;

  private static final Logger logger = LogManager.getLogger(Dungeon.MOD_ID);

  private static Boolean available;

  private StewardTerrain() {
  }

  /** True when the installed Chunk Steward has the terrain request calls. */
  public static synchronized boolean available() {
    if (available == null) {
      available = detect();
    }
    return available;
  }

  private static boolean detect() {
    try {
      int version = ChunkStewardAPI.class.getField("API_VERSION").getInt(null);
      if (version >= REQUIRED_API_VERSION) {
        return true;
      }
      logger.info("Chunk Steward API {} has no terrain requests (need {}); the server thread generates footprint terrain.",
          version, REQUIRED_API_VERSION);
    } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
      logger.warn("Could not read the Chunk Steward API version; terrain requests are off.", e);
    }
    return false;
  }

  /**
   * Asks Steward to generate these chunks ahead (packed with {@code ChunkPos.asLong}, first needed
   * first). Returns the request id, or 0 when nothing was accepted, which is not an error.
   */
  public static int request(int dimension, long[] chunkPositions) {
    if (!available() || chunkPositions.length == 0) {
      return 0;
    }
    try {
      return Calls.request(dimension, chunkPositions);
    } catch (RuntimeException | LinkageError e) {
      disable("requestTerrain", e);
      return 0;
    }
  }

  /** Ends a request. Harmless for an unknown or already released id. */
  public static void release(int requestId) {
    if (requestId <= 0 || !available()) {
      return;
    }
    try {
      Calls.release(requestId);
    } catch (RuntimeException | LinkageError e) {
      disable("releaseTerrain", e);
    }
  }

  private static synchronized void disable(String call, Throwable cause) {
    available = false;
    logger.warn("Chunk Steward {} failed; terrain requests are off for this session.", call, cause);
  }

  private static final class Calls {

    static int request(int dimension, long[] chunkPositions) {
      return ChunkStewardAPI.requestTerrain(dimension, chunkPositions);
    }

    static void release(int requestId) {
      ChunkStewardAPI.releaseTerrain(requestId);
    }
  }
}
