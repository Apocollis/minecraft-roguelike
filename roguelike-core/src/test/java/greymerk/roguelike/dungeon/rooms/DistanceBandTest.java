package greymerk.roguelike.dungeon.rooms;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class DistanceBandTest {

  private static DistanceBand parse(String json) {
    return DistanceBand.parse(JsonParser.parseString(json));
  }

  private static RoomSetting room(String json) {
    JsonObject object = JsonParser.parseString(json).getAsJsonObject();
    return RoomSettingParser.parse(object);
  }

  @Test
  public void namedDistancesSplitTheRangeIntoThirds() {
    assertThat(parse("\"near\"").getMin()).isEqualTo(0);
    assertThat(parse("\"near\"").getMax()).isBetween(0.33, 0.34);
    assertThat(parse("\"middle\"").getMin()).isBetween(0.33, 0.34);
    assertThat(parse("\"middle\"").getMax()).isBetween(0.66, 0.67);
    assertThat(parse("\"far\"").getMin()).isBetween(0.66, 0.67);
    assertThat(parse("\"far\"").getMax()).isEqualTo(1);
  }

  @Test
  public void farthestIsAGoalNotABand() {
    assertThat(parse("\"farthest\"").isFarthest()).isTrue();
    assertThat(parse("\"FARTHEST\"").isFarthest()).isTrue();
    assertThat(parse("\"far\"").isFarthest()).isFalse();
  }

  @Test
  public void aNumberMeansAroundThatFractionOfTheRange() {
    DistanceBand band = parse("0.5");

    assertThat(band.getMin()).isBetween(0.39, 0.41);
    assertThat(band.getMax()).isBetween(0.59, 0.61);
  }

  @Test
  public void aNumberNearAnEdgeIsClampedToTheRange() {
    assertThat(parse("1.0").getMax()).isEqualTo(1);
    assertThat(parse("0").getMin()).isEqualTo(0);
  }

  @Test
  public void anObjectGivesAnExplicitBand() {
    DistanceBand band = parse("{\"min\": 0.2, \"max\": 0.4}");

    assertThat(band.getMin()).isEqualTo(0.2);
    assertThat(band.getMax()).isEqualTo(0.4);
  }

  @Test
  public void invalidValuesAreRejectedWithAnExplanation() {
    assertThatThrownBy(() -> parse("\"sideways\"")).hasMessageContaining("sideways");
    assertThatThrownBy(() -> parse("1.5")).hasMessageContaining("between 0 and 1");
    assertThatThrownBy(() -> parse("{\"min\": 0.6, \"max\": 0.2}")).hasMessageContaining("min");
    assertThatThrownBy(() -> parse("{\"min\": 0.2}")).hasMessageContaining("max");
    assertThatThrownBy(() -> parse("true")).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  public void gapIsZeroInsideTheBandAndGrowsOutsideIt() {
    DistanceBand band = DistanceBand.between(0.4, 0.6);

    assertThat(band.gapTo(0.5)).isEqualTo(0);
    assertThat(band.gapTo(0.1)).isBetween(0.29, 0.31);
    assertThat(band.gapTo(0.9)).isBetween(0.29, 0.31);
  }

  @Test
  public void roomSettingWithoutDistanceHasNone() {
    assertThat(room("{\"type\": \"BRICK\"}").getDistance()).isEmpty();
  }

  @Test
  public void roomSettingParsesItsDistance() {
    assertThat(room("{\"type\": \"STUDY\", \"distance\": \"far\"}").getDistance()).contains(DistanceBand.FAR);
  }

  @Test
  public void roomSettingNamesTheRoomWhenItsDistanceIsInvalid() {
    assertThatThrownBy(() -> room("{\"type\": \"STUDY\", \"distance\": \"sideways\"}"))
        .hasMessageContaining("STUDY")
        .hasMessageContaining("distance");
  }
}
