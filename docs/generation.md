# Dungeon generation

## Spawn modes

`enableClassicRoguelikeGeneration` (default **false**):

- **Grid (default):** one candidate chunk per grid cell. Cell size is `gridMaxChunkDistance` (Devbox **48**). Offset within the cell is random in `[0, max-min)` using `gridMinChunkDistance` (Devbox **32**) and `gridSeedOffset`. Formula lives in `Dungeon.isGridSpawnHit`.
- **Classic:** old frequency/chance scatter. `/locate RoguelikeDungeon` is not implemented for this mode.

Do **not** port Tweaks’ `isDungeonChunk` mixin. It **replaces** the whole method and fights this grid.

## Pipeline

Populate (or `/roguelike dungeon`) creates a `DungeonBuildJob` and **queues** it (`WorldEditor1_12.enqueueDungeonBuild`). The command reports queued, not finished.

`DungeonGenerationScheduler` runs jobs on world tick END. The budget is **per server tick, shared by every world** (`BuildPacer` → `TickBudget`):

- **Behind** (no sleep before this server tick, idle < 1 ms, measured by `BuildPacer`): no new build steps; deferred light keeps draining (2 ms). Applies only in Chunk Steward backoff: an overspend tick still spends the overspend slice. Steward has no per-tick signal for this, so `BuildPacer` keeps its own tick timing; every lag judgement comes from Steward.
- **Budget**: `clamp(idle + last tick's build work − 5, 3, 15)` ms, shared across worlds. Light drain takes 2–8 ms of it, or whatever an overspend or full-TPS slice has left.
- **Chunk Steward** (mod id `chunksteward`, a required dependency since 3.0.0; called directly through `StewardPacing`): while a dungeon is queued the build **overspends** `stewardOverspendSliceMs` (default 42) every server tick, including catch-up ticks and while player chunks generate. That slice is shared by prepare, placement, and light drain. A hitch, including a stretch of ~85–95 ms ticks on a busy server, is expected. Overspend yields only after measured TPS stays under `stewardFreezeTps` (default 10) for `stewardFreezeSeconds` (default 10) of server ticks, or after five ticks whose dungeon spend exceeded `stewardMaxTickWorkMs` (default 200). That backoff uses the older headroom rules: full TPS (measured TPS at least 19.5, or load factor at least 0.9) spends `clamp(headroom, 8, 40)` ms; below that the slice is the time left in the tick, and the build pauses when the load factor is under `stewardMinLoadFactor` (0.5), or player chunks are generating, or under 3 ms remain. A paused backoff tick gets a 2 ms slice, or 0 when the load factor is 0. A backoff catch-up tick stays at budget 0. Overspend returns after measured TPS stays at or above `stewardResumeTps` (default 15) for `stewardResumeSeconds` (default 5) of server ticks. The first world with a job decides the mode for the whole server tick.
- **Heavy chunk step** (load or populate, `PREPARE_CHUNKS` only): one per server tick on every budget that is not overspend or a full-TPS slice, including unlimited. An overspend tick, and a full-TPS tick that is not behind, runs another while the slice still shrinks. In backoff, `stewardMaxIntervalTicks` (default 20) forces one after that many ticks of waiting, even on a paused or catch-up tick. The wait is one counter for the server, so a second dungeon still in prepare does not get its own turn while the first is taking the heavy steps.
- A job with no step for `stewardMaxIntervalTicks` ticks runs one anyway (not during `PREPARE_CHUNKS`). One step (a large room) can still overrun.

Tasks split into steps; a `DungeonStep` can add follow-ups that run right after it (foundation columns per layer, one step per lintel) and a label for the slow-step log (`Slow dungeon step …ms`). Unfinished jobs are dropped on world unload.

`PREPARE_CHUNKS` (`ChunkPreparePolicy`): footprint = inner chunks (layout boxes, tower) plus a one-chunk margin. Loads and populates interleave. Every footprint chunk (including the margin rim) and any chunk within one chunk of the footprint that is already `LOADED_UNPOPULATED` is populated once its +X, +Z and +XZ neighbours are loaded, and held until the build releases its chunks. Each ready chunk is attempted at most once per tick so a deferred populate cannot spin the server. The nearest chunk to a player, or to the dungeon if no player is in the world, is chosen first. Suppressed populates outside the set (`MixinChunkPopulateGate` during `loadSuppressed`) run after the footprint's own loads and populates. Chunk Steward must list `roguelike` in `populate.ticketExemptMods` (default), or footprint populates can be deferred past the build; startup warns if not. An older lazychunks jar is checked the same way when that mod is loaded instead.

