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

- [x] Unit tests for parsing: each form, a size below 3,000, above 20,000, a missing field, non-numbers, an unknown shape, the old `radius` form. (`FiniteRadiusTest` on `FiniteRadius.parseShape`: `parsesEachGeneratorSettingsForm` (`{"radius":5000}` also as a string, `circle`, `square`, `rectangle`), `rejectsSizesOutsideTheLimits` (2,999 and 20,001 in each field), `rejectsAMissingField`, `rejectsNonNumbers` (`"abc"`, 4000.5, an object, an array, `true`, empty), `rejectsAnUnknownShape` (`triangle`, `Square`, an object), `errorsNameTheField` ("radius_z 20001 is not a whole number from 3000 to 20000", "radius_z is missing"); 33 tests pass.)
- [x] Switching shape keeps the number (Round 4,000 → Square 4,000 → Rectangle 4,000 × 4,000). (In game, 2026-11-29, author's screenshots: Customize opened on "Island shape: Round" 4000, then Square 4000, then Rectangle 4000 / 4000; 2999 in the fields greys out Done. `FiniteRadiusScreen` copies the first field into north–south on entering Rectangle.)
- [x] A dedicated server with each `generator-settings` form creates the matching world; a bad value logs the error and keeps the preset (game test like `RadiusGameTest`). (`RadiusGameTest.configuredShapes` runs the server mixin's `FiniteRadius.withConfiguredShape` on the Finite preset: the three forms give round 5,000, a 4,000 square (an equal rectangle) and 3,000 × 5,000; `{"radius":2999}`, a missing `radius_z`, `triangle` and `"abc"` keep Round 4,000 and log e.g. `generator-settings {"shape":"triangle","radius":4000}: unknown shape triangle, expected circle, square or rectangle; keeping radius 4000`; `{}` leaves the preset alone.)
- [x] The screen's labels and hint are translatable (`en_us.json`). (`createWorld.customize.finiteworld.shape`, `.shape.round/square/rectangle`, `.radius`, `.size`, `.east_west`, `.north_south`, `.range`; every screen string goes through `Component.translatable`.)
- [x] `./gradlew build` passes. (BUILD SUCCESSFUL in 9m 41s: all unit tests and all 15 game tests passed; `gradlew test` again after the "is missing" message: passes.)
- [x] Verified in game: create a Rectangle 3,000 × 5,000 world on seed 12345; the map shows a rectangular island 6,000 × 10,000 blocks; reopening Customize in a new world starts on Round 4,000. (2026-11-29, `runClient`, author drove it: the log shows `Planned 47 anchors for rectangle 3000x5000`. Coast and islets at x 2,900, open ocean at x 3,400; land past the inscribed circle north–south (z about 4,200), ocean at z 4,900, inside the fade band; checked by teleport rather than a map. A new world's Customize opened on Round 4,000.)

## Notes

- Needs EDGE-4.
- UI-3 (milestone 10) adds biome choices to the same screen; whichever lands second fits its controls around the other.
