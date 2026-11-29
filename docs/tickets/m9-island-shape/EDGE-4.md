# EDGE-4 · Island shape in the generator settings: circle, rectangle

**Priority:** P3 · **Area:** Edge · **Type:** Feature

## User story

As a player, I want my Finite island to be round, square or rectangular, so the world's outline fits how I want to play.

## Description

Replace the radius in the edge nodes with an island shape: a circle (`radius`) or a rectangle (`radius_x`,
`radius_z`, centre to edge; a square is a rectangle with equal sizes). The edge works on how far inland a block is,
so the coast stays natural for every shape and round worlds generate exactly as before.

## Current situation (as-is)

- The outline is a circle everywhere: [EdgeDensityFunction](../../../src/main/java/io/github/kevhauma/finiteworld/edge/EdgeDensityFunction.java)
  computes `sqrt(x² + z²)` and [EdgeFalloff.apply](../../../src/main/java/io/github/kevhauma/finiteworld/edge/EdgeFalloff.java)
  compares it with `radius` across the band `[radius − band, radius]`.
- [EdgeCapDensityFunction.capped](../../../src/main/java/io/github/kevhauma/finiteworld/edge/EdgeCapDensityFunction.java)
  caps the final density where `x² + z² > radius²`.
- [FiniteRadius](../../../src/main/java/io/github/kevhauma/finiteworld/FiniteRadius.java) holds the radius limits and
  codec, reads the radius back from `edge_cap` (`FiniteRadius.of`) and rewrites every `edge`, `edge_cap` and
  `anchor_plan` node to a new radius (`rule`). `spawn_distance` is built from vanilla density functions (M8-07), so
  the rewrite never touches it.
