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
- L59 `ahead(when)`
- L62 `caves()` — The caves of FarTile#CAVES are there.
- L65 `of(dimension)` — @param dimension its id, as "minecraft:overworld"; null when there is no far land there
- L68 `set(dimension, world)` — Farfield's side; null takes it away.
- L70 class `Worlds`
- L72 `Worlds()`
<!-- /auto -->

## `core/src/main/java/com/farfield/core/`

### `core/src/main/java/com/farfield/core/BitCoder.java`
Arithmetic coder whose odds come from several contexts mixed by weights that learn; the same path packs and unpacks. A change needs a new `RealStore.FORMAT`.
<!-- auto -->
- L10 class `BitCoder` — Packs yes and no by how likely each was: several memories ("contexts") say what followed when things looked...
- L32 `begin()`
- L39 `write()`
- L41 `read(from)`
- L50 `next()`
- L55 `done()`
- L56 `out(24)`
- L60 `out(b)`
- L65 — what the next bits look like
- L66 `hash(a, b, c, d)` — ---- what the next bits look like
- L67 `hash(a, b, c, d, e)`
- L70 `context(kind, sub, a, b, c, d)` — @param kind of question, 0 to 15; sub: 0 to 15, picks the weights
- L75 `context(kind, sub, a, b)`
- L80 `spread(h, which)`
- L83 `bit(node, b)` — @param node which of the bits that make up one answer
- L106 `learn(odds, i, b)`
- L112 `code(p, b)`
- L124 — numbers
- L126 `plain(bits, v)` — ---- numbers So many bits as they are.
- L133 `name(bits, v)` — 0 to 2^bits - 1, no order between them.
- L140 `number(from, v)` — 0 and up, small ones likely: counted one by one to 12, then by their length.
- L150 `signed(v)`
<!-- /auto -->

### `core/src/main/java/com/farfield/core/Daylight.java`
Daylight of chunks nobody lit: straight down, then spreading, a square of chunks at once (`docs/ahead.md`).
<!-- auto -->
- L7 class `Daylight` — Daylight in a square of chunks that never were in a world: 15 straight down to the first block that takes s...
- L9 interface `Blocks` — How much light each block of a section takes, y z x; null: it is all air.
- L18 `Daylight(wide, sections, tops, blocks)` — tops: by column of the whole square (z, x), the highest block counted from the lowest section, -1 for none.
- L58 `sides(x, y, z, l)`
- L65 `section(x, y, z)`
- L66 `in(x, y, z)`
- L68 `taken(x, y, z)`
- L73 `at(x, y, z)`
- L80 `reach(x, y, z, l)` — Light l stands beside this place.
- L100 `nibbles(cx, cz, section)` — A section's light as the game keeps it, two places a byte; null: the same everywhere in it, see #even.
- L108 `even(cx, cz, section)` — 15 or 0 where a section is all open or all dark, else -1.
<!-- /auto -->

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

### `core/src/main/java/com/farfield/core/RealCodec.java`
A real tile in as few bytes as possible, column by column, told by the columns west and north (`docs/store.md`).
<!-- auto -->
- L10 class `RealCodec` — A real tile as bytes, for the disk: about a quarter of what deflate makes of it.
- L26 `encode(t, names)` — @param names the number under which a block is kept: the game's own change with its mods
- L28 `decode(bytes, level, x, z, blocks)` — Throws IllegalArgumentException for anything that is not such a tile.
- L30 `RealCodec()`
- L32 `RealCodec(t)` — Has the tile's own arrays, so it is not one that unpacks.
- L37 `bits(n)`
- L39 `pack(t, number)`
- L53 `unpack(bytes, level, x, z, blocks)`
- L66 `head(kept, wide, tints)`
- L80 `has(i)`
- L82 `body(whole, anyBuilt, tints)`
- L107 `tint(i, w, n, tints)`
- L117 `built(i, w, n)`
- L127 `from(column)`
- L128 `to(column)`
- L129 `block(i, end)`
- L132 `at(column, y)` — What a column has at height y: its block, -1 for air, -2 above it.
- L141 `column(i, w, n, corner, other)`
- L170 `room(r)`
- L177 `height(y)`
- L178 `side(at)`
- L180 `open(i, end, y)` — Blocks of air up to the run, at most 12; 13: there is none.
- L181 `up(y, we, ne)`
- L186 `kind(r, k, y, gap, wk, nk, a, b, nw, nx, high)`
- L202 `ground(i, w, n, corner, other, r)` — The first run's top follows the slope.
- L215 `thick(r, k, y, gap, id, wt, nt, we, ne, high)`
<!-- /auto -->

