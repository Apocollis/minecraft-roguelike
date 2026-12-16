package greymerk.roguelike.dungeon.settings;

import com.github.fnar.forge.ModLoader;

import org.junit.Before;
import org.junit.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import greymerk.roguelike.worldgen.Coord;
import greymerk.roguelike.worldgen.WorldEditor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The dungeon type is drawn with the coordinate-seeded random, not the editor's shared one. */
public class SettingsResolverSeedingTest {

  private SettingsResolver resolver;
  private WorldEditor editor;

  @Before
  public void setUp() {
    SettingsContainer container = new SettingsContainer(mock(ModLoader.class));
    for (String name : new String[]{"alpha", "beta", "gamma", "delta"}) {
      DungeonSettings settings = new DungeonSettings(name);
      settings.setExclusive(true);
      container.put(settings);
    }
    resolver = new SettingsResolver(container);

    editor = mock(WorldEditor.class);
    // like WorldEditor1_12: one shared Random, re-seeded from the position on request
    when(editor.getRandom()).thenReturn(new Random(12345));
    when(editor.getRandom(any(Coord.class))).thenAnswer(call -> {
      Coord coord = call.getArgument(0);
      return new Random(coord.getX() * 31L + coord.getZ());
    });
  }

  private String chosenAt(int x, int z) {
    return resolver.chooseRandom(editor, new Coord(x, 40, z)).map(settings -> settings.getName()).orElse("none");
  }

  @Test
  public void theSameSpotAlwaysPicksTheSameType() {
    for (int i = 0; i < 20; i++) {
      assertThat(chosenAt(i * 100, i * 37)).isEqualTo(chosenAt(i * 100, i * 37));
    }
  }

  @Test
  public void differentSpotsPickDifferentTypes() {
    Set<String> chosen = new HashSet<>();
    for (int i = 0; i < 40; i++) {
      chosen.add(chosenAt(i * 173, i * 59));
    }
    assertThat(chosen).hasSizeGreaterThan(1).doesNotContain("none");
  }

  @Test
  public void theSharedConstantRandomIsNotUsed() {
    chosenAt(10, 10);

    verify(editor, never()).getRandom();
  }
}