- Design doc: [The edge](../../design.md#the-edge), [Beyond the radius](../../design.md#beyond-the-radius).

## Desired result (to-be)

- An island shape type with a `shape` discriminator and two variants, circle (`radius`) and rectangle (`radius_x`
  east–west, `radius_z` north–south), each with two methods: the signed distance inland from the outline at
  `(x, z)`, and its bounding half-extents. Circle: `radius − sqrt(x² + z²)`. Rectangle: a rounded-box distance centred
  on the origin, corner radius at least `band + outline_depth` (800 in the preset), the deepest the coast can sit, so
  no band edge has a sharp corner. A later shape is a new variant.
- `edge`, `edge_cap` and `anchor_plan` carry the shape inline: `{"radius":4000}` for a circle (a node without `shape`
  is a circle, so every existing world and the shipped preset decode and save as they did), and
  `{"shape":"rectangle","radius_x":3000,"radius_z":5000}` for a rectangle.
- `EdgeFalloff` works on inland distance: weight 0 deeper than `band` inland, 1 at and past the outline. For a circle
  the result is identical to today's.
- The cap applies where the inland distance is below 0.
- `FiniteRadius` becomes the shape's home (limits, read back, rewrite) or is replaced by an equivalent; `spawn_distance`
  keeps its circle (it's the spawn ramp, not the island).
- Limits from the [milestone](README.md): every size number (`radius`, `radius_x`, `radius_z`) in [3,000, 20,000],
  enforced by the codec like the radius today. Every shape then holds the radius-3,000 circle.
- The edge's `band + outline_depth` check compares against the shape's smallest size number.

## Acceptance criteria

- [x] A saved world or datapack with the old `radius`-only `edge` / `edge_cap` loads and generates the same terrain (same density at sampled points), and saves back without a `shape` field. (2026-11-27: "same density" means within float rounding, not bit for bit: the falloff now works on inland distance, so its arithmetic runs in another order. `RadiusGameTest.radiusOnlyNodesGenerateAsBefore` compares the shipped radius-only preset and a radius-5,000 rewrite with 1,920 continentalness and final-density samples recorded on the radius-only build (71e8be2, `src/gametest/resources/edge4-radius-only-density.txt`): 1,892 bit for bit, largest difference 4.5e-7 (asserted ≤ 1e-6), no sample flips between solid and air. `radiusSavedInGeneratorSettings` asserts the saved `edge`, `edge_cap` and `anchor_plan` nodes have no `shape` field and reload to the same JSON; `IslandShapeTest.radiusOnlyIsACircleAndSavesWithoutShape`.)
- [x] A circle shape gives the same density as the old radius node at the same size (unit test over sampled points, band edge and past the outline). (`edge/CircleMatchesRadiusTest`: the pre-EDGE-4 falloff formula against `EdgeFalloff.apply` on circle inland distance, x 2,800 to 5,200 at radius 4,000, bands 200/350/500, insets 0/120.5/300, within 1e-6; the cap matches the old disc test exactly on every column 3,900 to 4,100, the exact-radius point (2400, 3200) included.)
- [x] Unit tests for the rectangle's inland distance: centre, mid-edge, corner, outside, and `radius_x` ≠ `radius_z`. (`IslandShapeTest` on a 3,000 × 5,000 rectangle: `rectangleCentreIsItsShorterSizeInland`, `rectangleSidesAreTheOutlineAtTheirSize`, `rectangleCornersAreRoundedByTheDeepestCoast` (the arc of radius 800 is the outline), `rectangleOutsideIsNegative`; `leastInlandOfABoxIsAtACorner` checks the property the volume early-out relies on (2026-11-29: was `inlandNeverRisesAwayFromTheAxes`, a mirrored-corner rule that only holds for symmetric shapes; a triangle prototype exposed it).)
- [x] The codec rejects any size number below 3,000 or above 20,000, with a message naming the field and the limit. (`IslandShapeTest.sizesOutsideTheLimitsAreRejectedByName`: 2,999, 20,001 and -4,000 for `radius`, `radius_x` and `radius_z` give e.g. "radius_x 2999.0 is outside 3000 to 20000"; 3,000 and 20,000 decode. `incompleteOrUnknownShapesAreRejected` covers a missing size and an unknown shape.)
- [x] Normal (non-Finite) worlds are unaffected: their noise settings hold no Finite nodes and decode as before. (`RadiusGameTest.defaultWorldsHoldNoFiniteNode`: vanilla's `minecraft:overworld` noise settings encode with no `finiteworld:` reference and read no shape; the existing Default-world checks in `structuresInsideRadius` and `planOncePerWorldNeverForDefault` still pass.)
- [x] TEST-1 (`GuaranteeGameTest`) finds no land past the outline for a 3,000 square and a 3,000 × 20,000 rectangle on its seeds. (`guaranteeHoldsAcrossSeeds` now sweeps shapes; `[TEST-1] seed N rectangle 3000x3000: edge 0 land / 6460 columns` and `rectangle 3000x20000: edge 0 land / 23468 columns` on all 20 seeds, 47/47 biomes on both (planned in the inscribed circle until ANC-4); radius 3,000 to 5,000 unchanged.)
- [x] The test server's outline marker ([markers.py](../../../tools/test-server/markers.py)) draws the world's shape. (Takes `3000` or `3000x20000`; `outline()` draws the rounded box with corner 800 (a circle is the case corner = radius), the generated edge 512 further out, and asserts its extents equal the sizes: radius 3,000 lies within 3,000 ± 0.6, rectangle 3000x20000 spans ±3,000 × ±20,000. Anchors come from the new `[SRV] seed 12345 rectangle 3000x20000` line. Drawn on the test server for seed 12345 at a 3,000 square (`r3000x3000`, 2026-11-29): 1,937 markers in 40 sets, anchors from the `[SRV] seed 12345 rectangle 3000x3000` line, whose plan hash matches the server's. The 3,000 × 20,000 map check stays with TUNE-2.)
- [x] The design doc's edge and decision log sections describe the shape, the centre-to-edge sizes and why there is no thinness limit (every shape holds the radius-3,000 circle). ([design.md](../../design.md): The edge's "Island shape" bullet, Technical approach's "Island shape (EDGE-4)" entry, decisions 21 and 22.)
- [x] `./gradlew build` passes. (BUILD SUCCESSFUL in 3m 49s: 53 unit tests, all 13 game tests passed.)
- [x] Verified in game: seed 12345, a 3,000 square, flown around the coast: beaches and cliffs, no straight-ruled stretch along a side, no pointed cape at a corner. (2026-11-29: checked on the test server's BlueMap map instead of flying in game, since there is no shape choice before UI-2: world `r3000x3000`, seed 12345, generated with a temporary square-3,000 preset jar (planned as `rectangle 3000x3000`, plan hash -758500895). The author reviewed the rendered map: "map looks fine". Squarish island with beaches and bays, blunt rounded corners, no land past the outline; the west side runs closest to straight, around x -2,750.)

## Notes

- The `volume` early-out in `EdgeDensityFunction.Sampler.sampleVolume` uses the farthest corner's distance; it needs the shape's equivalent (the smallest inland distance in the volume).
- No rotation in this ticket (see the milestone's decisions).
