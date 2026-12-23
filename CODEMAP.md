# Code map

## `/`

### `build.gradle`
Build file: build.gradle.

## `core/`

### `core/build.gradle`
Build file: core/build.gradle.

## `core/src/main/java/com/farfield/core/`

### `core/src/main/java/com/farfield/core/FarTile.java`
One tile: 64 x 64 columns of runs, palettes, builder.
<!-- auto -->
- L10 class `FarTile` — 64 x 64 columns of the land, each a list of runs (bottom, top, block) from below to above; air is left out.
- L25 `FarTile(level, x, z, start, bottom, top, bloc...)`
- L30 `step()`
- L31 `blockX()`
- L32 `blockZ()`
- L33 `runs()`
- L36 class `Builder` — Collects columns in order.
- L43 `begin()`
- L51 `run(c, from, to, state)` — Adds to a column; columns in rising order, runs from below to above.
- L65 `tints(c, grass, foliage, water)`
- L67 `build(level, x, z)`
- L78 class `Index` — Small list of distinct values; the one asked for last is found at once.
- L83 `Index(width)`
- L84 `clear()`
- L86 `of(a, b, c)`
- L95 `is(i, a, b, c)`
<!-- /auto -->

### `core/src/main/java/com/farfield/core/FarView.java`
Which tiles make up the land around a point (nested squares).
<!-- auto -->
- L14 record `FarView` — Which tiles make up the land around a point: squares inside each other, every one twice as wide as the one ...
- L15 record `Place`
- L22 `reach()` — Blocks from the centre to the outer edge (the centre is off by up to a tile of the last level).
- L25 `first(level, block)` — First tile of the level's square along an axis, for a viewer at that block.
- L31 `tiles(blockX, blockZ)` — All tiles, nearest level first; within a level from the middle outwards.
<!-- /auto -->

### `core/src/main/java/com/farfield/core/TileCodec.java`
Tile to bytes and back, safe against damage.
<!-- auto -->
- L11 class `TileCodec` — A tile as bytes: like things together and heights as differences from the column before, then deflated.
- L14 `TileCodec()`
- L16 `encode(t)`
- L46 `decode(bytes)` — Throws IllegalArgumentException for anything that is not a tile of this version.
- L72 `unpack(bytes)`
- L88 `count(n, in)` — A count that the bytes left could hold: a damaged tile must not ask for all memory.
- L93 `below(v, limit)`
- L98 `number(o, v)`
- L99 `signed(o, v)`
- L100 `signed(in)`
- L101 `number(in)`
<!-- /auto -->

## `core/src/test/java/com/farfield/core/`

### `core/src/test/java/com/farfield/core/FarTileTest.java`
Codec, builder, damage and view layout tests.
<!-- auto -->
- L10 class `FarTileTest`
- L11 `hills(seed)`
- L25 `same(a, b)`
- L32 `comesBackTheSame()`
- L35 `anEmptyTileToo()`
- L38 `joinsWhatContinues()`
- L47 `damageIsRefusedNotFollowed()`
- L60 `everyBlockBelongsToOneTile()`
<!-- /auto -->

## `mod/`

### `mod/build.gradle`
Build file: mod/build.gradle.

## `mod/src/main/java/com/farfield/mod/`

