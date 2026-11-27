# UI-2 · Shape choice on the Create World screen and the server config

**Priority:** P3 · **Area:** Radius UI · **Type:** Feature

## User story

As a player, I want to pick round, square or rectangle and its size when I create a Finite world, so I don't have to edit any files.

## Description

Extend the Finite customise screen with a shape button (Round, Square, Rectangle) and the size fields that shape
needs, and let dedicated servers set the shape in `generator-settings`. Every size is centre to edge, like the
radius.

## Current situation (as-is)

- [FiniteRadiusScreen](../../../src/client/java/io/github/kevhauma/finiteworld/client/FiniteRadiusScreen.java) has one
  radius field; Done is enabled only for a whole number in [`FiniteRadius.MIN`, `MAX`] and applies `FiniteRadius.withRadius`.
- [FiniteRadius.withConfiguredRadius](../../../src/main/java/io/github/kevhauma/finiteworld/FiniteRadius.java) reads
  `generator-settings={"radius":5000}`; a bad value is logged and the preset's radius kept.
- Design doc: [Player experience](../../design.md#player-experience), decisions 10 and 14.

## Desired result (to-be)

- A cycle button: Round (one radius field), Square (one field), Rectangle (east–west and north–south fields). The
  screen opens on the world's current shape and size; a rectangle with equal sizes opens as Square.
- Switching shape keeps the number: Round 4,000 becomes Square 4,000, and Square 4,000 becomes Rectangle 4,000 × 4,000.
- Done is enabled only when every field is a whole number in [3,000, 20,000] (the codec's range); a short hint under
  the fields names the limit.
- Server `generator-settings`:
  - `{"radius":5000}`: round, as today;
  - `{"shape":"square","radius":4000}`: a square, saved as a rectangle with equal sizes;
  - `{"shape":"rectangle","radius_x":3000,"radius_z":5000}`: a rectangle.

  A bad value is logged and the preset kept, as today.
- Client-only code stays in `src/client/`; parsing and limits live in common code shared with the server path.

## Acceptance criteria

- [ ] Unit tests for parsing: each form, a size below 3,000, above 20,000, a missing field, non-numbers, an unknown shape, the old `radius` form.
- [ ] Switching shape keeps the number (Round 4,000 → Square 4,000 → Rectangle 4,000 × 4,000).
- [ ] A dedicated server with each `generator-settings` form creates the matching world; a bad value logs the error and keeps the preset (game test like `RadiusGameTest`).
- [ ] The screen's labels and hint are translatable (`en_us.json`).
- [ ] `./gradlew build` passes.
- [ ] Verified in game: create a Rectangle 3,000 × 5,000 world on seed 12345; the map shows a rectangular island 6,000 × 10,000 blocks; reopening Customize in a new world starts on Round 4,000.

## Notes

- Needs EDGE-4.
- UI-3 (milestone 10) adds biome choices to the same screen; whichever lands second fits its controls around the other.
