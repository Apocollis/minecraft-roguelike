package com.github.fnar.roguelike.worldgen.generatables.thresholds;

import org.junit.Test;

import java.util.EnumSet;
import java.util.Random;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

public class ThresholdTest {

  @Test
  public void randomBlocking_isOnlyADoorOrIronBars() {
    Set<Threshold.Type> seen = EnumSet.noneOf(Threshold.Type.class);
    // one generator: the first draws of consecutively seeded Randoms are correlated
    Random random = new Random(12345);
    for (int i = 0; i < 500; i++) {
      seen.add(Threshold.Type.randomBlocking(random));
    }
    assertThat(seen).containsExactlyInAnyOrder(Threshold.Type.DOORWAY, Threshold.Type.IRON_BARRED);
  }
}