### `core/src/main/java/com/farfield/core/RealStore.java`
The real land of a world on disk (levels 0, 2, 4, 5; the others are made when asked for), what was used last in memory; `put` takes new columns and brings the coarser levels up to date.
<!-- auto -->
- L21 class `RealStore` — The real land of a world on disk: a file "x.z.far" for every 32 x 32 of the finest tiles.
- L25 class `Entry`
- L43 `RealStore(dir, levels, toDisk, fromDisk, solid)` — @param toDisk the lasting number of a block, from its number in this run of the game; fromDisk: back @param...
- L55 `key(x, z)`
- L58 `get(level, x, z)` — Null when nothing real is known there.
- L90 `finer(p)`
- L96 `ofFiner(parts, p)`
- L103 `put(now)` — Takes new columns of full detail and brings every coarser level up to date.
- L142 `keep(p, t, changed)`
- L154 `write(p, e)`
- L158 `write(p, e, packed)`
- L165 `flush(most)` — Writes a part of what changed.
- L166 record `Work`
- L186 `file(p, make)`
- L200 `unpacked()` — Tiles read from disk, and what unpacking one took, in ms.
- L201 `unpackMs()`
- L204 `bytes()` — What lies on disk, in bytes.
- L210 `close()`
<!-- /auto -->

