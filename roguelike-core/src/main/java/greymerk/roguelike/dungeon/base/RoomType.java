package greymerk.roguelike.dungeon.base;


import com.google.common.collect.Lists;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.stream.Collectors;

import greymerk.roguelike.dungeon.rooms.Frequency;
import greymerk.roguelike.dungeon.rooms.RoomSetting;
import lombok.Getter;

@Getter
public enum RoomType {

  AETHER_PORTAL(false, false),
  ASTRAL_OBSERVATORY(false, false),
  ATUM_PORTAL(false, false),
  AURORIAN_PORTAL(false, false),
  AVIDYA(false, false),
  BEDROOM(false, true),
  BENEATH_PORTAL(false, false),
  BLAZE(true, false),
  BOTANIA_GROVE(false, false),
  BRICK(true, false),
  BTEAM(false, true),
  BUNKER(true, false),
  CAKE(true, true),
  CORNER(false, false),
  CREEPER(true, false),
  CRYPT(true, false),
  CULT_BOSS(false, false),
  DARKHALL(true, false),
  EMBER_SMELTERY(false, false),
  ENCHANT(false, true),
  ENDER(true, false),
  ENIKO(false, false),
  FIRE(true, false),
  FIREWORK(false, true),
  FOUNTAIN(true, false),
  LAB(true, false),
  LIBRARY(false, false),
  LINKER(false, false),
  LINKERTOP(false, false),
  MESS(true, false),
  MUSIC(true, false),
  NETHER(true, false),
  NETHERFORT(true, false),
  NETHER_PORTAL(true, false),
  OBSIDIAN(true, false),
  OSSUARY(true, false),
  PIT(true, false),
  PLATFORMS(true, false),
  PLATFORMS_2(true, false),
  PRISON(true, false),
  PYRAMIDCORNER(true, false),
  PYRAMIDSPAWNER(false, false),
  PYRAMIDTOMB(true, false),
  REWARD(false, false),
  SMALL_LIQUID_PIT(true, false),
  SLIME(true, false),
  SMITH(false, true),
  SPIDER(true, false),
  STORAGE(true, false),
  STUDY(false, true),
  TREETHO(false, false),
  TWILIGHT_PORTAL(false, false),
  WAYSTONE(false, false),
  WITCH_ALTAR(false, false)
  ;

  private final boolean isIntersection;
  private final boolean isSecret;

  RoomType(
      boolean isIntersection,
      boolean isSecret
  ) {
    this.isIntersection = isIntersection;
    this.isSecret = isSecret;
  }

  public static RoomType fromString(String string) {
    return valueOf(string.toUpperCase());
  }

  public RoomSetting newRandomRoomSetting(int weight) {
    return new RoomSetting(
        this,
        null,
        Frequency.RANDOM,
        weight,
        1,
        Lists.newArrayList(0, 1, 2, 3, 4),
        Optional.empty()
    );
  }

  public RoomSetting newSingleRoomSetting() {
    return new RoomSetting(
        this,
        null,
        Frequency.SINGLE,
        1,
        1,
        Lists.newArrayList(0, 1, 2, 3, 4),
        Optional.empty());
  }

  public boolean prefersMultipleEntrances() {
    return this == PLATFORMS || this == PLATFORMS_2;
  }

  public boolean requiresSingleEntrance() {
    return this == STUDY || this == SMITH;
  }

  /** Rooms that should sit in the far half of the level, away from the entrance. */
  public boolean prefersFarFromEntrance() {
    return this == STUDY
        || this == ASTRAL_OBSERVATORY
        || this == BOTANIA_GROVE
        || this == WITCH_ALTAR
        || this == EMBER_SMELTERY;
  }

  /** Rooms with wall-mounted features that need solid ground behind at least two walls. */
  public boolean prefersCleanSides() {
    return this == MESS;
  }

  /** Rooms the player must get through; they try to sit on the route to the far rooms. */
  public boolean isObstacle() {
    return this == PLATFORMS || this == PLATFORMS_2 || this == PIT || this == SMALL_LIQUID_PIT;
  }

  /** Lower places first, so later rooms can be positioned relative to earlier ones. */
  public int placementPriority() {
    if (this == REWARD) {
      return 0;
    }
    if (this == CULT_BOSS) {
      return 1;
    }
    if (this == WAYSTONE) {
      return 2;
    }
    if (prefersFarFromEntrance()) {
      return 3;
    }
    if (isObstacle()) {
      return 4;
    }
    return 5;
  }

  public static RoomType getRandomIntersection(Random random) {
    List<RoomType> intersections = getIntersections();
    return intersections.get(random.nextInt(intersections.size()));
  }

  public static List<RoomType> getSecrets() {
    return Arrays.stream(values())
        .filter(RoomType::isSecret)
        .toList();
  }

  public static List<RoomType> getIntersections() {
    return Arrays.stream(values())
        .filter(RoomType::isIntersection)
        .toList();
  }

  public static RoomType getRandomSecret(Random random) {
    List<RoomType> secrets = getSecrets();
    return secrets.get(random.nextInt(secrets.size()));
  }

}