On **job complete** (`DungeonBuildJob.complete`):

1. Post generation events / bounding boxes.
2. `dungeon.registerStructureBoxes()` → `WorldEditor.registerDungeonStructure` (tower + per-level layout AABBs).
3. Stay queued in the light-drain phase until deferred light is done, send the changed chunks once more, then release the footprint tickets.

Tick-sliced gen **never calls** `Dungeon.generate()` as a single return. Anything hooked on `generate()` RETURN (Tweaks `MixinDungeon`) will not see finished dungeons.

## Levels

- `NUM_LAYERS = 10`, `VERTICAL_SPACING = 10`.
- Level 0 near `TOPLEVEL` (50); deeper levels step down by spacing.
- Stairwells between floors: `LinkerRoom` (see [themes.md](themes.md) for bars).

### Level count (settings JSON)

A dungeon has 1 to 10 levels (default **10**). Precedence:

1. `"numLevels": 3`, or the integer form `"levels": 3`, in the setting's own file. Outside 1–10 is a parse error.
2. The length of the setting's own `numRooms` list: `"numRooms": [15, 20, 25]` gives 3 levels. More than 10 entries is a parse error; `[]` changes nothing.
3. The inherited count, whether the parent set it with `numLevels` or `numRooms`. When several parents set it, the last one in `inherit` wins.
4. 10.

A child that inherits a layout with a short `numRooms` list (for example `[8, 8, 8, 8, 8]`) gets that shorter depth. Set `"numLevels": 10` on the child to get full depth back.

Only 10-level dungeons get `BottomLevelSupports`. A pit room never digs below the dungeon's bottom level.

## Foundations (Arcana)

`FoundationSupport` / `BottomLevelSupports` (after-task, 10-level dungeons only):

- Probe min Y is **−64**, not `BOTTOM_OF_WORLD_HEIGHT` (5).
- Floor search is **below `levelY` only** (`levelY-1` down to `levelY - VERTICAL_SPACING`).
- Lanterns: `rustic:iron_lantern`.
- No leaves on supports.

## Performance notes

