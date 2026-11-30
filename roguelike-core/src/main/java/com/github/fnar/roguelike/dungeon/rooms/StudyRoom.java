package com.github.fnar.roguelike.dungeon.rooms;

import com.google.gson.JsonObject;

import com.github.fnar.forge.ModLoader;
import com.github.fnar.minecraft.block.SingleBlockBrush;
import com.github.fnar.minecraft.block.decorative.FlowerPotBlock;
import com.github.fnar.minecraft.block.decorative.TorchBlock;
import com.github.fnar.minecraft.block.normal.StairsBlock;
import com.github.fnar.minecraft.item.RldItemStack;
import com.github.fnar.minecraft.item.StringlyNamedItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import greymerk.roguelike.dungeon.base.BaseRoom;
import greymerk.roguelike.dungeon.rooms.RoomSetting;
import greymerk.roguelike.dungeon.settings.LevelSettings;
import greymerk.roguelike.treasure.TreasureChest;
import greymerk.roguelike.treasure.loot.ChestType;
import greymerk.roguelike.util.DyeColor;
import greymerk.roguelike.worldgen.BlockBrush;
import greymerk.roguelike.worldgen.Coord;
import greymerk.roguelike.worldgen.Direction;
import greymerk.roguelike.worldgen.WorldEditor;
import greymerk.roguelike.worldgen.shapes.RectSolid;

import static com.github.fnar.minecraft.block.normal.ColoredBlock.carpet;

public class StudyRoom extends BaseRoom {

  /** Bookshelf rows above the floor row: floor level up to the ceiling's last interior row. */
  private static final int SHELF_TOP = 3;
  private static final int CHEST_MAX_ROW = 2;

  public StudyRoom(RoomSetting roomSetting, LevelSettings levelSettings, WorldEditor worldEditor) {
    super(roomSetting, levelSettings, worldEditor);
    this.wallDist = 4;
    this.ceilingHeight = 4;
  }

  @Override
  protected void generateDecorations(Coord at, List<Direction> entrances) {
    Direction entrance = getEntrance(entrances);
    generateBookshelves(at, entrance);
    generateDesk(at, entrance);
    generateLight(at);
    generateLightStairs(at);
    generateBookshelfChests(at, entrance);
    generateHiddenResearchFrame(at, entrance);
  }

  private void generateBookshelves(Coord at, Direction entrance) {
    BlockBrush shelves = primaryBookshelfBrush();
    int inset = getWallDist() - 1;
    for (Direction wall : Direction.CARDINAL) {
      if (wall == entrance) {
        continue;
      }
      Coord left = at.copy().translate(wall, inset).translate(wall.left(), inset);
      Coord right = at.copy().translate(wall, inset).translate(wall.right(), inset);
      if (wall == entrance.reverse()) {
        shelves.fill(worldEditor, RectSolid.newRect(left, left.copy().up(SHELF_TOP)));
        shelves.fill(worldEditor, RectSolid.newRect(right, right.copy().up(SHELF_TOP)));
        continue;
      }
      shelves.fill(worldEditor, RectSolid.newRect(left, right.copy().up(SHELF_TOP)));
    }
  }

  private void generateDesk(Coord at, Direction entrance) {
    Direction back = entrance.reverse();
    Coord deskCenter = at.copy().translate(back, getWallDist() - 2);

    if (isThaumcraftLoaded()) {
      generateThaumcraftTables(deskCenter, entrance);
    } else {
      generateOakDesk(deskCenter, back);
      TorchBlock.torch().stroke(worldEditor, deskCenter.copy().translate(entrance.left()).up());
    }

    generateCarpet(deskCenter, entrance);
  }

  private boolean isThaumcraftLoaded() {
    ModLoader modLoader = worldEditor.getModLoader();
    return modLoader != null && modLoader.isModLoaded("thaumcraft");
  }

  private void generateThaumcraftTables(Coord deskCenter, Direction entrance) {
    // DUNSWE meta; reverse so the model front faces the doorway.
    int frontMeta = deviceFacingMeta(entrance.reverse());
    Coord researchTable = deskCenter.copy().translate(entrance.left());
    Coord woodTable = deskCenter.copy().translate(entrance.right());

    namedBlock("thaumcraft:research_table", frontMeta).stroke(worldEditor, researchTable);
    namedBlock("thaumcraft:arcane_workbench", frontMeta).stroke(worldEditor, deskCenter);
    namedBlock("thaumcraft:table_wood", frontMeta).stroke(worldEditor, woodTable);
    namedBlock("thaumcraft:jar_brain", 0).stroke(worldEditor, woodTable.copy().up());

    worldEditor.setItem(researchTable, 0, new StringlyNamedItem("thaumcraft:scribing_tools").asStack());
    worldEditor.setItem(researchTable, 1, new StringlyNamedItem("minecraft:paper").asStack().withCount(64));
  }

