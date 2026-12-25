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
- L12 interface `FarWorld` — The far terrain of one of the worlds (dimensions) being played, for whoever draws it.
- L21 `planetRadius()` — The planet's radius in blocks: at a distance d the land lies d * d / (2 * radius) lower.
- L24 `latitude(z)` — Degrees north of the equator at a block's z.
- L30 `seasons(x0, z0, step, across, y0, yStep, high...)` — What the season does to the colour of plants at across x across x high points, x first, then z, then the he...
- L33 `plant(blockState)` — How a block takes the season's colour: 0 not at all, 1 autumn, 2 evergreen, 3 grass; its autumn colour (0xR...
- L36 `floor()` — World height of the lowest block.
- L39 interface `Ready` — Takes what is finished, on a worker thread.
- L52 `request(quick, full, built, ready)` — Makes tiles: first a rough version of every place in quick (a few milliseconds each), then the land of thos...
- L55 `threads(count)` — How many threads make tiles, from now on; 0: as many as suit the processor.
- L58 `caves()` — The caves of FarTile#CAVES are there.
- L61 `of(dimension)` — @param dimension its id, as "minecraft:overworld"; null when there is no far land there
- L64 `set(dimension, world)` — Farfield's side; null takes it away.
- L66 class `Worlds`
- L68 `Worlds()`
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
- L40 `empty(level, x, z)`
- L43 class `Builder` — Collects columns in order.
- L50 `begin()`
- L59 `run(c, from, to, state)` — Adds to a column; columns in rising order, runs from below to above.
- L73 `tints(c, grass, foliage, water)`
- L75 `build(level, x, z)`
- L86 class `Index` — Small list of distinct values; the one asked for last is found at once.
- L91 `Index(width)`
- L92 `clear()`
- L94 `of(a, b, c)`
- L103 `is(i, a, b, c)`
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
- L57 `over(guess, b)` — The guessed tile with every real column in place of its own.
- L64 `update(old, now, b)` — One with some columns taken from a newer tile of the same place; the others stay.
- L81 `coarser(parts, level, x, z, b)` — The tile one level coarser.
- L102 `top(t, c)`
- L104 `same(o)`
- L111 `sameColumn(c, o)` — Do both have the same land in column c?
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
- L79 `realColumnsLieOverAnEmptyGuess()` — Where a world ends nothing is guessed: such a tile has no colours either.
- L84 `columnsOfOtherChunksStay()`
- L94 `manyTilesManyTimes()`
- L113 `aDamagedFileLosesTilesNotTheGame()`
<!-- /auto -->

## `mod/`

### `mod/build.gradle`
Build file: mod/build.gradle.

## `mod/src/main/java/com/farfield/mod/`

