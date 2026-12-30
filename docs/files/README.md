# Files
| File | What it does |
|---|---|
| `core/.../FarTile.java` | 64 x 64 columns as runs (bottom, top, block) with palettes for blocks and biome tints. `Builder`: columns in rising order, runs from below; joins what continues, throws on overlap |
| `core/.../FarView.java` | which tiles surround a point: nested squares, each centred on a multiple of two of its tiles so it fits the next grid exactly. Nearest first |
| `core/.../TileCodec.java` | tile to bytes and back, fast, for guessed tiles in memory and captures: like with like, height differences, deflate. A damaged tile gives `IllegalArgumentException`, never anything else (tested) |
| `core/.../api/FarWorld.java` | what a renderer sees: planet radius, floor, latitude (for the sun's and stars' paths), `plant` and `seasons` (how plants turn, from Geoforge's `GeoClimate`), `request(quick, full, built, ready)`; a tile comes as ROUGH, LAND (no structures yet) or DONE, `done(place)` says that a LAND tile lacks nothing; NEWER replaces what was handed over, for places the renderer still `wants`; `threads(n)`: how many may work, 0 = as many as suit the processor. Halcyon keeps a copy: change both |
| `mod/.../FarService.java` | the wanted tiles and up to 6 threads of the lowest priority (up to 8 if the renderer asks; those above `limit` sleep). Structures are a list of their own behind all land; one thread always stays free of them, and a new request stops them between two structures. No locks: a thread of that priority may be put aside while holding one |
| `mod/.../Land.java`, `GeoLand.java`, `NoiseLand.java`, `NoiseField.java`, `Trees.java`, `NoiseCheck.java` | where land comes from, Geoforge or any world's own noise: `docs/any-world.md` |
| `mod/.../TileMaker.java` | one tile from Geoforge's `LodColumns`; `makeRough` takes a sample every 8 blocks or more and copies it wide |
| `mod/.../TileMaker.makeCaves`, `CaveCheck.java` | tiles of the big caverns, and their check (`-Pcaves="x,z;x,z"`): `docs/caves.md` |
| `mod/.../HeightCheck.java` | debug (`-Pheights="x,z;x,z"`): tiles against the chunks the game generates there |
| `mod/.../Farfield.java` | entry point: a service and real chunks for every world of the game, after Geoforge's own start listeners (phase `farfield:late`), or structures would be missing |
| `mod/.../Capture.java` | debug: whole views as files (`-Pcapture`, `-Pfast` without structures, `-Prough`, `-Pjfr=<file>`), with each block's map colour, tint and light |
| `core/.../RealCodec.java`, `BitCoder.java` | a real tile as few bytes as possible, for the disk: `docs/store.md` |
| `core/.../RealTile.java`, `RealStore.java`, `TileFile.java`, `mod/.../ChunkReader.java`, `RealLand.java`, `SavedChunks.java`, `Guesses.java` | real chunks and builds: `docs/real-chunks.md` |
| `core/.../Daylight.java`, `mod/.../Ahead.java`, `PrivateChunks.java`, `PrivateThread.java`, `AheadCheck.java` | real land made in spare time: `docs/ahead.md` |
| `mod/.../RealCheck.java` | debug (`-Preal="x,z"`): columns against the chunks, a tower over a restart, size and time |
| `spike/` | drawing tests, `docs/drawing-test.md` |

Test servers of the three projects have ports of their own (Farfield 25601, Geoforge 25602), but only one Minecraft may run at a time (CLAUDE.md).

Block numbers in `.view` files change with every start of the game (some mods' states): never compare two files byte by byte.

Gotcha: Geoforge's `LodColumns` may start a building or tree inside the ground; clip every run to the end of the one before.

## Heights against real chunks (T1, 64 x 64 columns a place)
Within one block: 98 to 100 % at 30000,31000, -45440,45792, -26752,52608 and 9000,-7000; 92 % at 3872,-1720; 90 % at 29712,29560 (steep sea floor); 76 % at 0,0, where 563 columns are
7 to 27 blocks higher in the chunks (probably a structure, which T1 leaves out; not looked at). Full detail samples every second block, so steep ground differs more. Water levels never differed.
