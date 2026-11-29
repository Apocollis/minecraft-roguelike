package greymerk.roguelike.dungeon.layout;

import com.google.common.collect.Lists;

import org.junit.Test;

import greymerk.roguelike.dungeon.base.BaseRoom;
import greymerk.roguelike.dungeon.base.RoomType;
import greymerk.roguelike.worldgen.Coord;
import greymerk.roguelike.worldgen.Direction;

import static org.assertj.core.api.Assertions.assertThat;

public class LevelLayoutTest {

  private static final int Y = 50;

  private final BaseRoom study = RoomType.STUDY.newSingleRoomSetting().instantiate(null, null);

  private static DungeonNode leaf(int x, int z) {
    return new DungeonNode(Lists.newArrayList(Direction.WEST), new Coord(x, Y, z));
  }

  private static LevelLayout layoutWithEdges() {
    LevelLayout layout = new LevelLayout();
    layout.setStart(new DungeonNode(Lists.newArrayList(Direction.EAST, Direction.WEST), new Coord(0, Y, 0)));
    layout.setEnd(new DungeonNode(Lists.newArrayList(Direction.EAST), new Coord(0, Y, 200)));
    return layout;
  }

  @Test
  public void getBestFit_study_choosesLeafWhoseOnlyTunnelIsItsOwn() {
    LevelLayout layout = layoutWithEdges();
    DungeonNode candidate = leaf(40, 0);
    layout.addNode(candidate);
    layout.addTunnel(new DungeonTunnel(new Coord(0, Y, 0), new Coord(40, Y, 0)));

    assertThat(layout.getBestFit(study)).isSameAs(candidate);
  }

  @Test
  public void getBestFit_study_rejectsLeafWithAForeignTunnelThroughItsFootprint() {
    LevelLayout layout = layoutWithEdges();
    DungeonNode candidate = leaf(40, 0);
    layout.addNode(candidate);
    layout.addTunnel(new DungeonTunnel(new Coord(0, Y, 0), new Coord(40, Y, 0)));
    // another branch runs north-south straight through the candidate
    layout.addTunnel(new DungeonTunnel(new Coord(40, Y, -30), new Coord(40, Y, 30)));

    assertThat(layout.getBestFit(study)).isNull();
  }

  @Test
  public void getBestFit_study_skipsBlockedLeafForAClearOne() {
    LevelLayout layout = layoutWithEdges();
    DungeonNode blocked = leaf(40, 0);
    DungeonNode clear = leaf(100, 100);
    layout.addNode(blocked);
    layout.addNode(clear);
    layout.addTunnel(new DungeonTunnel(new Coord(0, Y, 0), new Coord(40, Y, 0)));
    layout.addTunnel(new DungeonTunnel(new Coord(40, Y, -30), new Coord(40, Y, 30)));
    layout.addTunnel(new DungeonTunnel(new Coord(100, Y, 0), new Coord(100, Y, 100)));

    assertThat(layout.getBestFit(study)).isSameAs(clear);
  }
}
