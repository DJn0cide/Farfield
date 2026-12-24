# Code map

## `/`

### `build.gradle`
Build file: build.gradle.

## `core/`

### `core/build.gradle`
Build file: core/build.gradle.

## `core/src/main/java/com/farfield/api/`

### `core/src/main/java/com/farfield/api/FarWorld.java`
What a renderer sees of Farfield: planet radius, floor, request for tiles and the callback they arrive through.
<!-- auto -->
- L12 interface `FarWorld` — The far terrain of the Overworld being played, for whoever draws it.
- L21 `planetRadius()` — The planet's radius in blocks: at a distance d the land lies d * d / (2 * radius) lower.
- L24 `latitude(z)` — Degrees north of the equator at a block's z.
- L27 `floor()` — World height of the lowest block.
- L30 interface `Ready` — Takes what is finished, on a worker thread.
- L43 `request(quick, full, built, ready)` — Makes tiles: first a rough version of every place in quick (a few milliseconds each), then the land of thos...
- L46 `threads(count)` — How many threads make tiles, from now on; 0: as many as suit the processor.
- L48 `current()`
- L51 `set(world)` — Farfield's side.
- L53 class `Current`
- L55 `Current()`
<!-- /auto -->

## `core/src/main/java/com/farfield/core/`

### `core/src/main/java/com/farfield/core/FarTile.java`
One tile: 64 x 64 columns of runs, palettes, builder.
<!-- auto -->
- L10 class `FarTile` — 64 x 64 columns of the land, each a list of runs (bottom, top, block) from below to above; air is left out.
- L25 `FarTile(level, x, z, start, bottom, top, bloc...)`
- L33 `plain(level)` — The level of the land it lies at.
- L35 `step()`
- L36 `blockX()`
- L37 `blockZ()`
- L38 `runs()`
- L41 class `Builder` — Collects columns in order.
- L48 `begin()`
- L57 `run(c, from, to, state)` — Adds to a column; columns in rising order, runs from below to above.
- L71 `tints(c, grass, foliage, water)`
- L73 `build(level, x, z)`
- L84 class `Index` — Small list of distinct values; the one asked for last is found at once.
- L89 `Index(width)`
- L90 `clear()`
- L92 `of(a, b, c)`
- L101 `is(i, a, b, c)`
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

### `core/src/main/java/com/farfield/core/RealStore.java`
The real land of a world on disk at every level, what was used last in memory; `put` takes new columns and brings the coarser levels up to date.
<!-- auto -->
- L18 class `RealStore` — The real land of a world on disk, at every level: 32 x 32 tiles a file, "level.x.z.far".
- L20 class `Entry`
- L33 `RealStore(dir, levels, toDisk, fromDisk)` — @param toDisk the lasting number of a block, from its number in this run of the game; fromDisk: back
- L45 `get(level, x, z)` — Null when nothing real is known there.
- L74 `put(now)` — Takes new columns of full detail and brings every coarser level up to date.
- L103 `keep(p, t, changed)`
- L115 `write(p, e)`
- L123 `flush(most)` — Writes a part of what changed, so nobody waits long for the store.
- L132 `file(p, make)`
- L145 `bytes()` — What lies on disk, in bytes.
- L151 `close()`
<!-- /auto -->

