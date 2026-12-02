package io.github.kevhauma.finiteworld.anchor;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.kevhauma.finiteworld.anchor.AnchorPlanner.Anchor;
import io.github.kevhauma.finiteworld.anchor.AnchorPlanner.AnchorPlan;
import io.github.kevhauma.finiteworld.anchor.AnchorPlanner.Biome;
import io.github.kevhauma.finiteworld.anchor.AnchorPlanner.Box;
import io.github.kevhauma.finiteworld.anchor.AnchorPlanner.Range;
import io.github.kevhauma.finiteworld.shape.Circle;
import io.github.kevhauma.finiteworld.shape.Donut;
import io.github.kevhauma.finiteworld.shape.IslandShape;
import io.github.kevhauma.finiteworld.shape.Rectangle;

import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

class AnchorPlannerTest {
	private static final float RADIUS = 4000.0F;
	private static final IslandShape CIRCLE = new Circle(RADIUS);
	private static final IslandShape RECTANGLE = new Rectangle(3000.0F, 5000.0F);
	private static final float BAND = 500.0F;
	private static final int STEP = 64;
	private static final float OPEN = Float.POSITIVE_INFINITY;
	// Smooth synthetic climate in router order, within -1..1 like vanilla's.
	private static final List<AnchorPlanner.Climate> CLIMATE = List.of(
		(x, z) -> x / RADIUS,
		(x, z) -> z / RADIUS,
		(x, z) -> (float) (Math.sin(x / 700.0) * Math.cos(z / 900.0)),
		(x, z) -> (float) Math.cos(x / 500.0 + z / 800.0),
		(x, z) -> (float) Math.sin((x - z) / 600.0)
	);
	private static final List<Range> BANDS = List.of(new Range(-OPEN, -0.6F), new Range(-0.6F, -0.2F), new Range(-0.2F, 0.2F),
		new Range(0.2F, 0.6F), new Range(0.6F, OPEN));
	private static final List<Range> HALVES = List.of(new Range(-OPEN, 0.0F), new Range(0.0F, OPEN));
	private static final Range ANY = new Range(-OPEN, OPEN);
	// Mushroom-like: continentalness below anything the synthetic climate reaches.
	private static final Biome MUSHROOM = new Biome("mushroom", List.of(new Box(List.of(ANY, ANY, new Range(-OPEN, -1.05F), ANY, ANY))));
	// 5 temperature x 5 humidity x 2 weirdness biomes plus the mushroom: 51 biomes. Each of the 50 has 20 boxes that do not
	// touch (every other continents and erosion slice), so they stay apart after merging: 1001 boxes, near vanilla's 849 merged.
	private static final List<Biome> CHECKLIST = Stream.concat(
		IntStream.range(0, 5).boxed().flatMap(t -> IntStream.range(0, 5).boxed().flatMap(h -> IntStream.range(0, 2)
			.mapToObj(w -> new Biome("t" + t + "h" + h + "w" + w,
			IntStream.range(0, 20).mapToObj(i -> new Box(List.of(BANDS.get(t), BANDS.get(h), slice(2 * (i / 4), 9), slice(2 * (i % 4), 7), HALVES.get(w)))).toList())))),
		Stream.of(MUSHROOM)
	).toList();

	@Test
	void sameClimateAndShapeGiveTheSamePlan() {
		assertAll(Stream.of(CIRCLE, RECTANGLE).map(shape -> () -> assertEquals(plan(shape), plan(shape), shape::toString)));
	}

	@Test
	void circlePlansAsTheRadiusDidBeforeShapes() {
		// Hashes of the radius-only planner's plans (before ANC-4) with this climate and checklist.
		assertEquals(-1632577408, plan(new Circle(3000.0F)).hashCode());
		assertEquals(886453614, plan(CIRCLE).hashCode());
	}

