# Milestone 9 — Island shape

Choose the outline of your land: round (like now), square or rectangle. The coast still looks natural, with
beaches, bays and cliffs, so a square island is squarish rather than ruler-straight.

- **Size:** every shape is sized by its distance from the centre to the edge, the same unit as today's radius. A
  round island has a radius, a square one number (Square 3,000 is 6,000 blocks across), a rectangle two: east–west
  and north–south (3,000 × 5,000 is 6,000 × 10,000 blocks). Switching Round 4,000 to Square 4,000 keeps the number.
- **Limits:** every size number is in today's radius range, 3,000 to 20,000. So every shape holds the smallest round
  island (radius 3,000) and keeps everything it guarantees: room for every anchor, and a first-ring stronghold under
  the land (that ring ends at about 2,816 blocks). There is no thinness rule: the thinnest rectangle is 6,000 wide.
- **Largest:** a 20,000 square is 40,000 across, about 27% more land than a radius-20,000 circle, so planning takes
  about 2.5 s instead of 2 s.

Goal: a Finite world can be round, square or rectangular; every shape keeps the whole guarantee (no land past
the outline, every biome, every structure, spawn on land), existing round worlds load unchanged, and a later shape
is a new shape type, not a rewrite.

## How it fits the code

Everything that knows the island's outline asks one question today: how far is this block from the origin,
compared to the radius. A shape answers a slightly different one: **how far inland is this block** (its distance
to the outline, positive inside), and gives its bounding half-extents for the scans. For a circle that is
`radius − distance`, so round worlds behave exactly as before. A rectangle uses a rounded-box distance; its corners
are rounded by at least `band + outline_depth` (800 in the preset), the deepest the coast can sit, so no band edge
has a sharp corner for the coast to trace. Everything else (fade band, adaptive width, wandering outline, the cap
past the outline) keeps working on that one number.

The shape is one type with a `shape` discriminator, so later shapes add a variant. Saved forms:

| Shape | Saved / `generator-settings` | Notes |
| --- | --- | --- |
| Round | `{"radius":4000}` | Today's form; a node without `shape` is a circle. |
| Rectangle | `{"shape":"rectangle","radius_x":3000,"radius_z":5000}` | `radius_x` east–west, `radius_z` north–south. |
| Square | saved as a rectangle with `radius_x` = `radius_z` | Server `generator-settings` also takes `{"shape":"square","radius":4000}`. The UI shows an equal rectangle as Square. |

## Decisions

| Question | Decision | Why |
| --- | --- | --- |
| Which shapes come first? | Circle, square, rectangle. Square is a rectangle with equal sizes: one shape type with a UI preset. | Smallest step that still feels new; the inland-distance function makes each later shape a small addition. |
| What does a size number mean? | Centre to edge, for every shape. | One unit everywhere, the same as the radius; switching shape keeps the number. |
| Smallest and largest? | Each size number in [3,000, 20,000], today's radius range. | Every shape holds the radius-3,000 circle, so the radius guarantees carry over with nothing new to measure. One range check, reused. |
| Thinnest rectangle? | 6,000 wide (shorter size 3,000). | Thinner strips would need a measured width limit and a stronghold fallback set; not worth it now. |
| Can you rotate them? | Not in this milestone. A rectangle picks east–west or north–south by which size is larger. | The coast wanders anyway, so a free angle changes little you can see. Rotating the coordinates later is a few lines and doesn't change saved worlds. |

## Shape ideas for later

Each of these is an inland-distance function plus its own size limits. The hard rule for any shape: every part of
the land must be wide enough for anchors (more than 2 × 992 blocks: band 500, outline wander 300, anchor 192), the
checklist must still fit, a first-ring stronghold must land under it, and the centre must be land or the spawn ramp
moves. Shapes that don't hold the radius-3,000 circle lose the free guarantee above and need their limits measured.

| Shape | What you get | Effort | Catch |
| --- | --- | --- | --- |
| Oval (ellipse) | A stretched round island. | Low | Holds the 3,000 circle if both radii are at least 3,000; no new limit. |
| Squircle (superellipse) | One slider from round to square. | Low | Replaces circle and square with one shape; the slider is extra UI. |
| Hexagon / triangle / regular polygon | Faceted coasts, blunt capes at the corners. | Low | Corners rounded like the rectangle's; size by the inscribed radius to keep the guarantee. |
| Thin rectangle | Long strips narrower than 6,000. | Medium | Needs a measured width limit and a stronghold fallback set (vanilla's first ring can sit entirely under the sea). |
| Donut / atoll | A ring of land around a sheltered inland sea, with real ocean biomes and a second coastline inside. | Medium | **Built** (see the design doc): spawn stays on a starter island at the centre with a pinned forest anchor; a ring 6,000 wide always holds a whole stronghold ring. |
| Crescent / horseshoe | A big protected bay on one side. | Medium | **Built**: circle minus an offset circle, placed so the origin is in the middle of its back, which is at least 6,000 wide. |
| Figure-eight / dumbbell | Two round lobes joined by an isthmus, a natural chokepoint. | Medium | The isthmus needs the minimum width or the anchors and structures split badly. |
| Plus / star | Long peninsulas; lots of coast and capes. | Medium | Each arm is a thin rectangle with its own width limit. |
| Spiral | One arm winding out from the centre, channels of sea between the turns; a long journey across a small area, with the next turn visible across the water. | High | The spiral's distance function is approximate; the arm needs a thin-shape limit, so a spiral needs a large area; strongholds fall in the channels. |
| Archipelago | Several islands of the minimum width, sea between them. The guarantee counts over all islands together. | High | Boats needed; spawn island must be one of them; anchors spread over islands. |
| Custom mask | A black-and-white image as the outline: draw your own or trace a real country. | High | Upload or datapack UX, scaling, and a generic width check by sampling instead of per-shape rules. Covers every shape above. |

A generic width check (sample the inland distance on a grid and try packing the anchor discs) would let any of
these shapes refuse a size it can't fill, instead of each shape carrying its own rules.

## Tickets

| Ticket | Area | Title | Status |
| --- | --- | --- | --- |
| [EDGE-4](EDGE-4.md) | Edge | Island shape in the generator settings: circle, rectangle | done |
| [ANC-4](ANC-4.md) | Anchors | Plan anchors inside the island shape | open |
| [STR-3](STR-3.md) | Structures | Structure checks and fallback inside the island shape | open |
| [UI-2](UI-2.md) | Radius UI | Shape choice on the Create World screen and the server config | done |
| [TUNE-2](TUNE-2.md) | Tuning | Check the shape limits: sweep seeds × shapes at the smallest and largest sizes | open |

Order: EDGE-4, ANC-4, STR-3, UI-2, TUNE-2.
