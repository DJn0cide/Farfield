# T5: caves
Branch `far-caves`. Drawing and light: Halcyon's `docs/plans/M7/far-caves.md`.

`FarTile.CAVES` (8) + l is a level of its own under level l of the land, l = 0 to 2, on the same squares (`level & 7` gives size and place). `TileMaker.makeCaves` fills one from Geoforge's
`LodCaverns`: rock up to the top of the world with the big caverns in it, their lava lakes, and what covers floors and roofs. One stage only (DONE): no structures, no real chunks
(`RealLand` keeps only what shows from outside), kept in `Guesses` like other guessed tiles.

The shapes are the ones Geoforge carves with (`Caverns.Field`), so they meet the real ones. Checked with `-Pcaves="x,z;x,z"` (`CaveCheck`, 64 x 64 columns a place, against chunks generated there):

| Columns of | Open space the same | Gaps from 12 blocks high that are closed far off | A tile |
|---|---|---|---|
| 1 block | 97 to 99 % | under 0.3 % | 15.6 ms, 10.1 runs a column |
| 2 blocks | | 3.5 % | 14.3 ms, 8.0 |
| 4 blocks | | 14.8 % (nearly all under 16 high, left out on purpose) | 37.3 ms, 4.6 |

Moss, clay, dripstone, sculk, vines and glow berries are strewn as often as counted in real chunks (`CaveLooks`), not block by block where the real ones are.
The check also prints the highest gap of each place. It runs in a new world of its own: those places do not fit other worlds.