	@Test
	void rectangleAnchorsStayBandInlandAndReachPastTheInscribedCircle() {
		List<Anchor> anchors = plan(RECTANGLE).anchors();
		assertEquals(CHECKLIST.size(), anchors.size());
		// Inland changes at most one block per block, so a centre band + reach inland keeps the whole disc band inland.
		assertAll(anchors.stream().map(a -> () -> assertTrue(RECTANGLE.inland(a.x(), a.z()) >= BAND + a.radius(), () -> a + " reaches into the band")));
		assertTrue(anchors.stream().anyMatch(a -> Math.abs(a.z()) > RECTANGLE.minSize()), "every anchor sits inside the inscribed circle");
	}

	@Test
	void donutPinsTheForestToTheStarterIslandAndPlansTheRestOnTheRing() {
		IslandShape donut = new Donut(9000.0F, 3000.0F);
		// Forest's box is far from the climate at the centre, so only the pin puts it there.
		Biome forest = new Biome(AnchorPlanner.STARTER_BIOME, List.of(new Box(List.of(new Range(0.9F, OPEN), ANY, new Range(0.3F, OPEN), ANY, ANY))));
		List<Biome> checklist = Stream.concat(CHECKLIST.stream(), Stream.of(forest)).toList();
		List<Anchor> anchors = AnchorPlanner.plan(CLIMATE, checklist, donut, BAND, STEP).anchors();
		assertEquals(checklist.stream().map(Biome::id).sorted().toList(), anchors.stream().map(Anchor::biome).sorted().toList());
		Anchor home = anchors.stream().filter(a -> a.biome().equals(AnchorPlanner.STARTER_BIOME)).findFirst().orElseThrow();
		assertEquals(List.of(0, 0), List.of(home.x(), home.z()));
		// It pulls the centre's climate into the forest box: temperature up from 0 to 0.95, continents from 0 to 0.35.
		assertEquals(0.95F, home.offset().get(0), 1e-6F);
		assertEquals(0.35F, home.offset().get(2), 1e-6F);
		assertAll(anchors.stream().filter(a -> a != home).map(a -> () -> {
			assertTrue(donut.inland(a.x(), a.z()) >= BAND + a.radius(), () -> a + " reaches into the band");
			assertTrue(Math.hypot(a.x(), a.z()) > 3000, () -> a + " is not on the ring");
		}));
		// And a donut without the forest on its checklist plans as usual.
		assertEquals(CHECKLIST.size(), plan(donut).anchors().size());
	}

	@Test
	void everyBiomeGetsOneAnchorInsideTheBandAndApart() {
		List<Anchor> anchors = plan().anchors();
		assertEquals(CHECKLIST.stream().map(Biome::id).sorted().toList(), anchors.stream().map(Anchor::biome).sorted().toList());
		assertAll(anchors.stream().map(a -> () -> assertTrue(Math.hypot(a.x(), a.z()) + a.radius() <= RADIUS - BAND, () -> a + " reaches into the band")));
		assertAll(anchors.stream().flatMap(a -> anchors.stream().filter(b -> b != a).map(b -> () ->
			assertTrue(Math.hypot(a.x() - b.x(), a.z() - b.z()) >= AnchorPlanner.MIN_SPACING, () -> a + " too close to " + b))));
	}

	@Test
	void offsetFitsEachAnchorIntoItsBiome() {
		assertAll(plan().anchors().stream().map(a -> () -> {
			List<Float> fitted = IntStream.range(0, CLIMATE.size()).mapToObj(p -> CLIMATE.get(p).sample(a.x(), a.z()) + a.offset().get(p)).toList();
			Biome biome = CHECKLIST.stream().filter(b -> b.id().equals(a.biome())).findFirst().orElseThrow();
			assertTrue(biome.boxes().stream().anyMatch(box -> IntStream.range(0, fitted.size())
				.allMatch(p -> fitted.get(p) >= box.ranges().get(p).min() - 1e-6F && fitted.get(p) <= box.ranges().get(p).max() + 1e-6F)), () -> a + " lands at " + fitted);
		}));
	}

