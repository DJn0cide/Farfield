# Files
| File | What it does |
|---|---|
| `core/.../FarTile.java` | 64 x 64 columns as runs (bottom, top, block) with palettes for blocks and biome tints. `Builder`: columns in rising order, runs from below; joins what continues, throws on overlap |
| `core/.../FarView.java` | which tiles surround a point: nested squares, each centred on a multiple of two of its tiles so it fits the next grid exactly. Nearest first |
| `core/.../TileCodec.java` | tile to bytes and back: like with like, height differences, deflate. A damaged tile gives `IllegalArgumentException`, never anything else (tested) |
| `mod/.../Farfield.java` | entry point; only the capture tool so far |
| `mod/.../Capture.java` | debug: whole views as files (`-Pcapture`), with each block's map colour, tint and light |
| `spike/` | drawing tests, `docs/drawing-test.md` |

Gotcha: Geoforge's `LodColumns` may start a building or tree inside the ground; clip every run to the end of the one before.
