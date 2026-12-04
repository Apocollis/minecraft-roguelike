package greymerk.roguelike.dungeon;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

import greymerk.roguelike.dungeon.base.RoomType;
import greymerk.roguelike.dungeon.layout.LevelLayout;
import greymerk.roguelike.dungeon.settings.LevelSettings;
import greymerk.roguelike.worldgen.Coord;
import greymerk.roguelike.worldgen.WorldEditor;

/** Creates a level's layout with its rooms assigned, by whichever generator the level asks for. */
public final class LevelLayoutFactory {

  private static final Logger logger = LogManager.getLogger(Dungeon.MOD_ID);

  public static final class Result {
    private final LevelLayout layout;
    private final boolean enhanced;
    private final List<RoomType> lostSingles;

    Result(LevelLayout layout, boolean enhanced, List<RoomType> lostSingles) {
      this.layout = layout;
      this.enhanced = enhanced;
      this.lostSingles = lostSingles;
    }

    public LevelLayout getLayout() {
      return layout;
    }

    /** True when the ENHANCED generator produced the layout (false for CLASSIC, MST and fallbacks). */
    public boolean isEnhanced() {
      return enhanced;
    }

    public List<RoomType> getLostSingles() {
      return lostSingles;
    }
  }

  private LevelLayoutFactory() {
  }

  public static Result create(LevelSettings settings, WorldEditor editor, Coord start, Random random) {
    if (settings.getGeneratorType().assignsRooms()) {
      Optional<LevelLayout> built = new EnhancedLayoutBuilder(settings, editor).build(start, random);
      if (built.isPresent()) {
        return new Result(built.get(), true, new ArrayList<>());
      }
    }
    LevelLayout layout = settings.getLayoutGenerator().generate(start, random);
    layout.setRandom(random);
    List<RoomType> lost = new RoomAssigner(settings, editor, layout).assign();
    lost.forEach(type -> logger.warn("Level {}: could not place the single room {}", settings.getLevel(), type));
    return new Result(layout, false, lost);
  }
}
