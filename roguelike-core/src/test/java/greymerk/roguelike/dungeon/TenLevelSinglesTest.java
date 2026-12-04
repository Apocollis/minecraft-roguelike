package greymerk.roguelike.dungeon;

import com.google.common.base.Charsets;
import com.google.common.io.Resources;

import com.github.fnar.forge.ModLoader;

import org.junit.BeforeClass;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Collectors;

import greymerk.roguelike.dungeon.base.RoomType;
import greymerk.roguelike.dungeon.layout.DungeonNode;
import greymerk.roguelike.dungeon.layout.DungeonTunnel;
import greymerk.roguelike.dungeon.layout.LayoutGenerator;
import greymerk.roguelike.dungeon.layout.LevelLayout;
import greymerk.roguelike.dungeon.rooms.RoomSetting;
import greymerk.roguelike.dungeon.settings.DungeonSettings;
import greymerk.roguelike.dungeon.settings.LevelSettings;
import greymerk.roguelike.dungeon.settings.SettingsContainer;
import greymerk.roguelike.dungeon.settings.SettingsResolver;
import greymerk.roguelike.worldgen.Coord;
import greymerk.roguelike.worldgen.WorldEditor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Simulates the layout and room assignment of the 10-level dungeon, using a snapshot of the DEVBOX
 * config (src/test/resources/devbox-10level; refresh with scripts/refresh_test_config.ps1), and
 * fails if any room declared {@code single} for a level is not placed on it.
 */
public class TenLevelSinglesTest {

  private static final int SEEDS = 100;
  private static final int LEVELS = 10;
  private static final Coord START = new Coord(0, 40, 0);
  private static final String[] FILES = {
      "layout_10level.json", "rooms_10level.json", "theme_10level.json", "dungeon_10level.json"};

  private static DungeonSettings dungeon;

  @BeforeClass
  public static void loadSnapshot() throws Exception {
    ModLoader modLoader = requiredModName -> false;
    SettingsContainer container = new SettingsContainer(modLoader);
    for (String file : FILES) {
      container.put(Resources.toString(Resources.getResource("devbox-10level/" + file), Charsets.UTF_8));
    }
    dungeon = new SettingsResolver(container).resolve("arcanaquest:test_10level");
  }

  private static WorldEditor editor(long seed) {
    WorldEditor editor = mock(WorldEditor.class);
    when(editor.getRandom()).thenReturn(new Random(seed));
    when(editor.getRandom(any(Coord.class))).thenAnswer(call -> new Random(seed));
    return editor;
  }


  private static int levels;
  private static int fallbacks;

  private static List<String> run(LayoutGenerator.Type type, int numRoomsOverride) {
    List<String> failures = new ArrayList<>();
    levels = 0;
    fallbacks = 0;
    for (int level = 0; level < LEVELS; level++) {
      for (long seed = 0; seed < SEEDS; seed++) {
        LevelSettings settings = new LevelSettings(dungeon.getLevelSettings(level));
        settings.setGenerator(type);
        if (numRoomsOverride > 0) {
          settings.setNumRooms(numRoomsOverride);
        }
        WorldEditor editor = editor(seed);
        Random random = editor.getRandom(START);
        LevelLayoutFactory.Result created = LevelLayoutFactory.create(settings, editor, START, random);
        LevelLayout layout = created.getLayout();
        List<RoomType> lost = created.getLostSingles();
        levels++;
        if (type.assignsRooms() && !created.isEnhanced()) {
          fallbacks++;
        }
        for (RoomType missing : lost) {
          failures.add("level " + level + " seed " + seed + " " + type + ": " + missing + " reported lost");
        }
        // independent of the assigner's own report: every declared single is on a node
        Map<RoomType, Long> placed = layout.getNodes().stream()
            .filter(node -> node.getRoom() != null)
            .collect(Collectors.groupingBy(node -> node.getRoom().getRoomType(), Collectors.counting()));
        Map<RoomType, Long> declared = settings.getRooms().getSingleRoomSettings().stream()
            .collect(Collectors.groupingBy(RoomSetting::getRoomType, Collectors.counting()));
        for (Map.Entry<RoomType, Long> entry : declared.entrySet()) {
          long have = placed.getOrDefault(entry.getKey(), 0L);
          if (have < entry.getValue()) {
            failures.add("level " + level + " seed " + seed + " " + type + ": " + entry.getKey()
                + " declared " + entry.getValue() + ", placed " + have);
          }
        }
      }
    }
    return failures;
  }

  @Test
  public void classicLevelsPlaceEverySingle() {
    assertThat(run(LayoutGenerator.Type.CLASSIC, 0)).isEmpty();
  }

