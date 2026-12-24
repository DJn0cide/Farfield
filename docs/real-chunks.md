# T4: real chunks and builds

Branch `far-real`, on top of the optimisation round. Goal (Geoforge's `docs/far-terrain-plan.md`): a tower survives a restart and shows from afar, no added
server tick time, at most 3 KB for a changed chunk.

## How it works
| Part | What it does |
|---|---|
| `mod/ChunkReader` | One chunk as columns of far land: only what shows from outside. Air with less than 4 of daylight is inside something and is filled; four real blocks under every top, then stone, down to where a neighbour's ground lets one look. Snow layers colour what they lie on, plants and carpets are left out, lamps stay |
| `mod/RealLand` | The server's thread notes a loaded or changed chunk in a map, nothing more. One thread of the lowest priority reads the noted chunks once a second (a round later, so their light is right) and stores them. After that it reads the world's region files, nearest first, for what was built before |
| `mod/SavedChunks` | A region file, read past the game. Only this version's finished chunks with light |
| `core/RealTile` | A tile that knows which columns are real; laid over the guessed tile column by column. Coarser ones from four finer ones |
| `core/RealStore`, `TileFile` | Every level on disk, 32 x 32 tiles a file, in the world's folder `farfield`; new tiles never overwrite old ones, every tile has a checksum |
| `FarService` | Lays real columns over every tile it hands out; a place whose chunks changed is made anew and handed over as `NEWER`, if the renderer still looks at it |

## Decisions
- **All levels are saved**, not only full detail as the first design said: a tile 32 km away stands for 1,000 fine ones, which nobody can read while a view loads.
- **Coarser columns** take one of 2 x 2 columns, near and far corner in turn, so it stays about where guessed land is looked at. Something *built* that is higher goes
  first, as long as it covers a sixteenth of the wide column: a tower stays, a flagpole goes.
- **Built** means: the top block is not one of the land's own (earth, stone, sand, trees, ice). A tower of plain stone counts as land and may thin out with distance.
- **Thrown away** when `WORLDGEN_VERSION`, the world's settings or the reader change (`about.txt`); then the region files are read again, so builds come back by themselves.
- Block numbers change with the mods: `blocks.txt` gives every block a lasting one. A block whose mod is gone becomes stone.
- Singleplayer only, like all of version 1.

## Steps
1. Store and tiles with tests. 2. Reader, thread, hooks; server check `-Preal="x,z"`: columns against the chunks, tower, restart, size, time. 3. Halcyon takes `NEWER`.
4. Game: tower scene before and after a restart, seam at the loaded chunks, flight, tick time. 5. Validation, tests, docs, merge question.

## Checked
- Server, 2026-12-24, `-Preal="3872,-1720;-16000,-12000"`: 32,768 columns, none missing, 6 with other ground (dark hollows under trees, filled on purpose); game and region files give the same;
  a tower 7 wide stays at levels 0 to 4 at least, also after the store was opened again; 1.0 KB a chunk (goal 3); 0.1 to 0.4 ms a loaded chunk, 2.8 ms a chunk from a region file, all on the thread of the lowest priority.
- **Gotcha:** `FarTile.Builder` kept the tints of the tile before for columns that got none: tiles with gaps (half of all) could not be read back and were lost at the next start. A test keeps it (`aTileWithGapsCanBeReadAgain`).