- Bulk `chunk.setBlockState` for **every state without a tile entity that is not a liquid**. Tile entities and liquids stay on `world.setBlockState(…, 2)`. No neighbour updates are added (flag 2 sends none); adjacent observers are pulsed as flag 2 does.
- Light: every position whose light opacity or value changed is queued (deduplicated) and drained with `world.checkLight` within the tick budget. Skips are logged as missing-chunk (a footprint bug) or height skips.
- Chunk packets go only to players watching the chunk (`PlayerChunkMapEntry.sendToPlayer`, so Depths Update's below-zero sections reach the client), at most every 20 ticks per chunk, plus a final send after the drain.
- Settings JSON is parsed once and cached; `/roguelike settings reload` and `/roguelike config reload` clear it.
- Loaded-chunk checks peek `ChunkProviderServer.loadedChunks` (`id2ChunkMap` in the old snapshot mappings); `getLoadedChunk` cancels pending unloads and must not be used for polling.

## Vanilla structure avoidance

Before placing a dungeon, `Dungeon.canGenerateDungeonHere` / `isTooCloseToStructures` asks `WorldEditor1_12.findNearestStructure`, which scans the chunks within the configured distance with each structure generator's `canSpawnStructureAtCoords` (`VanillaStructureScanner`), not vanilla's unbounded `getNearestStructurePos`.

| Config | Default in code | Typical Devbox |
|--------|-----------------|----------------|
| `spawnMinimumDistanceFromVanillaStructures` | 50 | **200** |
| `spawnMinimumDistanceFromVillages` | **75** | **75** |
| `vanillaStructuresToCheckMinimumDistanceFrom` | Stronghold, Mansion, Monument, Village, Mineshaft, Temple | same list (Mineshaft was missing in an older Devbox cfg and was restored) |

`VILLAGE` uses the village distance; everything else on the list uses the vanilla-structures distance. Distance `<= 0` skips that check.

Villages rarely generate underground loot, so a shorter village pad is intentional. Temples, mineshafts, and strongholds stay farther.

## Room placement distance (ENHANCED layouts)

A room entry in the dungeon settings can carry an optional `distance` saying where in the level it should sit. It is parsed into `RoomSetting.getDistance()` and used only by the ENHANCED layout placer (`layout/enhanced/EnhancedPlacer`); CLASSIC and MST ignore it.

```json
{ "type": "STUDY",    "frequency": "single", "distance": "far" }
{ "type": "WAYSTONE", "distance": { "min": 0.0, "max": 0.35 } }
{ "type": "LAB",      "distance": 0.5 }
```

Distance is the straight-line distance from the entrance room divided by the level's `range`: 0 is the entrance, 1 is the edge. Accepted values:

| Value | Meaning |
|-------|---------|
| `"near"`, `"middle"`, `"far"` | the inner, middle and outer third of the range |
| `"farthest"` | a goal, not a band: be the outermost room of the level |
| a number 0 to 1 | around that fraction (plus or minus 0.1) |
| `{ "min": a, "max": b }` | an explicit band, `0 <= a <= b <= 1` |

If no spot in the band can be found, the room takes the legal spot nearest the band rather than being dropped. Without `distance`, built-in defaults apply: waystone in the inner half, Study / Astral Observatory / Botania Grove / Witch Altar / Ember Smeltery in the outer half. The treasure room (`REWARD`) is placed last and pushed outward, preceded by up to two obstacle rooms and the cult boss room, so the boss sits on the hop before the treasure and the obstacles lie on the route. An invalid value fails the settings load with a message naming the room.

## ENHANCED layouts

**Default and opt-in:** CLASSIC is the default layout type. ENHANCED is an alternate: set `"type": "enhanced"` on a level in a layout file (for example `{"level": [0, 1, 2], "type": "enhanced"}`) to use it. MST is selected the same way with `"type": "mst"`. If ENHANCED cannot place a `single` room, the treasure room or the boss, that level is built as CLASSIC and a warning is logged.

Set a level's layout `type` to `"enhanced"` (in a `layout` settings file, next to `"classic"` and `"mst"`) to have the level built rooms first: the room batch is drawn, each room is placed with its real footprint, and hallways (straight, or with one bend) are added to join them. CLASSIC and MST levels are unchanged.

- **Roles:** the treasure room is the outermost room, with the cult boss on the hop before it and obstacles on the way; the waystone sits in the inner half; far-preferring rooms (Study, Astral Observatory, Botania Grove, Witch Altar, Ember Smeltery) in the outer half. Single-entrance rooms prefer outer forks and dead ends.
- **Solid sides:** other hallways stay at least 14 blocks from a Mess Hall's centre, so its fireplace and supply walls are never backed by a hallway.
- **Loops:** about one extra hallway per 7 rooms joins rooms that are already connected. Loops never involve obstacles, anything behind an obstacle, the treasure or boss rooms, or single-entrance rooms, so they cannot be used to walk around an obstacle.
- **Size:** CLASSIC lets a level run about half again past `range`; ENHANCED uses 1.5 times `range` as its hard limit.
- **Fallback:** if the treasure room, the cult boss or any `single` room cannot be placed, the level is built as CLASSIC instead and a warning is logged.

### ENHANCED: exit, hallway length and loops

- **Exit room:** placed last, as a dead end on the outermost room that can take it (the treasure and boss rooms included, the entrance excluded). It sits at the far end of the level, as CLASSIC's end node does.
- **Hallway length:** the empty gap between rooms is `4 + scatter/6` blocks plus up to `scatter/4` more, so hallways run about 8 to 15 blocks wall to wall on the 10-level config (a bend adds a second leg).
- **Loops:** about one per 4 rooms, nearest pairs first, at most 50 blocks centre to centre (75 with a bend). A loop may end at an obstacle room (a second way to it) but never joins a room behind one to a room in front of it.