  @Test
  public void mstLevelsPlaceEverySingle() {
    assertThat(run(LayoutGenerator.Type.MST, 0)).isEmpty();
  }

  @Test
  public void singlesAreReservedEvenWhenTheyOutnumberTheRoomCount() {
    // a few rooms per level against up to a dozen declared singles: every one must still be placed
    assertThat(run(LayoutGenerator.Type.CLASSIC, 4)).isEmpty();
    assertThat(run(LayoutGenerator.Type.MST, 4)).isEmpty();
  }

  @Test
  public void enhancedLevelsPlaceEverySingleAndRarelyFallBack() {
    assertThat(run(LayoutGenerator.Type.ENHANCED, 0)).isEmpty();
    assertThat(fallbacks).as("fallbacks to CLASSIC out of " + levels).isLessThan(levels / 10);
  }

  @Test
  public void enhancedLevelsPlaceEverySingleWhenTheyOutnumberTheRoomCount() {
    assertThat(run(LayoutGenerator.Type.ENHANCED, 4)).isEmpty();
  }

  @Test
  public void enhancedHallwaysAreShortAndTheExitIsFarFromTheEntrance() {
    for (int level = 0; level < LEVELS; level++) {
      List<Integer> lengths = new ArrayList<>();
      int farExits = 0;
      int built = 0;
      for (long seed = 0; seed < 30; seed++) {
        LevelSettings settings = new LevelSettings(dungeon.getLevelSettings(level));
        settings.setGenerator(LayoutGenerator.Type.ENHANCED);
        WorldEditor editor = editor(seed);
        LevelLayoutFactory.Result created = LevelLayoutFactory.create(settings, editor, START, editor.getRandom(START));
        if (!created.isEnhanced()) {
          continue;
        }
        built++;
        LevelLayout layout = created.getLayout();
        Map<String, DungeonNode> byPosition = new HashMap<>();
        layout.getNodes().forEach(node -> byPosition.put(node.getPosition().getX() + "," + node.getPosition().getZ(), node));
        for (DungeonTunnel tunnel : layout.getTunnels()) {
          Coord[] ends = tunnel.getEnds();
          DungeonNode a = byPosition.get(ends[0].getX() + "," + ends[0].getZ());
          DungeonNode b = byPosition.get(ends[1].getX() + "," + ends[1].getZ());
          int centre = Math.abs(ends[0].getX() - ends[1].getX()) + Math.abs(ends[0].getZ() - ends[1].getZ());
          lengths.add(centre - (a == null ? 0 : a.getSize()) - (b == null ? 0 : b.getSize()));
        }
        double farthest = layout.getNodes().stream().mapToDouble(node -> distanceFromStart(node.getPosition())).max().orElse(0);
        if (distanceFromStart(layout.getEnd().getPosition()) >= farthest * 0.8) {
          farExits++;
        }
      }
      Collections.sort(lengths);
      assertThat(lengths.get(lengths.size() * 9 / 10)).as("level " + level + " 90th percentile hallway length").isLessThanOrEqualTo(22);
      assertThat(farExits).as("level " + level + " exits in the outer fifth, of " + built).isGreaterThanOrEqualTo(built * 8 / 10);
    }
  }

  private static double distanceFromStart(Coord position) {
    return Math.hypot(position.getX() - START.getX(), position.getZ() - START.getZ());
  }

  @Test
  public void enhancedLayoutsAreTheSameForTheSameSeed() {
    // CLASSIC and MST are not checked: they keep nodes in hash sets, so their order (not their
    // content) varies between runs; that is how they behaved before ENHANCED existed
    for (int level : new int[]{0, 6, 9}) {
      for (long seed = 0; seed < 10; seed++) {
        assertThat(signature(LayoutGenerator.Type.ENHANCED, level, seed)).as("level " + level + " seed " + seed)
            .isEqualTo(signature(LayoutGenerator.Type.ENHANCED, level, seed));
      }
    }
  }

  private static String signature(LayoutGenerator.Type type, int level, long seed) {
    LevelSettings settings = new LevelSettings(dungeon.getLevelSettings(level));
    settings.setGenerator(type);
    WorldEditor editor = editor(seed);
    LevelLayout layout = LevelLayoutFactory.create(settings, editor, START, editor.getRandom(START)).getLayout();
    return layout.getNodes().stream()
        .map(node -> node.getPosition() + "=" + (node.getRoom() == null ? "-" : node.getRoom().getRoomType()))
        .collect(Collectors.joining(";")) + "|" + layout.getTunnels().size();
  }
}
