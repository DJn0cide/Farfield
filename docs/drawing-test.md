# How far terrain is drawn: the test (2026-12-23)
Two ways on the same captured views, outside the game: Radeon RX 9070 XT, 1707 x 960 (1440p with FSR Quality), four directions each, median of 40. "Near" pixels (land within 192 blocks) are
left out, as in the game. Both ways hit the same thing in all but 0.001% of pixels.

| Full detail to 512 blocks | Columns | Triangles |
|---|---|---|
| Video memory | **85 to 88 MB** | 1462 to 1691 MB |
| Standing: first hit + sun (worst direction) | 0.45 ms | 0.11 ms |
| 60 blocks up | 0.62 ms | 0.20 ms |
| 300 blocks above the ground, all pixels far | **1.10 ms** | 0.41 ms |
| the same with one bounce | 2.15 ms | 0.74 ms |
| Changing a tile | write some 50 KB | rebuild its structure |

With full detail to 256 blocks: 24 to 25 MB and 0.91 ms against 446 to 540 MB and 0.38 ms.

**Chosen: columns.** Goal was 1.5 ms and 500 MB. Triangles are 2.5 to 4 times faster but miss the memory goal by three times at full detail, and only just meet it (or miss it) at half. Columns cost memory
so little that more detail is possible; the planet's curve is free (rays bend instead of tiles).
Bounce rays nearly double the cost of a full screen: T3 decides whether far land needs them.

## How the columns are walked (`spike/src/main/resources/far.comp`)
- Every level is a square of tiles. A tile: 4096 columns in Morton order, each pointing at its runs (4 bytes each: top and colour; air is a run too), and the highest block of 1, 2, 4 .. 32 columns.
  Above that one number a tile and one for 2 x 2 tiles.
- A ray takes the largest cell whose highest block it stays above, goes one size down when it does not, one up when it leaves the parent. A falling ray jumps straight to the height it could first hit.
  About 20 steps a ray, 300 at worst.
- Cells are counted in whole columns, never by nudging a position: no ray can get stuck.
- Where a finer square lies inside a coarse one, the coarse cells hold the finer one's highest block, so rays may skip over it.
- Layers no neighbour leaves open are not sent (40% of the runs).

## Learned
- A ray that falls where no tile is loaded must stop at the world's floor; searching every column there cost 5 ms.
- Reading a missing tile's number as an index loses the card: a lost card made the test hang, not fail. Never wait for a query without a limit.
- Not tested: NVIDIA, older Radeon cards; cost next to the rest of a frame.

## Shadows only near? (2026-12-23)
Beyond a quarter of the reach (16,384 blocks) lie 0 to 0.02 % of the pixels from the ground to 300 blocks up, 0.1 to 0.45 % at 700, 1.7 to 2.3 % at 1500: the planet's curve hides the rest.
Leaving out the sun rays there saves 0 to 0.02 ms, with a low sun too.
