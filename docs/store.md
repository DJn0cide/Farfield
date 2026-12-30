# How real land lies on disk

Goal (user, 2026-12-30): the stored far land as small as possible. It is about a sixth of what it was.

## What is kept
- **Levels 0, 2, 4 and 5.** A coarser column is one of the four finer ones (`RealTile.coarser`), so a level follows from the one below. All eight levels were 40 to 50 % on top of the finest; these four are 9 %.
  Asking for level 1 or 3 reads four tiles, 6 or 7 up to sixteen small ones. `RealStore.put` compares with what the level was made of before, so a change is told as if all were kept.
- **Nothing that is hidden on every side** (`RealTile.plain`): of the four real blocks under a top, those with solid blocks on all sides, above and below become what the second block from the top is. Specks of ore and
  granite under a meadow were a quarter of all bytes. At a tile's edge, and where a neighbour is not real, all stays. Halcyon leaves out the same layers when it lays a tile out. On coarser levels
  a steep side may show dirt where the third or fourth block was something else. Water and plants hide nothing.

## `RealCodec`, `BitCoder`
Column after column from below to above, one yes-or-no question after the other. Four contexts a question (the same place in the columns west and north, their corners, the block below ...) each remember what the answer
was before; weights that learn mix them; an arithmetic coder spends the fewest bits on what was expected. One path for both ways, so packing and unpacking cannot drift apart. Whole numbers and `StrictMath` tables only.
- Change anything in either, even a constant: raise `RealStore.FORMAT`. The world's store is then thrown away and read anew from the region files; land made ahead is made again.
- Tried: four tiles packed together 5 % smaller, sixteen 7.5 % (every change would write all of them); more contexts 1 to 3 %; memory of 2^15 places 5 % larger, 2^17 (now) 2 % smaller than 2^16.

## `TileFile`
`x.z.far`: a table of 1093 places (3 bytes where, 3 bytes how long), then tiles in pieces of 16 bytes, each with a checksum. A new tile goes to a free place before the table changes. On closing, a file with
more than 64 KB and a sixteenth of holes is written anew beside the old one, which it then replaces.

## Numbers (2026-12-30, 7800X3D, one thread)
| Store | before | now |
|---|---|---|
| a played world's overworld, 15,035 fine tiles | 185.6 MB | 32.4 MB |
| its Nether, 335 | 20.5 MB | 4.3 MB |
| the bench world's overworld, 6,913 | 114.2 MB | 20.7 MB |

Packing or unpacking a tile: 2.2 to 2.5 ms in the overworld, 9 to 10 in the Nether (before 0.2 and 0.6; a guessed tile takes about 6). Level 1: 8 ms.
Before: every level, deflate at its fastest, files with 256-byte pieces and up to 9 % holes and tables.
