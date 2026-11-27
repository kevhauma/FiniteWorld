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

- [ ] A saved world or datapack with the old `radius`-only `edge` / `edge_cap` loads and generates the same terrain (same density at sampled points), and saves back without a `shape` field.
- [ ] A circle shape gives the same density as the old radius node at the same size (unit test over sampled points, band edge and past the outline).
- [ ] Unit tests for the rectangle's inland distance: centre, mid-edge, corner, outside, and `radius_x` ≠ `radius_z`.
- [ ] The codec rejects any size number below 3,000 or above 20,000, with a message naming the field and the limit.
- [ ] Normal (non-Finite) worlds are unaffected: their noise settings hold no Finite nodes and decode as before.
- [ ] TEST-1 (`GuaranteeGameTest`) finds no land past the outline for a 3,000 square and a 3,000 × 20,000 rectangle on its seeds.
- [ ] The test server's outline marker ([markers.py](../../../tools/test-server/markers.py)) draws the world's shape.
- [ ] The design doc's edge and decision log sections describe the shape, the centre-to-edge sizes and why there is no thinness limit (every shape holds the radius-3,000 circle).
- [ ] `./gradlew build` passes.
- [ ] Verified in game: seed 12345, a 3,000 square, flown around the coast: beaches and cliffs, no straight-ruled stretch along a side, no pointed cape at a corner.

## Notes

- The `volume` early-out in `EdgeDensityFunction.Sampler.sampleVolume` uses the farthest corner's distance; it needs the shape's equivalent (the smallest inland distance in the volume).
- No rotation in this ticket (see the milestone's decisions).