### `mod/src/main/java/com/farfield/mod/BlockChanges.java`
Doorway of the mixin, safe without Geoforge.
<!-- auto -->
- L7 class `BlockChanges` — For the mixin, which may not see the rest.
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
- L49 `ChunkReader(level)`
- L55 class `Columns` — The chunk's columns: runs from bottom to top, three numbers each (from, to, block).
- L60 `give(c, to, b)`
- L72 class `Source` — What is needed of a chunk, from the game's memory or from its file.
- L88 `read(chunk)`
- L107 `read(in)`
- L164 `dark(in, x, z, top)` — The column without a thought of light, into #down.
- L184 `beside(c, fromEdge, by)` — Ground of the column by back; at the chunk's edge as if the slope went on.
- L189 `cut(y)` — Takes away what lies below y.
- L194 `add(from, to, id)`
- L200 `kind(s)`
- L207 `look(s)`
- L223 `ofTheLand(s)`
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/FarService.java`
The list of wanted tiles and the low-priority threads that make them; no locks.
<!-- auto -->
- L19 class `FarService` — Far terrain of one world (dimension) run by this game: a list of wanted tiles and a few threads of the lowe...
- L26 record `Job` — One request; next counts through quick, then full; nextBuilt through built.
- L27 `Job(quick, full, built, ready)`
- L58 `FarService(land)`
- L61 `start()` — With the first request: most worlds of a game are never looked at.
- L72 `planetRadius()`
- L73 `latitude(z)`
- L74 `floor()`
- L75 `caves()`
- L76 `plant(blockState)`
- L77 `seasons(x0, z0, step, across, y0, yStep, high...)`
- L81 `request(quick, full, built, ready)`
- L93 `threads(count)`
- L98 `wake()`
- L100 `real(land)`
- L101 `remade()`
- L104 `changed(places)` — Real land has changed there.
- L109 `work(me)`
- L133 `laid(guess, p, b)` — With the real chunks in it.
- L138 `real(p)`
- L140 `renew(maker, b, p)`
- L156 `caves(maker, p)`
- L165 `guess(maker, p)` — With its structures.
- L174 `finished(j, p)` — Nothing more comes for this place in this request.
- L179 `make(maker, b, j, i)`
- L213 `build(maker, b, j, i)`
- L229 `failed(what, p, e)`
- L232 `close()` — Waits for the threads: the world's generator goes right after.
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/Farfield.java`
Mod entry point; inactive without Geoforge.
<!-- auto -->
- L19 class `Farfield` — Far terrain data for every world of a game run on this machine: Geoforge planets, the game's own Overworld,...
- L27 `onInitialize()`
- L39 `land(level)`
- L44 `open(level)`
- L61 `close(server)`
- L71 class `Checks` — Debug tools for Geoforge's land: a class of its own, or the game would look for Geoforge's classes without it.
- L72 `register(late)`
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/GeoLand.java`
Land of a Geoforge planet; the only class besides its checks that touches Geoforge.
<!-- auto -->
- L10 record `GeoLand` — A Geoforge planet.
- L11 `of(level)`
- L13 `radius()`
- L14 `latitude(z)`
- L15 `floor()`
- L16 `caves()`
- L17 `plant(blockState)`
- L18 `seasons(x0, z0, step, across, y0, yStep, high...)`
- L21 `about()`
- L22 `maker()`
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

### `mod/src/main/java/com/farfield/mod/Land.java`
What a world must answer about its land, and the maker of tiles (one per thread).
<!-- auto -->
- L8 interface `Land` — Where guessed land comes from: Geoforge's planet (GeoLand) or any world the game makes from noise or layers...
- L10 `radius()` — In blocks; so large that it is flat for a world that is no planet.
- L11 `latitude(z)`
- L12 `floor()`
- L14 `caves()` — Does it know the big caves deep under the land?
- L16 `seasons(x0, z0, step, across, y0, yStep, high...)` — As in com.farfield.api.FarWorld#seasons.
- L17 `plant(blockState)`
- L19 `about()` — Real chunks are kept as long as this stays the same.
- L21 `maker()` — One per thread.
- L23 interface `Maker`
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/NoiseCheck.java`
Dev check `-Dfarfield.noise`: tiles against generated chunks, and the cost of a tile per level.
<!-- auto -->
- L12 class `NoiseCheck` — Debug tool (-Dfarfield.noise="x,z;x,z"): tiles of every world that is not Geoforge's against the chunks the...
- L13 `NoiseCheck()`
- L15 `run(server)`
- L67 class `HeightLook` — As HeightCheck looks at a column, without Geoforge.
- L70 `ground(s)`
- L73 `near(c, x, z)`
- L81 `far(t, k)`
- L88 `runs(t, k)`
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/NoiseField.java`
Is there ground at a block, by the game's own density functions with their own memories (not C2ME's).
<!-- auto -->
- L28 class `NoiseField` — Is there ground at a block?
- L30 class `Islands` — The End's islands: the game looks at 25 x 25 chunks around every column, mostly the same ones as for the co...
- L35 `Islands(in)`
- L37 `getValue(x, y)`
- L49 class `At` — Where the functions are asked.
- L51 `blockX()`
- L52 `blockY()`
- L53 `blockZ()`
- L57 class `Flat` — Remembers the last answers by block column (or by 4 x 4 blocks), for functions that do not ask for the height.
- L64 `Flat(in, coarse)`
- L66 `compute(c)`
- L79 class `Last`
- L82 `Last(in)`
- L83 `compute(c)`
- L90 class `Least` — The lesser of two.
- L92 `Least(in, other)`
- L93 `compute(c)`
- L94 `minValue()`
- L95 `maxValue()`
- L99 class `Corners` — Known at the corners of the cells, straight in between.
- L102 `Corners(in)`
- L104 `corner(i, k, j)`
- L114 `column(i, k, j, fy)`
- L119 `compute(c)`
- L134 class `Wrapped`
- L136 `Wrapped(in)`
- L137 `minValue()`
- L138 `maxValue()`
- L139 `codec()`
- L151 `NoiseField(settings, random, seed, biomes, minY,...)`
- L171 class `Seeds` — Gives the settings' functions this world's noises, as RandomState does, and puts the memories in.
- L175 `Seeds(legacy, random, seed)`
- L177 `apply(f)`
- L179 `wired(f)`
- L188 `visitNoise(h)`
- L200 `remember(f)`
- L213 `square(x, z, n, step)` — From now on columns of this square are asked for: n a side, step blocks wide, each looked at in its middle ...
- L225 `solid(x, y, z)`
- L228 `depth(x, y, z)` — The game's own measure of how deep under the land a block is: 0 at about the ground, 1 is 128 blocks.
- L230 `biome(x, y, z)`
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/NoiseLand.java`
Land of every world that is not Geoforge's: ground, water, surface blocks, snow, trees; undersides where there is no depth.
<!-- auto -->
- L39 class `NoiseLand` — Any world the game makes from noise (its own Overworld, Nether and End, and those of data packs and mods): ...
- L58 `NoiseLand(level)`
- L70 `of(level)`
- L74 `radius()`
- L75 `latitude(z)`
- L76 `floor()`
- L77 `about()`
- L81 `maker()`
- L83 `trees(b)`
- L92 class `Columns`
- L140 `beside(dx, dz)`
- L146 `complete()`
- L147 `structures(level, x, z, stop)`
- L148 `makeCaves(level, x, z)`
- L149 `make(level, x, z, wait)`
- L150 `makeRough(level, x, z)`
- L152 `make(level, x, z, step)`
- L173 — the ground's shape
- L174 `spans(x0, z0, n)` — ---- the ground's shape
- L205 `span(at, bottom, top)`
- L212 — its blocks
- L213 `run(bottom, top, block)` — ---- its blocks
- L223 `blocks(c, x, z)`
- L264 `lowest(c)`
- L273 `block(x, y, z, fromTop, fromBottom, water)`
- L279 `biome(x, y, z)`
- L286 `tint(x, y, z)`
- L292 `asked(x, z)` — Of a generator that is not known: what it says itself.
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
- L33 class `RealLand` — Remembers the real chunks of one world (dimension) for the far land.
- L52 `RealLand(level, land, changed)`
- L77 `bytes()`
- L78 `level()`
- L80 `get(p)`
- L82 — on the server's thread
- L83 `chunkLoaded(in, c)` — ---- on the server's thread
- L84 `loaded(c)`
- L87 `loadedBefore()` — The chunks around the spawn are there before any mod is told that the server has started.
- L95 `blockChanged(in, pos)`
- L104 — on its own
- L105 `work()` — ---- on its own
- L114 `round()`
- L123 — chunks saved before: what was built before Farfield came
- L133 `findSaved()`
- L145 `regions(level)`
- L146 `name(r)`
- L149 `saved(until)` — Reads on, the region nearest to where chunks were last loaded first.
- L189 `take(Map<Long, now)`
- L204 `put(read)`
- L213 `tile(of)`
- L220 `tile(parts, tx, tz)`
- L230 `failed(e)`
- L233 `close()` — The last changes go in, too.
- L246 class `Names` — Lasting numbers of blocks: the line of their name in a file that only grows.
- L251 `Names(file)`
- L262 `lasting(id)`
- L272 `now(n)`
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
- L93 `structures(level, x, z, stop)`
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/Trees.java`
Trees of a biome read from its features, scattered by a hash.
<!-- auto -->
- L25 class `Trees` — Trees for land nobody has generated: as many as the biome would get and of the same kinds, but not at the s...
- L27 record `Kind` — Heights above the ground: the trunk up to leaves, the crown from there to top, radius blocks wide on each s...
- L34 `Trees()`
- L36 `of(steps)`
- L56 `count(f, r)` — How often the game tries it in a chunk, on average.
- L66 `add(placed, share, r, deep)`
- L87 class `Column` — What stands over a column.
- L90 `at(seed, x, z, out)` — false: open sky.
- L108 `kind(p)`
- L113 `mix(h)`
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