### `core/src/main/java/com/farfield/core/RealTile.java`
A tile that knows which columns are real; laid over a guessed one, updated column by column, made coarser with builds first.
<!-- auto -->
- L9 class `RealTile` — Columns read from real chunks: a tile that knows which of its columns are real, laid over a guessed one (#o...
- L20 `RealTile(tile, have, built)`
- L22 `has(c)`
- L23 `built(c)`
- L25 `count()`
- L26 `whole()`
- L29 class `Builder` — Collects columns in order; those left out are not real.
- L34 `begin()`
- L37 `copy(c, of, from)` — Column c of this tile is column from of that one.
- L39 `copy(c, of, from, share)`
- L45 `mark(c, share)` — After its runs and tints were given to #runs: column c is real.
- L46 `runs()`
- L47 `build(level, x, z)`
- L50 `column(b, c, t, from)`
- L59 `over(guess, b)` — The guessed tile with every real column in place of its own.
- L66 `update(old, now, b)` — One with some columns taken from a newer tile of the same place; the others stay.
- L83 `plain(solid, b)` — The same to look at, but simpler: blocks near the top of the ground that others hide on every side become w...
- L112 `hides(hides, c, y)`
- L125 `coarser(parts, level, x, z, b)` — The tile one level coarser.
- L146 `top(t, c)`
- L148 `same(o)`
- L155 `sameColumn(c, o)` — Do both have the same land in column c?
<!-- /auto -->

### `core/src/main/java/com/farfield/core/TileCodec.java`
Tile to bytes and back, safe against damage.
<!-- auto -->
- L11 class `TileCodec` — A tile as bytes: like things together and heights as differences from the column before, then deflated.
- L14 `TileCodec()`
- L16 `encode(t)`
- L22 `write(o, t)`
- L40 `pack(raw)`
- L53 `decode(bytes)` — Throws IllegalArgumentException for anything that is not a tile of this version.
- L58 `read(in)`
- L81 `unpack(bytes)`
- L97 `count(n, in)` — A count that the bytes left could hold: a damaged tile must not ask for all memory.
- L102 `below(v, limit)`
- L107 `number(o, v)`
- L108 `signed(o, v)`
- L109 `signed(in)`
- L110 `number(in)`
<!-- /auto -->

### `core/src/main/java/com/farfield/core/TileFile.java`
32 x 32 fine tiles and the coarser ones over them in one file; never writes over a tile, checksum for each, written anew without holes on closing.
<!-- auto -->
- L17 class `TileFile` — The tiles of 32 x 32 of the finest ones, and the coarser ones over them that are kept: a table (where, how ...
- L31 `keeps(level)`
- L33 `region(level, v)` — The file a tile lies in, x or z.
- L34 `index(level, x, z)`
- L39 `TileFile(path)`
- L55 `open()`
- L56 `three(t)`
- L57 `three(t, v)`
- L58 `pieces(bytes)`
- L60 `has(i)`
- L63 `read(i)` — Null when there is none, or it is damaged.
- L75 `write(i, tile)`
- L93 `tighten()` — Without holes, as another file that then takes this one's place.
- L104 `read(b, from)`
- L105 `write(b, to)`
- L106 `sum(b)`
- L108 `close()`
<!-- /auto -->

## `core/src/test/java/com/farfield/core/`

### `core/src/test/java/com/farfield/core/DaylightTest.java`
Daylight against a plain brute-force version, under roofs, through leaves and water.
<!-- auto -->
- L8 class `DaylightTest`
- L12 `i(x, y, z)`
- L13 `fill(x0, x1, y0, y1, z0, z1, taken)`
- L17 `light()`
- L33 `lightGoesUnderARoofOneLessWithEveryBlock()`
- L35 `fill(16, ACROSS, 20, 21, 0, ACROSS, 15)`
- L40 `assertEquals(0, d.at(8, 9, 24)`
- L47 `leavesAndWaterTakeALittle()`
- L58 `asThePlainRuleHasIt()` — Against the plain rule, repeated until nothing changes.
<!-- /auto -->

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
- L19 `chunk(tx, tz, cx, cz, ground, tower)` — One chunk of a tile: ground at a height, and if tower > 0 a tower of 5 x 5 on its middle.
- L33 `top(t, c)`
- L34 `highest(t)`
- L35 `open()`
- L37 `aTowerIsThereAfterARestartAndFromAfar()`
- L56 `aTileWithGapsCanBeReadAgain()` — The builder had a tile of many tints before: what is left of it must not get into a tile with gaps, that on...
- L64 `aTowerTakenDownGoesAtEveryLevel()`
- L72 `onlyRealColumnsReplaceTheGuess()`
- L80 `realColumnsLieOverAnEmptyGuess()` — Where a world ends nothing is guessed: such a tile has no colours either.
- L85 `columnsOfOtherChunksStay()`
- L95 `manyTilesManyTimes()`
- L114 `aDamagedFileLosesTilesNotTheGame()`
- L133 `wild(seed, level, x, z)` — Any land: caves, overhangs, plants, gaps, water, buildings.
- L153 `whatIsPackedComesBackTheSame()`
- L163 `damagedBytesAreNoTileOrAnotherOne()`
- L174 `onlyHiddenBlocksBecomePlain()` — What can be seen from any side or from above, block by block.
- L194 `at(r, c, y)`
- L201 `levelsThatAreNotKeptAreTheSame()` — Levels that are not on disk are what they were when they were made, and a change is told at every level it ...
- L223 `holesAreClosed()` — Written over and over, a file does not grow.
<!-- /auto -->

## `mod/`

### `mod/build.gradle`
Build file: mod/build.gradle.

## `mod/src/main/java/com/farfield/mod/`

### `mod/src/main/java/com/farfield/mod/Ahead.java`
When there is time to spare, and which square of real land is made next (`docs/ahead.md`).
<!-- auto -->
- L21 class `Ahead` — Makes the real land around the player while the game has nothing better to do (docs/ahead.md): first the vi...
- L46 `Ahead(level, service, real)`
- L57 `load()`
- L62 `calm(me)` — One thread as long as the game has time to spare (not with AHEAD_IDLE), all of them when the player has sto...
- L68 `player()`
- L78 `work(me)`
- L108 `key(x, z)`
- L111 `next()` — The nearest square that is not whole and nobody is at.
- L132 `pause(ms)`
- L138 `close()` — Before the world goes.
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/AheadCheck.java`
Debug (`-Pahead`): land made apart from the world against the game's own chunks; did the world notice?
<!-- auto -->
- L22 class `AheadCheck` — -Dfarfield.ahead="name:x,z;name:x,z": makes the square there on its own (PrivateChunks), looks whether the ...
- L25 `run(server)`
- L36 `check(server, level, site, cx, cz)`
- L104 `name(id)`
- L106 `equal(a, b, c)`
- L111 `files(level)` — What the world has on disk of its chunks, points of interest and beings.
- L120 `AheadCheck()`
<!-- /auto -->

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
- L168 `dark(in, x, z, top)` — The column without a thought of light, into #down.
- L189 `beside(c, fromEdge, by)` — Ground of the column by back; at the chunk's edge as if the slope went on.
- L194 `cut(y)` — Takes away what lies below y.
- L199 `add(from, to, id)`
- L209 `kind(s)` — The game's table of all blocks is far larger than the processor's cache: the few blocks of a chunk are reme...
- L217 `kindAnew(s)`
- L225 `solid(state)` — Can nobody look through it, as far land is drawn?
- L230 `look(s)`
- L247 `plant(s)`
- L253 `ofTheLand(s)`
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
- L100 `ahead(when)`
- L102 `wake()`
- L104 `real(land)`
- L105 `remade()`
- L108 `idle()` — Somebody looks at this world, and everything they asked for is there.
- L114 `changed(places)` — Real land has changed there.
- L119 `work(me)`
- L143 `laid(guess, p, b)` — With the real chunks in it.
- L148 `real(p)`
- L150 `renew(maker, b, p)`
- L166 `caves(maker, p)`
- L175 `guess(maker, p)` — With its structures.
- L184 `finished(j, p)` — Nothing more comes for this place in this request.
- L189 `make(maker, b, j, i)`
- L223 `build(maker, b, j, i)`
- L239 `failed(what, p, e)`
- L242 `close()` — Waits for the threads: the world's generator goes right after.
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/Farfield.java`
Mod entry point; inactive without Geoforge.
<!-- auto -->
- L19 class `Farfield` — Far terrain data for every world of a game run on this machine: Geoforge planets, the game's own Overworld,...
- L28 `onInitialize()`
- L41 `land(level)`
- L46 `open(level)`
- L64 `close(server)`
- L76 class `Checks` — Debug tools for Geoforge's land: a class of its own, or the game would look for Geoforge's classes without it.
- L77 `register(late)`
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
- L24 `worldgen()` — Asked while running: written plainly, Java copies the number into this class, and a newer Geoforge would go...
- L27 `maker()`
- L30 `apart(steps)` — Runs the generator's steps on chunks of our own without touching what it notes for the game's.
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

### `mod/src/main/java/com/farfield/mod/PrivateChunks.java`
The game's own generation steps on 16 x 16 chunks that never enter the world.
<!-- auto -->
- L41 class `PrivateChunks` — Real chunks for far land that never enter the world: the game's own steps up to the plants and structures, ...
- L54 `PrivateChunks(level)`
- L62 class `Holder` — A chunk that is always as far as the step before left it.
- L64 `Holder(chunk)`
- L65 `getChunkIfPresentUnchecked(s)`
- L66 `getChunkIfPresent(s)`
- L67 `getLatestChunk()`
- L68 `getPersistedStatus()`
- L69 `getLatestStatus()`
- L70 `getTicketLevel()`
- L71 `getQueueLevel()`
- L75 class `Region` — The game's own region tells the level of every block (beds and bells are noted down and saved) and throws i...
- L76 `Region(level, around, step, of)`
- L78 `isOldChunkAround(p, r)`
- L80 `destroyBlock(p, drops, by, left)`
- L84 `setBlock(p, s, flags, left)`
- L102 `make(cx, cz, stop)` — On a PrivateThread only.
- L111 `steps(cx, cz, stop)`
- L153 `of(l)`
- L155 `chunk(x, z)`
- L161 interface `Step`
- L163 `inside(x, z, around)`
- L167 — as the reader wants them
- L168 `read()` — ---- as the reader wants them
- L199 `taken(s)`
- L213 `taken(b)`
<!-- /auto -->

### `mod/src/main/java/com/farfield/mod/PrivateThread.java`
The thread for that: a mod that asks the real world for a chunk there gets the private one.
<!-- auto -->
- L10 class `PrivateThread` — The thread PrivateChunks works on.
- L13 `PrivateThread(work, name)`
- L16 `makes(level)` — Is this thread making chunks of that level right now?
- L21 `chunk(x, z)` — A chunk farther out than the private ones is an error: the square stays guessed land.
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
- L87 `quietSince()` — When the last chunk was loaded; the future as long as there are saved ones to read: they count more than an...
- L91 `ahead(tx, tz, chunks)` — A square of 4 x 4 tiles made apart from the world (Ahead.java), its chunks row by row.
- L92 record `Made`
- L96 `takeMade()` — Only where nothing is known: what the game itself made or somebody built stays.
- L116 `loadedBefore()` — The chunks around the spawn are there before any mod is told that the server has started.
- L124 `blockChanged(in, pos)`
- L133 — on its own
- L134 `work()` — ---- on its own
- L145 `round()`
- L154 — chunks saved before: what was built before Farfield came
- L164 `findSaved()`
- L176 `regions(level)`
- L177 `name(r)`
- L180 `saved(until)` — Reads on, the region nearest to where chunks were last loaded first.
- L220 `take(Map<Long, now)`
- L235 `put(read)`
- L244 `tile(of)`
- L251 `tile(parts, tx, tz)`
- L261 `failed(e)`
- L264 `close()` — The last changes go in, too.
- L277 class `Names` — Lasting numbers of blocks: the line of their name in a file that only grows.
- L282 `Names(file)`
- L293 `lasting(id)`
- L303 `now(n)`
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
- L37 `id(s)`
- L44 `turn(c)`
- L45 `writeRow()`
- L57 `segment(c, from, to, s)`
- L64 `tints(c, grass, foliage, water)`
- L69 `TileMaker(gen, structures)`
- L72 `complete()` — After make: are the structures in it, too?
- L75 `make(level, x, z, wait)` — @param wait for structures nobody has built yet; else the tile comes without any of them (#complete)
- L84 `makeRough(level, x, z)` — The same tile from a quarter of the samples or fewer, for a first look at a whole view.
- L95 `makeCaves(level, x, z)` — The deep caves under the tile (level: that of the land above, narrow columns only).
- L103 `structures(level, x, z, stop)`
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
- L20 class `ServerChunkCacheMixin` — Every change a player could see comes by here, on the server's thread; and who makes chunks apart from the ...
- L24 `farfield$note(pos, ci)`
- L27 `farfield$private(x, z, status, load, cir)`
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
