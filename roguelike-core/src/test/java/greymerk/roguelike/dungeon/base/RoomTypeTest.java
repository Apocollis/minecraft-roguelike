package greymerk.roguelike.dungeon.base;

import org.junit.Test;

import static org.assertj.core.api.Assertions.assertThat;

public class RoomTypeTest {

  @Test
  public void studyAndSmithRequireASingleEntrance() {
    assertThat(RoomType.STUDY.requiresSingleEntrance()).isTrue();
    assertThat(RoomType.SMITH.requiresSingleEntrance()).isTrue();
  }

  @Test
  public void otherRoomsDoNot() {
    assertThat(RoomType.CORNER.requiresSingleEntrance()).isFalse();
    assertThat(RoomType.EMBER_SMELTERY.requiresSingleEntrance()).isFalse();
  }
}