  private void generateCarpet(Coord deskCenter, Direction entrance) {
    Coord start = deskCenter.copy().translate(entrance).translate(entrance.left());
    Coord end = deskCenter.copy().translate(entrance, 3).translate(entrance.right());
    carpet().setColor(DyeColor.PURPLE).fill(worldEditor, RectSolid.newRect(start, end));
  }

  private static int deviceFacingMeta(Direction facing) {
    switch (facing) {
      case DOWN:
        return 0;
      case UP:
        return 1;
      case NORTH:
        return 2;
      case SOUTH:
        return 3;
      case WEST:
        return 4;
      default:
        return 5;
    }
  }

  private static SingleBlockBrush namedBlock(String name, int meta) {
    JsonObject json = new JsonObject();
    json.addProperty("name", name);
    json.addProperty("meta", meta);
    return new SingleBlockBrush(json);
  }

  private void generateOakDesk(Coord deskCenter, Direction back) {
    StairsBlock stair = StairsBlock.oak();
    stair.setUpsideDown(false).setFacing(back.reverse()).stroke(worldEditor, deskCenter.copy().translate(back.reverse()));
    stair.setUpsideDown(true).setFacing(back).stroke(worldEditor, deskCenter);
    stair.setUpsideDown(true).setFacing(back.clockwise()).stroke(worldEditor, deskCenter.copy().translate(back.antiClockwise()));
    stair.setUpsideDown(true).setFacing(back.antiClockwise()).stroke(worldEditor, deskCenter.copy().translate(back.clockwise()));
    FlowerPotBlock.flowerPot().withRandomContent(worldEditor.getRandom()).stroke(worldEditor, deskCenter.copy().up());
  }

  private void generateLight(Coord at) {
    primaryLightBrush().stroke(worldEditor, at.copy().up(getCeilingHeight() - 1));
  }

  /** Upside-down theme stairs on the four sides of the light, each facing away from it. */
  private void generateLightStairs(Coord at) {
    Coord light = at.copy().up(getCeilingHeight() - 1);
    StairsBlock stair = primaryStairBrush().copy();
    for (Direction side : Direction.CARDINAL) {
      stair.setUpsideDown(true).setFacing(side).stroke(worldEditor, light.copy().translate(side), true, true);
    }
  }

  /**
   * One or two Charm bookshelf chests in each side wall (left and right of the entrance), at random
   * reachable spots. They are BOOK-type treasure chests, so the dungeon config can fill them.
   */
  private void generateBookshelfChests(Coord at, Direction entrance) {
    if (!isModLoaded("charm")) {
      return;
    }
    int inset = getWallDist() - 1;
    for (Direction wall : List.of(entrance.left(), entrance.right())) {
      List<int[]> spots = new ArrayList<>();
      for (int along = -2; along <= 2; along++) {
        for (int row = 0; row <= CHEST_MAX_ROW; row++) {
          spots.add(new int[]{along, row});
        }
      }
      Collections.shuffle(spots, random());
      int count = 1 + random().nextInt(2);
      for (int[] spot : spots.subList(0, count)) {
        Coord coord = at.copy().translate(wall, inset).translate(wall.left(), spot[0]).up(spot[1]);
        new TreasureChest(coord, worldEditor)
            .withChestType(getChestTypeOrUse(ChestType.BOOK))
            .withBlock(namedBlock("charm:bookshelf_chest", 0))
            .stroke(worldEditor, coord);
      }
    }
  }

  /** A glass item frame lying on the floor behind the arcane workbench, holding a random curio. */
  private void generateHiddenResearchFrame(Coord at, Direction entrance) {
    if (!isThaumcraftLoaded() || !isModLoaded("quark")) {
      return;
    }
    Coord frame = at.copy().translate(entrance.reverse(), getWallDist() - 1);
    RldItemStack curio = new StringlyNamedItem("thaumcraft:curio").asStack().withDamage(random().nextInt(6));
    worldEditor.placeGlassItemFrame(frame, Direction.UP, curio);
  }

  private boolean isModLoaded(String modId) {
    ModLoader modLoader = worldEditor.getModLoader();
    return modLoader != null && modLoader.isModLoaded(modId);
  }

}
