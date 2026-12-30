# Real land made ahead

Goal (user, 2026-12-29): far land comes first rough, then full, then with structures; when the game has time to spare, Farfield makes the *real* chunks around the
player and shows those. Nothing of it is saved as chunks.

## How it works
| Part | What it does |
|---|---|
| `mod/PrivateChunks` | Runs the game's own steps (structure starts, references, biomes, terrain, surface, carvers, features) on chunks of its own: 16 x 16 at a time (4 x 4 fine tiles), with the margin each step looks into. They never enter the level, so nothing is saved, ticked, lit or sent |
| `core/Daylight` | Daylight for those chunks (the reader fills what no daylight reaches): straight down, then spreading |
| `mod/RealLand` | Gets the columns the way it gets those of a region file: `RealStore`, then `changed` |
| `mod/Ahead` | Whether there is time to spare, and which place is next: the nearest to the player that is not real yet |

Margins: features on the 16 x 16 and one chunk around (trees reach over), terrain to carvers one more, biomes one more, structure starts 8 more.

## Rules
- **The world must not notice.** `WorldGenRegion.setBlock` tells the level about beds, bells and other points of interest, which are saved: the private region does not.
  Geoforge's notes per chunk place (`TreeMask`, `SnowModel`) are dropped after decoration: a private chunk has notes of its own, or it would take them from a chunk the game is at.
- **Mods ask the real world**, not the region they are given (Villages & Pillages: is there a village where this tree goes?). That would load real chunks and wait for the server's thread, for
  ever if that one waits too (it hung the first check for 37 minutes). On a `PrivateThread` the level's `getChunk` gives the private chunk (`ServerChunkCacheMixin`).
- **A real chunk wins.** What the game loaded or saved is never replaced by a private one: only columns that are not real are filled.
- **Only with time to spare:** every tile of the view is done, the server's ticks are short, and no chunk was loaded for a moment.
- What was made ahead is kept in the store like any real land, so it is made once.
- **Setting** (Halcyon, Far land page, "Real far land"; `FarWorld.ahead`): Off, When idle (only the second half of the next rule), Always (the default).

- One thread at lowest priority while the player moves about, a quarter of the processor's threads (at most 4) once they have stood still for 15 seconds. Above 70 % load of the whole
  processor nothing new is begun. What is begun waits when the game gets busy; it is not thrown away.
- A square in which one of the pack's features fails stays guessed land; after 50 such squares it stops.

## Checking
`./gradlew :mod:runServer -Pworld=<new name> -Pahead="a:20000,-8000;d@nether:900,900"` (`AheadCheck`): makes each square twice on its own, says whether any file of the world changed, then has the
game make the same chunks and compares the columns. Take places where no chunk was ever made.

## Steps
1. Geoforge: notes of their own for private chunks. 2. `Daylight` with tests. 3. `PrivateChunks`, server check: against chunks the game made at the same place; region files untouched.
4. `Ahead`: when, where. 5. Game: view standing still, flight, tick time, frame time. 6. Docs, setting question.
