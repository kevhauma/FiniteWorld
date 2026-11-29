# STR-3 · Structure checks and fallback inside the island shape

**Priority:** P3 · **Area:** Structures · **Type:** Feature

## User story

As a player of a square or rectangular Finite world, I want every checklist structure under or on my island, so I don't have to leave the land to find one.

## Description

The structure fallback checks vanilla's starts inside a disc and searches outward to the radius. Make both use the
island shape, so structures in a square's corners or along a rectangle's length count and the fallback can place
there.

## Current situation (as-is)

- [StructureStarts.inside](../../../src/main/java/io/github/kevhauma/finiteworld/structure/StructureStarts.java) tests
  a chunk's middle against `radius²`; `startChunks` sizes its region scan from `radius`.
- [AnchoredStructurePlacement](../../../src/main/java/io/github/kevhauma/finiteworld/structure/AnchoredStructurePlacement.java)
  reads the radius with `FiniteRadius.of` and bounds `chunksOutward` by it.
- Strongholds have no fallback structure set (`src/main/resources/data/finiteworld/worldgen/structure_set/`); the design
  relies on vanilla's first ring (1,280–2,816 blocks) lying inside radius 3,000.
- Design doc: [Structures](../../design.md#technical-approach), decision 15, [Beyond the radius](../../design.md#beyond-the-radius) (strongholds).

## Desired result (to-be)

- `inside` asks the shape (inland distance ≥ 0 at the chunk's middle); region scans and the outward search use the
  shape's bounding half-extents.
- Strongholds still need no fallback set: every allowed shape holds the radius-3,000 circle, which holds vanilla's
  first ring.

## Acceptance criteria

- [x] Unit test: `inside` matches the old disc test for a circle, and is right at a rectangle's centre, edge and corner chunks. (`structure/StructureStartsTest`: `circleMatchesTheOldDiscTest` compares every chunk out to the radius + 2 chunks at 3,000, 4,000 and 3,500.5; on a 3,000 × 20,000 rectangle, `rectangleCentreAndLongEndAreInside` (chunk z ±1,000, past the inscribed circle), `rectangleEdgesAreAtTheirSizes` (middle 3,000 on the outline counts, 3,016 and 20,008 do not), `rectangleCornersFollowTheRoundedArc` (either side of the 800 arc, and the bounding-box corner chunk is out).)
- [x] TEST-1 finds every checklist structure, stronghold included, inside a 3,000 square and a 3,000 × 20,000 rectangle on its seeds. (`GuaranteeGameTest.structuresInsideRadius` now sweeps radius 3,000, 4,000, `rectangle 3000x3000` and `rectangle 3000x20000` over seeds 1–50 and passes: nothing missing, no needless fallback, no fallback outpost near a village. Vanilla misses the stronghold in 0 of 50 seeds for every shape; square 3,000 misses fewer structures than radius 3,000 (mansion 32 vs 36, swamp hut 29 vs 32), and 3,000 × 20,000 only needs fallbacks for mansion (2 seeds) and swamp hut (1).)
- [x] Normal worlds are unaffected: the anchored placement places nothing there (existing check still passes). (The Default-world check at the end of `structuresInsideRadius`, now with an unbounded circle, passes: no fallbacks, no plan computed.)
- [x] `./gradlew build` passes. (BUILD SUCCESSFUL in 9m 26s: all unit tests and all 14 game tests passed. `structuresInsideRadius` now runs about 7 minutes, most of it in the 3,000 × 20,000 rectangle's scan.)
- [ ] Verified in game: seed 12345, a 3,000 × 20,000 rectangle: `/locate structure minecraft:stronghold` from the centre finds one under the land. (Open: no way to create a rectangle world before UI-2; needs UI-2 or a temporary preset jar on the test server, as EDGE-4 did.)

## Notes

- Needs EDGE-4.
- Strongholds past the coast stay reachable by digging, as on round worlds; only the checklist needs one under land.
