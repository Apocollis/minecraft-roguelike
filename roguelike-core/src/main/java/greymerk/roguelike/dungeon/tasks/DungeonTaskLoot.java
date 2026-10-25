package greymerk.roguelike.dungeon.tasks;

import java.util.ArrayList;
import java.util.List;

import greymerk.roguelike.dungeon.Dungeon;
import greymerk.roguelike.dungeon.settings.DungeonSettings;
import greymerk.roguelike.treasure.TreasureManager;
import greymerk.roguelike.treasure.loot.ChestType;
import greymerk.roguelike.treasure.loot.books.BookStatistics;
import greymerk.roguelike.treasure.loot.rule.LootRule;
import greymerk.roguelike.util.WeightedChoice;
import greymerk.roguelike.worldgen.WorldEditor;

import static greymerk.roguelike.treasure.TreasureManager.ofType;

public class DungeonTaskLoot implements IDungeonTask {

  private static final int LOOT_RULE_BATCH_SIZE = 5;

  @Override
  public void execute(WorldEditor editor, Dungeon dungeon, DungeonSettings settings) {
    steps(editor, dungeon, settings).forEach(Runnable::run);
  }

  @Override
  public List<Runnable> steps(WorldEditor editor, Dungeon dungeon, DungeonSettings settings) {
    List<Runnable> steps = new ArrayList<>();
    TreasureManager treasureManager = editor.getTreasureManager();

    List<LootRule> rules = settings.getLootRules().getRules();
    for (int i = 0; i < rules.size(); i += LOOT_RULE_BATCH_SIZE) {
      int start = i;
      int end = Math.min(i + LOOT_RULE_BATCH_SIZE, rules.size());
      List<LootRule> batch = rules.subList(start, end);
      steps.add(() -> {
        for (LootRule rule : batch) {
          try {
            rule.process(treasureManager);
          } catch (Exception e) {
            e.printStackTrace();
          }
        }
      });
    }

    settings.getLootTables().forEach(table ->
        steps.add(() -> table.process(treasureManager))
    );

    steps.add(() ->
        treasureManager.addItem(ofType(ChestType.STARTER), new WeightedChoice<>(new BookStatistics(editor).asStack(), 0), 1)
    );

    return steps;
  }
}
