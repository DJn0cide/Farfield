# Files
| File | What it does |
|---|---|
| `core/.../FarTile.java` | 64 x 64 columns as runs (bottom, top, block) with palettes for blocks and biome tints. `Builder`: columns in rising order, runs from below; joins what continues, throws on overlap |
| `core/.../FarView.java` | which tiles surround a point: nested squares, each centred on a multiple of two of its tiles so it fits the next grid exactly. Nearest first |
| `core/.../TileCodec.java` | tile to bytes and back: like with like, height differences, deflate. A damaged tile gives `IllegalArgumentException`, never anything else (tested) |
| `core/.../api/FarWorld.java` | what a renderer sees: planet radius, floor, `request(quick, full, ready)`. Halcyon keeps a copy: change both |
| `mod/.../FarService.java` | the wanted tiles and up to 6 threads of the lowest priority. No locks: a thread of that priority may be put aside while holding one |
| `mod/.../TileMaker.java` | one tile from Geoforge's `LodColumns`; `makeRough` takes a sample every 8 blocks or more and copies it wide |
| `mod/.../HeightCheck.java` | debug (`-Pcheck="x,z;x,z"`): tiles against the chunks the game generates there |
| `mod/.../Farfield.java` | entry point: starts and stops the service with the world |
| `mod/.../Capture.java` | debug: whole views as files (`-Pcapture`, `-Pfast` without structures, `-Prough`, `-Pjfr=<file>`), with each block's map colour, tint and light |
| `spike/` | drawing tests, `docs/drawing-test.md` |

Gotcha: Geoforge's `LodColumns` may start a building or tree inside the ground; clip every run to the end of the one before.

## Heights against real chunks (T1, 64 x 64 columns a place)
Within one block: 98 to 100 % at 30000,31000, -45440,45792, -26752,52608 and 9000,-7000; 92 % at 3872,-1720; 90 % at 29712,29560 (steep sea floor); 76 % at 0,0, where 563 columns are
7 to 27 blocks higher in the chunks (probably a structure, which T1 leaves out; not looked at). Full detail samples every second block, so steep ground differs more. Water levels never differed.
