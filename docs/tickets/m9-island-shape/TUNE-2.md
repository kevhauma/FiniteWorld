# TUNE-2 · Check the shape limits: sweep seeds × shapes at the smallest and largest sizes

**Priority:** P3 · **Area:** Tuning · **Type:** Feature

## User story

As a player, I want proof that the shape limits keep the guarantee, so no square or rectangle I'm allowed to make is missing a biome or structure.

## Description

Every allowed shape holds the radius-3,000 circle, so the radius guarantees should carry over with nothing new to
tune. Check it with data, the way TUNE-1 did for the radius: sweep seeds × shapes at the extremes and record the
results in the decision log.

## Current situation (as-is)

- The minimum radius 3,000 and maximum 20,000 come from TUNE-1 (design doc decisions 12, 13, 16).
- [GuaranteeGameTest](../../../src/gametest/java/io/github/kevhauma/finiteworld/GuaranteeGameTest.java) sweeps seeds ×
  radii; it knows only circles (EDGE-4, ANC-4 and STR-3 add a square and a rectangle case each).

## Desired result (to-be)

- TEST-1 sweeps shapes as well as radii, on every seed:
  - square 3,000;
  - rectangles 3,000 × 20,000 and 20,000 × 3,000 (thinnest, both orientations);
  - square 20,000 (largest; planning time only, if the full sweep is too slow).
- The design doc's decision log records the sweep data and planning times, as decision 16 does for the radius.

## Acceptance criteria

- [ ] TEST-1 reports, per shape and seed: land past the outline, missing biomes, missing structures (stronghold included), spawn off land.
- [ ] Every swept shape passes on every seed. If one fails, the limit it breaks is raised and the change recorded with its data.
- [ ] Planning time for square 20,000 is recorded and stays within about 2.5 s.
- [ ] `./gradlew build` passes.
- [ ] Verified on the test server map ([SRV-4](../m6-test-server/SRV-4.md)): seed 12345 at rectangle 3,000 × 20,000, the outline marker draws the rectangle, the coast wanders, no land past the outline.

## Notes

- Needs EDGE-4, ANC-4 and STR-3.
