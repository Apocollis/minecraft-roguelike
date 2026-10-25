package greymerk.roguelike.util;

import java.util.Random;

public record WeightedChoice<T>(T item, int weight) implements IWeighted<T> {

  public WeightedChoice(T item, int weight) {
    this.item = item;
    this.weight = weight;
  }

  @Override
  public int getWeight() {
    return weight;
  }

  @Override
  public T get(Random rand) {
    return item;
  }
}
