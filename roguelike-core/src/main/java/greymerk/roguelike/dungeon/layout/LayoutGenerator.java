package greymerk.roguelike.dungeon.layout;

import java.util.Random;

import greymerk.roguelike.dungeon.layout.classic.LayoutGeneratorClassic;
import greymerk.roguelike.dungeon.layout.mst.LayoutGeneratorMST;
import greymerk.roguelike.dungeon.settings.LevelSettings;
import greymerk.roguelike.worldgen.Coord;

public interface LayoutGenerator {

  LevelLayout generate(Coord start, Random random);

  LevelLayout getLayout();

  enum Type {

    CLASSIC,
    MST,
    /** Rooms first, then hallways; places its own rooms, so the room assignment step is skipped. */
    ENHANCED;

    public boolean assignsRooms() {
      return this == ENHANCED;
    }

    public LayoutGenerator instantiate(LevelSettings levelSettings) {
      int numRooms = levelSettings.getNumRooms();
      int scatter = levelSettings.getScatter();
      int range = levelSettings.getRange();
      switch (this) {
        case CLASSIC:
        case ENHANCED: // the fallback when ENHANCED cannot place a required room
        default:
          return new LayoutGeneratorClassic(numRooms, scatter, range);
        case MST:
          return new LayoutGeneratorMST(numRooms, scatter);
      }
    }
  }

}
