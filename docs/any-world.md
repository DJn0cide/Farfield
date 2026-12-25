# Far land in any world

Branch `any-world` *(user, 2026-12-24: "make sure farfield works with vanilla worlds, the nether and the end")*. Every world (dimension) of a game on this machine has
far land of its own: Geoforge's planet, the game's Overworld, Nether and End, data packs' and mods' worlds. Geoforge may be missing altogether.

## How it works
| Part | What it does |
|---|---|
| `Land` | what a world must answer: planet radius, latitude, floor, caves or not, seasons or not, and a `Maker` of tiles per thread. `GeoLand` (Geoforge, touched only if it is there), `NoiseLand` (all others) |
| `NoiseField` | is there ground at a block? The settings' own density functions, given the world's noises as `RandomState` does it, worked out at the corners of the noise cells and straight in between: what a chunk gets before caves are carved |
| `NoiseLand` | columns from above: solid stretches, water or lava below sea level, blocks from the world's own surface rules, snow and ice by the biome's warmth, trees |
| `Trees` | reads from a biome's features how many trees of which kinds a chunk gets, and scatters as many. Not at the places the game will choose |
| `FarWorld.of("minecraft:the_nether")` | one `FarService` per world, threads only once somebody asks; whoever is asked last makes the others stop |
| `RealLand` | one per world: the Overworld in `<world>/farfield`, others in `farfield/<namespace>/<name>` |
| `ChunkReader.dark` | worlds without daylight: everything within 4 blocks of air stays, the inside becomes the world's own rock |

## Decisions
- **Worlds with depth** (the router's `depth` is not the same everywhere: Overworlds) are looked at from above down to the first thick ground. **Others** (Nether, End, floating islands)
  are looked at whole, undersides too.
- **Under a ceiling** land ends at level 4 (8 km): nobody sees farther.
- **No bend** where there is no sky: `planetRadius` is 1e9. A world with a sky and no planet is bent like Halcyon's default planet (398,000 blocks), latitude 40.
- Left out until somebody was there: caves and ravines, structures, End pillars, chorus, glowstone. Superflat worlds and unknown generators answer with `getBaseColumn`.

## Gotchas
- C2ME replaces `RandomState`'s functions with compiled ones that accept no other caches than its own: start from the settings' router, never from `RandomState.router()`.
- Fabric's End biomes hang their seed on the world's own `Climate.Sampler`: a new one is refused. Only `MultiNoiseBiomeSource` gets ours.
- A `min` whose first side is air skips the other: caves cost more than all the rest.
- The End's island function looks at 625 places and is asked anew at every height by the game's router: remembered by column, a full tile takes 180 ms instead of 1,160.
  Neighbouring columns look at mostly the same places, so their noise is remembered, too (`Islands`, 64 rows of 512, one per thread).
- The router's `HolderHolder`s are only names: unwrapped while the functions are copied, as the game's `NoiseChunk` does.

## Measured (Ryzen 7 7800X3D, one tile of 64 x 64 columns, rough / full, without Geoforge and its pack)
Overworld 4 / 48 ms next to the loaded chunks, 35 to 58 / 130 to 244 farther out; End 5 / 15 and about 45 / 180; Nether 2 / 19 to 20 / 84. A new view settles in 7 to 20 s.
2026-12-25, with Halcyon's modpack at 5000 5000, all levels together, islands and names remembered: Overworld 781 to 724 ms, Nether 194 to 184, End 1,090 to 919; every tile as before.
Against generated chunks at 5000 5000: Overworld ground exact in 4,072 of 4,096 columns (3,621 with the pack's biomes), Nether in all, 93.7 % of its filled blocks. The End there is
almost empty (77 columns), so it says little.

## Check
`-PfarfieldNoise="x:z;x:z"` in Halcyon's client (`-Dfarfield.noise`): tiles of every such world against the chunks generated there, and the cost of a tile per level. Its scenes: `vanilla`,
`van-nether`, `van-end`, `van-end-far`.