	@Test
	void biomeTheClimateContainsGetsANearZeroOffset() {
		Anchor central = anchor("t2h2w0");
		assertTrue(central.offset().stream().allMatch(o -> Math.abs(o) < 1e-3F), () -> central.toString());
		// The mushroom stand-in needs a real pull below continentalness -1.05.
		assertTrue(anchor("mushroom").offset().get(2) < -0.05F, () -> anchor("mushroom").toString());
	}

	@Test
	void offsetIsCappedAtMaxOffset() {
		// Continentalness below -3 is out of reach (the climate spans -1..1), so the pull is capped.
		Biome unreachable = new Biome("unreachable", List.of(new Box(List.of(ANY, ANY, new Range(-OPEN, -3.0F), ANY, ANY))));
		Anchor anchor = AnchorPlanner.plan(CLIMATE, List.of(unreachable), CIRCLE, BAND, STEP).anchors().getFirst();
		assertEquals(-AnchorPlanner.MAX_OFFSET, (float) anchor.offset().get(2));
		assertTrue(plan().anchors().stream().flatMap(a -> a.offset().stream()).allMatch(o -> Math.abs(o) <= AnchorPlanner.MAX_OFFSET));
	}

	@Test
	void mergesTouchingSlicesOfABiome() {
		Box low = new Box(List.of(ANY, ANY, slice(0, 5), ANY, ANY));
		Box mid = new Box(List.of(ANY, ANY, slice(1, 5), ANY, ANY));
		Box apart = new Box(List.of(ANY, ANY, slice(3, 5), ANY, ANY));
		Box diagonal = new Box(List.of(BANDS.get(0), ANY, slice(2, 5), ANY, ANY));
		assertEquals(List.of(new Box(List.of(ANY, ANY, new Range(-OPEN, slice(1, 5).max()), ANY, ANY)), apart, diagonal),
			AnchorPlanner.merge(List.of(low, apart, diagonal, mid, low)));
		// The synthetic biomes' slices never touch, so merging keeps all 20.
		assertTrue(CHECKLIST.stream().filter(biome -> biome != MUSHROOM).allMatch(biome -> AnchorPlanner.merge(biome.boxes()).size() == 20));
	}

	@Test
	void inlandCutsCoastAwayUnlessNothingElseIsLeft() {
		Box coast = new Box(List.of(ANY, ANY, new Range(-0.19F, -0.11F), ANY, ANY));
		Box spanning = new Box(List.of(ANY, ANY, new Range(-0.19F, 0.3F), ANY, ANY));
		Box far = new Box(List.of(ANY, ANY, new Range(0.3F, OPEN), ANY, ANY));
		assertEquals(List.of(new Box(List.of(ANY, ANY, new Range(-0.11F, 0.3F), ANY, ANY)), far), AnchorPlanner.inland(List.of(coast, spanning, far), -0.11F));
		assertEquals(List.of(coast), AnchorPlanner.inland(List.of(coast), -0.11F));
	}

	@Test
	void planningAtRadius4000HasNotRegressed() {
		// ANC-1 planned in 46-73 ms per world. The bound is 10x that, so a slow CI runner can't fail the build, only a real regression.
		long best = LongStream.range(0, 3).map(run -> {
			long start = System.nanoTime();
			plan();
			return (System.nanoTime() - start) / 1_000_000;
		}).min().orElseThrow();
		// In the test report's standard output.
		System.out.println("Planning at radius 4000 took " + best + " ms (best of 3)");
		assertTrue(best <= 1000, () -> "Planning took " + best + " ms");
	}

	private static AnchorPlan plan() {
		return plan(CIRCLE);
	}

	private static AnchorPlan plan(IslandShape shape) {
		return AnchorPlanner.plan(CLIMATE, CHECKLIST, shape, BAND, STEP);
	}

	private static Anchor anchor(String biome) {
		return plan().anchors().stream().filter(a -> a.biome().equals(biome)).findFirst().orElseThrow();
	}

	/** Slice {@code i} of {@code n} equal slices of -1..1, outer sides open. */
	private static Range slice(int i, int n) {
		return new Range(i == 0 ? -OPEN : -1 + 2.0F * i / n, i == n - 1 ? OPEN : -1 + 2.0F * (i + 1) / n);
	}
}
