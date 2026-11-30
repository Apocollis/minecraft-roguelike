package com.github.fnar.roguelike.dungeon.rooms;

import com.google.gson.JsonObject;

import com.github.fnar.forge.ModLoader;
import com.github.fnar.minecraft.block.BlockType;
import com.github.fnar.minecraft.block.SingleBlockBrush;
import com.github.fnar.minecraft.block.normal.StairsBlock;
import com.github.fnar.roguelike.worldgen.generatables.SkylightShaft;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.List;
import java.util.Optional;

import greymerk.roguelike.dungeon.Dungeon;
import greymerk.roguelike.dungeon.base.BaseRoom;
import greymerk.roguelike.dungeon.rooms.RoomSetting;
import greymerk.roguelike.dungeon.settings.LevelSettings;
import greymerk.roguelike.treasure.TreasureChest;
import greymerk.roguelike.treasure.loot.ChestType;
import greymerk.roguelike.worldgen.BlockBrush;
import greymerk.roguelike.worldgen.Coord;
import greymerk.roguelike.worldgen.Direction;
import greymerk.roguelike.worldgen.WorldEditor;
import greymerk.roguelike.worldgen.shapes.RectSolid;

/**
 * A chamber with an ancient-shrine collector crystal and a Luminous Crafting Table three blocks
 * beneath it, under a sealed, glass-capped shaft that gives both a view of the sky.
 * Without Astral Sorcery the room is a plain themed chamber with a chest.
 */
public class AstralObservatoryRoom extends BaseRoom {

  private static final String ASTRAL_SORCERY = "astralsorcery";
  private static final int CRYSTAL_HEIGHT = 3;
  private static final Logger logger = LogManager.getLogger(Dungeon.MOD_ID);
  /** Pedestal columns to try, as {x, z} offsets from the room centre. */
  private static final int[][] SHAFT_OFFSETS = {
      {0, 0}, {2, 0}, {-2, 0}, {0, 2}, {0, -2}, {2, 2}, {2, -2}, {-2, 2}, {-2, -2}
  };

  public AstralObservatoryRoom(RoomSetting roomSetting, LevelSettings levelSettings, WorldEditor worldEditor) {
    super(roomSetting, levelSettings, worldEditor);
    this.wallDist = 5;
    this.ceilingHeight = 6;
  }

  @Override
  protected void generateDecorations(Coord at, List<Direction> entrances) {
    boolean astralLoaded = isAstralSorceryLoaded();
    Optional<Coord> column = astralLoaded ? findShaftColumn(at) : Optional.empty();

    generatePillars(at);
    generateLights(at, column);
    generateChest(at, getEntrance(entrances));

    if (!astralLoaded) {
      return;
    }
    if (!column.isPresent()) {
      logger.warn("Astral observatory at {} (level {}) has no shaft column clear of the levels above; "
          + "building a plain chamber", at, levelSettings.getLevel());
      return;
    }
    new SkylightShaft(worldEditor).generate(
        column.get(),
        at.getY() + getCeilingHeight(),
        primaryWallBrush(),
        BlockType.GLASS.getBrush(),
        primaryStairBrush().copy());
    // The table is placed last: it only works when placed after the crystal exists.
    generateCrystalThenAltar(column.get());
  }

  /**
   * The first column, centre first, whose 3x3 footprint stays clear of rooms and tunnels on the
   * levels above and of the entrance tower. Level 0 only has to avoid the tower.
   */
  private Optional<Coord> findShaftColumn(Coord at) {
    int level = levelSettings.getLevel();
    int fromY = at.getY() + getCeilingHeight();
    int toY = fromY + Dungeon.VERTICAL_SPACING * (level + 1);
    for (int[] offset : SHAFT_OFFSETS) {
      Coord column = at.copy().translate(offset[0], 0, offset[1]);
      if (SkylightShaft.isColumnClear(column, fromY, toY, c -> worldEditor.isOccupiedByDungeonAbove(c, level))) {
        return Optional.of(column);
      }
    }
    return Optional.empty();
  }

  /** Four pillars, each capped with upside-down theme stairs facing away from it. */
  private void generatePillars(Coord at) {
    BlockBrush pillar = primaryPillarBrush();
    StairsBlock cap = primaryStairBrush().copy();
    int topOffset = getCeilingHeight() - 1;
    for (Direction first : Direction.CARDINAL) {
      for (Direction second : first.orthogonals()) {
        Coord base = at.copy().translate(first, 3).translate(second, 3);
        Coord top = base.copy().up(topOffset);
        pillar.fill(worldEditor, RectSolid.newRect(base, top));
        for (Direction side : Direction.CARDINAL) {
          cap.setUpsideDown(true).setFacing(side).stroke(worldEditor, top.copy().translate(side), true, false);
        }
      }
    }
  }

  /**
   * Lights sit in the ceiling plane, flush with it. A light that would land inside the shaft's
   * 3x3 footprint is skipped.
   */
  private void generateLights(Coord at, Optional<Coord> shaftColumn) {
    for (Direction side : Direction.CARDINAL) {
      Coord light = at.copy().translate(side, 3).up(getCeilingHeight());
      if (shaftColumn.isPresent() && isWithinShaftFootprint(light, shaftColumn.get())) {
        continue;
      }
      primaryLightBrush().stroke(worldEditor, light, true, true);
    }
  }

  private static boolean isWithinShaftFootprint(Coord coord, Coord shaftColumn) {
    return Math.abs(coord.getX() - shaftColumn.getX()) <= 1 && Math.abs(coord.getZ() - shaftColumn.getZ()) <= 1;
  }

  private void generateChest(Coord at, Direction entrance) {
    Direction back = entrance.reverse();
    Coord chest = at.copy().translate(back, getWallDist() - 1).translate(back.left(), getWallDist() - 1);
    new TreasureChest(chest, worldEditor)
        .withChestType(getChestTypeOrUse(ChestType.chooseRandomAmong(random(), ChestType.UNCOMMON_TREASURES)))
        .withFacing(entrance)
        .withTrap(false)
        .stroke(worldEditor, chest);
  }

  /**
   * The table sits on the floor and the crystal three blocks above it. The two blocks between
   * stay air so the table keeps its own view of the sky. The crystal goes first, then the table,
   * because the table has to be placed after the crystal to work.
   */
  private void generateCrystalThenAltar(Coord at) {
    Coord crystal = at.copy().up(CRYSTAL_HEIGHT);
    namedBlock("astralsorcery:blockcollectorcrystal", 0).stroke(worldEditor, crystal, true, true);
    worldEditor.initAstralCollectorCrystal(crystal);

    // ALTAR_1 is the Luminous Crafting Table.
    namedBlock("astralsorcery:blockaltar", 0).stroke(worldEditor, at, true, true);
  }

  private boolean isAstralSorceryLoaded() {
    ModLoader modLoader = worldEditor.getModLoader();
    return modLoader != null && modLoader.isModLoaded(ASTRAL_SORCERY);
  }

  private static SingleBlockBrush namedBlock(String name, int meta) {
    JsonObject json = new JsonObject();
    json.addProperty("name", name);
    json.addProperty("meta", meta);
    return new SingleBlockBrush(json);
  }
}
