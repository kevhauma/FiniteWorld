# ANC-4 · Plan anchors inside the island shape

**Priority:** P3 · **Area:** Anchors · **Type:** Feature

## User story

As a player of a square or rectangular Finite world, I want every biome on my island, so the shape doesn't cost me the guarantee.

## Description

The anchor planner samples and places anchors inside a disc. Make it use the island shape's inland distance, so
anchors spread over the whole square or rectangle and stay clear of the fade band.

## Current situation (as-is)

- [AnchorPlanner.plan](../../../src/main/java/io/github/kevhauma/finiteworld/anchor/AnchorPlanner.java) takes
  `radius` and `band`; `Grid.sample` keeps grid points with `x² + z² ≤ (radius − band)²`, and `inside` keeps anchor
  centres within `radius − band − ANCHOR_RADIUS` of the origin.
- [AnchorPlanFunction](../../../src/main/java/io/github/kevhauma/finiteworld/anchor/AnchorPlanFunction.java) carries
  the radius and is rewritten by `FiniteRadius.rule`.
- Design doc: [Anchors](../../design.md#land-generation), decision 18.

## Desired result (to-be)

- `anchor_plan` carries the shape in EDGE-4's form (old `radius`-only nodes decode as a circle).
- The grid covers the shape's bounding box and keeps points at least `band` inland; anchor centres sit at least
  `band + ANCHOR_RADIUS` inland.
- Planning stays deterministic from seed + shape.

## Acceptance criteria

- [x] Unit test: same seed + shape → same plan, for a circle and a rectangle. (`AnchorPlannerTest.sameClimateAndShapeGiveTheSamePlan`: radius 4,000 and a 3,000 × 5,000 rectangle.)
- [x] Unit test: a circle shape plans the same anchors as the old radius at the same size. (`AnchorPlannerTest.circlePlansAsTheRadiusDidBeforeShapes`: plan hashes -1632577408 at 3,000 and 886453614 at 4,000, recorded from the radius-only planner before the change. Real climate too: the game test's `[SRV] seed 12345` plan hashes are unchanged, -758500895 at radius 3,000 and -850451181 at 5,000.)
- [x] Unit test: every anchor disc of a rectangle plan lies at least `band` inland. (`AnchorPlannerTest.rectangleAnchorsStayBandInlandAndReachPastTheInscribedCircle`: every centre of a 3,000 × 5,000 plan is at least band + 192 inland, so its whole disc is band inland (inland changes at most one block per block); one anchor per checklist biome, and some sit past the inscribed circle.)
- [x] TEST-1 finds every checklist biome inside a 3,000 square and a 3,000 × 20,000 rectangle on its seeds. (`GuaranteeGameTest.guaranteeHoldsAcrossSeeds`, seeds 1–20: `[TEST-1] rectangle 3000x3000: missing in some seed []` and `rectangle 3000x20000: missing in some seed []`; no land past the outline. Seed 12345's plans moved off the inscribed circle: hashes -507882428 and -1374651899, both -758500895 before.)
- [x] Planning time for the largest square (20,000, 40,000 across) stays within about 2.5 s (the radius-20,000 budget of about 2 s scaled by its area). (`AnchorPlanGameTest.largestSquarePlansInBudget`, seed 12345 in the game-test JVM: square 20,000 in 2,316 ms over 370,869 grid points, against 2,256 ms over 291,661 for radius 20,000. Scoring reads a per-point centre flag, so the rectangle's `hypot` runs once per grid point, not once per biome per point.)
- [x] `./gradlew build` passes. (BUILD SUCCESSFUL in 4m 17s: 55 unit tests, all 14 game tests passed.)
- [ ] Verified in game: seed 12345, a 3,000 square: `/locate biome` finds desert, jungle and mushroom fields inside the square.

## Notes

- Needs EDGE-4 (the shape type).
- Every allowed shape holds the radius-3,000 circle, so room for the anchors is never short; the planner's existing "No room for anchors" error stays as it is.
- Area, not radius, sets the planning cost.