### `core/src/main/java/com/farfield/core/RealTile.java`
A tile that knows which columns are real; laid over a guessed one, updated column by column, made coarser with builds first.
<!-- auto -->
- L7 class `RealTile` — Columns read from real chunks: a tile that knows which of its columns are real, laid over a guessed one (#o...
- L18 `RealTile(tile, have, built)`
- L20 `has(c)`
- L21 `built(c)`
- L23 `count()`
- L24 `whole()`
- L27 class `Builder` — Collects columns in order; those left out are not real.
- L32 `begin()`
- L35 `copy(c, of, from)` — Column c of this tile is column from of that one.
- L37 `copy(c, of, from, share)`
- L43 `mark(c, share)` — After its runs and tints were given to #runs: column c is real.
- L44 `runs()`
- L45 `build(level, x, z)`
- L48 `column(b, c, t, from)`
- L55 `over(guess, b)` — The guessed tile with every real column in place of its own.
- L62 `update(old, now, b)` — One with some columns taken from a newer tile of the same place; the others stay.
- L79 `coarser(parts, level, x, z, b)` — The tile one level coarser.
- L100 `top(t, c)`
- L102 `same(o)`
- L109 `sameColumn(c, o)` — Do both have the same land in column c?
<!-- /auto -->

### `core/src/main/java/com/farfield/core/TileCodec.java`
Tile to bytes and back, safe against damage.
<!-- auto -->
- L12 class `TileCodec` — A tile as bytes: like things together and heights as differences from the column before, then deflated.
- L15 `TileCodec()`
- L17 `encode(t)`
- L24 `encode(t, names)` — @param names the number under which a block is kept: the game's own change with its mods
- L32 `write(o, t, names)`
- L50 `pack(raw)`
- L63 `decode(bytes)` — Throws IllegalArgumentException for anything that is not a tile of this version.
- L68 `decodeReal(bytes, blocks)`
- L80 `read(in, blocks)`
- L103 `unpack(bytes)`
- L119 `count(n, in)` — A count that the bytes left could hold: a damaged tile must not ask for all memory.
- L124 `below(v, limit)`
- L129 `number(o, v)`
- L130 `signed(o, v)`
- L131 `signed(in)`
- L132 `number(in)`
<!-- /auto -->

### `core/src/main/java/com/farfield/core/TileFile.java`
32 x 32 tiles in one file; never writes over a tile, checksum for each.
<!-- auto -->
- L15 class `TileFile` — 32 x 32 tiles in one file: a table (where, how long), then the tiles in pieces of 256 bytes.
- L23 `TileFile(path)`
- L38 `pieces(bytes)`
- L39 `index(x, z)`
- L41 `has(i)`
- L44 `read(i)` — Null when there is none, or it is damaged.
- L56 `write(i, tile)`
- L70 `read(b, from)`
- L71 `write(b, to)`
- L72 `sum(b)`
- L74 `bytes()`
- L75 `close()`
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

### `core/src/test/java/com/farfield/core/RealStoreTest.java`
Tests of real tiles and their store: restart, towers from afar, damage.
<!-- auto -->
- L13 class `RealStoreTest`
- L18 `chunk(tx, tz, cx, cz, ground, tower)` — One chunk of a tile: ground at a height, and if tower > 0 a tower of 5 x 5 on its middle.
- L32 `top(t, c)`
- L33 `highest(t)`
- L34 `open()`
- L36 `aTowerIsThereAfterARestartAndFromAfar()`
- L55 `aTileWithGapsCanBeReadAgain()` — The builder had a tile of many tints before: what is left of it must not get into a tile with gaps, that on...
- L63 `aTowerTakenDownGoesAtEveryLevel()`
- L71 `onlyRealColumnsReplaceTheGuess()`
- L78 `columnsOfOtherChunksStay()`
- L88 `manyTilesManyTimes()`
- L107 `aDamagedFileLosesTilesNotTheGame()`
<!-- /auto -->

## `mod/`

### `mod/build.gradle`
Build file: mod/build.gradle.

## `mod/src/main/java/com/farfield/mod/`

### `mod/src/main/java/com/farfield/mod/BlockChanges.java`
Doorway of the mixin, safe without Geoforge.
<!-- auto -->
- L7 class `BlockChanges` — For the mixin, which may not see the rest: without Geoforge none of those classes can load.
- L10 `BlockChanges()`
- L11 `note(level, pos)`
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/Capture.java`
Debug: writes whole views to captures/.
<!-- auto -->
- L24 class `Capture` — Debug tool (-Dfarfield.capture): writes whole views as files for the drawing tests outside the game (spike/...
- L32 `Capture()`
- L34 `run(server)`
- L47 `mountain(gen)` — A valley with the highest land around it, of those within 60,000 blocks.
- L61 `sampler(gen)`
- L65 `write(gen, name, px, pz)`
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/CaveCheck.java`
Debug tool (-Pcaves): distant caves against real chunks, time a tile, what covers the rock.
<!-- auto -->
- L16 class `CaveCheck` — Debug tool (-Dfarfield.caves="x,z;x,z"): the caves far land shows against real chunks, their time, and what...
- L17 `CaveCheck()`
- L22 class `Cover` — Share of floors and roofs with each block, what gives light under a roof.
- L27 `run(server)`
- L95 `fill(caves, gen, x0, z0, step, open)`
- L103 `cover(level, Map<String, all, chunk, p, x, ...)`
- L119 `name(s)`
- L121 `shares(Map<String, m, of)`
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/ChunkReader.java`
A real chunk as columns of far land: only what shows from outside.
<!-- auto -->
- L32 class `ChunkReader` — A real chunk as columns of far land: what can be seen from outside.
- L45 class `Columns` — The chunk's columns: runs from bottom to top, three numbers each (from, to, block).
- L50 `give(c, to, b)`
- L62 class `Source` — What is needed of a chunk, from the game's memory or from its file.
- L78 `read(chunk)`
- L97 `read(in)`
- L148 `beside(c, fromEdge, by)` — Ground of the column by back; at the chunk's edge as if the slope went on.
- L152 `add(from, to, id)`
- L158 `kind(s)`
- L165 `look(s)`
- L181 `ofTheLand(s)`
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/FarService.java`
The list of wanted tiles and the low-priority threads that make them; no locks.
<!-- auto -->
- L21 class `FarService` — Far terrain of a Geoforge world run by this game: a list of wanted tiles and a few threads of the lowest pr...
- L28 record `Job` — One request; next counts through quick, then full; nextBuilt through built.
- L29 `Job(quick, full, built, ready)`
- L57 `FarService(gen)`
- L68 `planetRadius()`
- L73 `latitude(z)`
- L78 `floor()`
- L80 `request(quick, full, built, ready)`
- L86 `threads(count)`
- L91 `real(land)`
- L92 `remade()`
- L95 `changed(places)` — Real land has changed there.
- L100 `work(me)`
- L124 `laid(guess, p, b)` — With the real chunks in it.
- L129 `real(p)`
- L131 `renew(maker, b, p)`
- L147 `caves(maker, p)`
- L156 `guess(maker, p)` — With its structures.
- L165 `finished(j, p)` — Nothing more comes for this place in this request.
- L170 `land(maker, b, j, i)`
- L203 `build(maker, b, j, i)`
- L220 `failed(what, p, e)`
- L223 `close()` — Waits for the threads: the world's generator goes right after.
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/Farfield.java`
Mod entry point; inactive without Geoforge.
<!-- auto -->
- L14 class `Farfield` — Far terrain data for Geoforge worlds.
- L21 `onInitialize()`
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/Guesses.java`
Guessed tiles made before, packed in memory: real chunks are laid over them, places one returns to are there at once.
<!-- auto -->
- L13 class `Guesses` — Guessed tiles that were made before, packed (5 to 8 KB each): a tile whose real chunks change is laid out a...
- L15 record `Entry`
- L17 record `Guess` — full: the structures are in it, too.
- L22 `put(t, full)`
- L32 `full(p)` — The land that is there lacks nothing.
- L34 `get(p)`
- L40 `bytes()`
- L41 `size()`
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/HeightCheck.java`
Debug (-Pheights): far tiles against generated chunks, ground and water.
<!-- auto -->
- L14 class `HeightCheck` — Debug tool (-Dfarfield.check="x,z;x,z"): full tiles against the chunks the game generates in the same place...
- L17 `HeightCheck()`
- L19 `run(server)`
- L51 `ground(s)`
- L55 `runs(t, k)`
- L62 `near(c, x, z)` — Top of the ground, and of the water over it.
- L73 `far(t, k)`
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/RealCheck.java`
Debug (`-Preal`): real chunks through the store, a tower over a restart, chunks from their files.
<!-- auto -->
- L15 class `RealCheck` — Debug tool (-Dfarfield.real="x,z;x,z"): real chunks in and out of the store, a tower that has to outlive a ...
- L16 `RealCheck()`
- L18 `run(server)`
- L90 `list(c, k)`
- L96 class `SavedFiles`
- L99 `SavedFiles(level)`
- L100 `read(p)`
- L106 `close()`
- L109 `open(server, gen)`
- L112 `settle(land)` — Two rounds and a bit: marked, ripe, read.
- L114 `say(what, land, tx, tz)`
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/RealLand.java`
Notes loaded and changed chunks, reads them once a second on its own thread, then the chunks saved before.
<!-- auto -->
- L35 class `RealLand` — Remembers the real chunks of the Overworld for the far land.
- L54 `RealLand(level, gen, changed)`
- L77 `bytes()`
- L78 `level()`
- L80 `get(p)`
- L82 — on the server's thread
- L83 `loaded(c)` — ---- on the server's thread
- L86 `loadedBefore()` — The chunks around the spawn are there before any mod is told that the server has started.
- L94 `blockChanged(in, pos)`
- L103 — on its own
- L104 `work()` — ---- on its own
- L113 `round()`
- L122 — chunks saved before: what was built before Farfield came
- L132 `findSaved()`
- L144 `regions(level)`
- L145 `name(r)`
- L148 `saved(until)` — Reads on, the region nearest to where chunks were last loaded first.
- L188 `take(Map<Long, now)`
- L203 `put(read)`
- L212 `tile(of)`
- L219 `tile(parts, tx, tz)`
- L229 `failed(e)`
- L232 `close()` — The last changes go in, too.
- L245 class `Names` — Lasting numbers of blocks: the line of their name in a file that only grows.
- L250 `Names(file)`
- L261 `lasting(id)`
- L271 `now(n)`
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/SavedChunks.java`
Reads the finished chunks of a region file past the game.
<!-- auto -->
- L38 class `SavedChunks` — The chunks of one region file, read past the game: what was built before Farfield came, or before the store...
- L45 `SavedChunks(level, path, regionX, regionZ)`
- L56 `read(i)` — Chunk i (0 to 1023, row by row) of the region, or null.
- L93 `heights(maps, name, out)`
- L101 `close()`
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/TileMaker.java`
One far tile from Geoforge's LodColumns, full or rough.
<!-- auto -->
- L11 class `TileMaker` — Makes tiles from Geoforge's own answer to "what is at this column", without any chunk.
- L24 `segment(c, from, to, s)`
- L32 `tints(c, grass, foliage, water)`
- L34 `turn(c)`
- L35 `writeRow()`
- L47 `segment(c, from, to, s)`
- L54 `tints(c, grass, foliage, water)`
- L59 `TileMaker(gen, structures)`
- L62 `complete()` — After make: are the structures in it, too?
- L65 `make(level, x, z, wait)` — @param wait for structures nobody has built yet; else the tile comes without any of them (#complete)
- L74 `makeRough(level, x, z)` — The same tile from a quarter of the samples or fewer, for a first look at a whole view.
- L85 `makeCaves(level, x, z)` — The deep caves under the tile (level: that of the land above, narrow columns only).
- L93 `empty(level, x, z)`
<!-- /auto -->

## `mod/src/main/java/com/farfield/mod/mixin/`

### `mod/src/main/java/com/farfield/mod/mixin/ServerChunkCacheMixin.java`
Notes every block change a player could see.
<!-- auto -->
- L16 class `ServerChunkCacheMixin` — Every change a player could see comes by here, on the server's thread.
- L20 `farfield$note(pos, ci)`
<!-- /auto -->

## `mod/src/main/resources/`

### `mod/src/main/resources/fabric.mod.json`
Mod description.

### `mod/src/main/resources/farfield.mixins.json`
Mixin list.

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
- L100 `row(m, w)`
- L102 `put(p, s, c, t, image, depth, near, stats...)`
- L123 `vec(b, x, y, z)`
- L124 `vec4(b, x, y, z, w)`
- L126 `save(rgb, to)`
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