### `mod/src/main/java/com/farfield/mod/Capture.java`
Debug: writes whole views to captures/.
<!-- auto -->
- L25 class `Capture` — Debug tool (-Dfarfield.capture): writes whole views as files for the drawing tests outside the game (spike/...
- L28 `Capture()`
- L30 `run(server)`
- L43 `mountain(gen)` — A valley with the highest land around it, of those within 60,000 blocks.
- L57 `sampler(gen)`
- L61 `write(gen, name, px, pz)`
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/Farfield.java`
Mod entry point; inactive without Geoforge.
<!-- auto -->
- L10 class `Farfield` — Far terrain data for Geoforge worlds.
- L14 `onInitialize()`
<!-- /auto -->

## `mod/src/main/resources/`

### `mod/src/main/resources/fabric.mod.json`
Mod description.

## `spike/`

### `spike/build.gradle`
Build file: spike/build.gradle.

## `spike/src/main/java/com/farfield/spike/`

### `spike/src/main/java/com/farfield/spike/Columns.java`
Drawing test: the view as columns with highest-block levels.
<!-- auto -->
- L6 class `Columns` — The view as columns in plain buffers, with the highest block of ever larger squares above them.
- L10 `Columns(g, s)`
- L46 `spread(v)`
- L48 `bytes()`
- L49 `free(g)`
<!-- /auto -->

### `spike/src/main/java/com/farfield/spike/Gpu.java`
Drawing test: small Vulkan helper (buffers, pipelines, times).
<!-- auto -->
- L17 class `Gpu` — The little of Vulkan a drawing test needs: buffers by address, compute pipelines, one queue, times.
- L18 record `Buf`
- L30 `Gpu()`
- L77 `ok(r)`
- L83 `buffer(size, host)` — host: 0 on the card, 1 written by the processor, 2 read by it.
- L104 `free(b)`
- L110 `upload(size, fill)`
- L119 `ints(v)`
- L120 `shorts(v)`
- L122 `now(what)`
- L136 `barrier(cb)`
- L143 `pipeline(source, defines)`
- L160 `dispatch(cb, pipeline, params, w, h)`
- L169 `time(pipeline, params, w, h, runs)` — Median GPU milliseconds of one dispatch, the card kept busy between them.
- L192 `read(b, n)`
- L201 `close()`
<!-- /auto -->

### `spike/src/main/java/com/farfield/spike/Scene.java`
Drawing test: a captured view with colours; halving, trimming, meshing.
<!-- auto -->
- L17 class `Scene` — A captured view with colours instead of blocks, ready for either way of drawing.
- L20 class `Tile` — One tile: runs from the top down, air as runs of colour 0, neighbours' hidden layers left out.
- L34 `load(file, half)`
- L64 `place(l, x, z)`
- L66 `convert(f, Map<Integer, looks)`
- L94 `halve(all)` — The same land with every level starting at half the distance: four tiles become one of the next level, one ...
- L125 `trim()` — Leaves out layers no one can see: below the lowest neighbour's lowest open spot.
- L150 `highest(blockX, blockZ)`
- L158 — faces
- L160 `mesh()`
- L165 class `Mesher`
- L169 `quad(colour, side, v)`
- L176 `tile(t)`
- L186 `flat(t, under)` — Upper or lower faces: merged where height and colour are the same.
- L209 `walls(t, side)`
<!-- /auto -->

### `spike/src/main/java/com/farfield/spike/Spike.java`
Drawing test: runs, times and compares both ways.
<!-- auto -->
- L17 class `Spike` — Draws captured views both ways, times them and checks that they show the same (docs/drawing-test.md).
- L21 `main(args)`
- L93 `row(m, w)`
- L95 `put(p, s, c, t, image, depth, near, stats...)`
- L116 `vec(b, x, y, z)`
- L117 `vec4(b, x, y, z, w)`
- L119 `save(rgb, to)`
<!-- /auto -->

### `spike/src/main/java/com/farfield/spike/Triangles.java`
Drawing test: the view as compacted tracing structures.
<!-- auto -->
- L17 class `Triangles` — The view as compacted tracing structures, one a tile, under one top level.
- L23 `Triangles(g, s)`
- L41 `batch(g, s, from, to, quads, address)`
- L126 `create(d, buffer, offset, size, type)`
- L134 `top(g, s, address)`
- L168 `bytes()`
- L169 `free(g)`
<!-- /auto -->

## `spike/src/main/resources/`

### `spike/src/main/resources/far.comp`
Drawing test shader: column walk and ray query behind the same shading.
<!-- auto -->
- L31 push constants
- L36 `morton(c)`
- L43 `leaf(tile, code, y0, y1, entered, y, side,...)`
- L66 `march(o, d, t, tmax, h)`
- L151 `march(o, d, t, tmax, h)`
- L160 `blocked(o, d)`
- L172 `main()`
<!-- /auto -->
