package greymerk.roguelike.worldgen;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The chunks a dungeon build needs, split by what each must be before blocks are written.
 *
 * <ul>
 *   <li><b>Inner</b>: chunks the dungeon writes into (layout boxes, tower area).</li>
 *   <li><b>Populate set</b>: the entire footprint (inner plus the one-chunk margin around it).
 *   Every chunk in the footprint is populated and held before placement begins so no deferred
 *   populate on the margin or inner chunks can write trees, lakes, ores, or cascades over
 *   dungeon blocks.</li>
 * </ul>
 */
public final class ChunkFootprint {

  private final List<Long> all;
  private final Set<Long> inner;
  private final Set<Long> populate;

  public ChunkFootprint(Collection<Long> allChunks, Collection<Long> innerChunks) {
    Set<Long> allSet = new LinkedHashSet<>(allChunks);
    allSet.addAll(innerChunks);
    this.all = Collections.unmodifiableList(new ArrayList<>(allSet));
    this.inner = Collections.unmodifiableSet(new LinkedHashSet<>(innerChunks));
    this.populate = Collections.unmodifiableSet(populateSet(this.inner, allSet));
  }

  static Set<Long> populateSet(Set<Long> inner, Set<Long> all) {
    Set<Long> populate = new LinkedHashSet<>(inner);
    populate.addAll(all);
    return populate;
  }

  /** Every footprint chunk, inner first-seen order preserved. */
  public List<Long> getAll() {
    return all;
  }

  public Set<Long> getInner() {
    return inner;
  }

  public Set<Long> getPopulateSet() {
    return populate;
  }

  public boolean mustPopulate(long chunk) {
    return populate.contains(chunk);
  }
}
