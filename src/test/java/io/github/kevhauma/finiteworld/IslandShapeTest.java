package io.github.kevhauma.finiteworld;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.kevhauma.finiteworld.IslandShape.Circle;
import io.github.kevhauma.finiteworld.IslandShape.Rectangle;
import io.github.kevhauma.finiteworld.IslandShape.Triangle;

import java.util.Random;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class IslandShapeTest {
	private static final Rectangle RECTANGLE = new Rectangle(3000.0F, 5000.0F);
	private static final Triangle TRIANGLE = new Triangle(3000.0F);
	private static final double EXACT = 1e-9;

	@Test
	void circleIsRadiusMinusDistance() {
		Circle circle = new Circle(3000.0F);
		assertEquals(3000.0, circle.inland(0, 0), EXACT);
		assertEquals(0.0, circle.inland(1800, -2400), EXACT);
		assertEquals(-1000.0, circle.inland(-4000, 0), EXACT);
		assertEquals(3000.0F, circle.minSize());
	}

	@Test
	void rectangleCentreIsItsShorterSizeInland() {
		assertEquals(3000.0, RECTANGLE.inland(0, 0), EXACT);
		assertEquals(3000.0F, RECTANGLE.minSize());
	}

	@Test
	void rectangleSidesAreTheOutlineAtTheirSize() {
		// radius_x east–west, radius_z north–south
		assertEquals(0.0, RECTANGLE.inland(3000, 0), EXACT);
		assertEquals(0.0, RECTANGLE.inland(-3000, 0), EXACT);
		assertEquals(0.0, RECTANGLE.inland(0, 5000), EXACT);
		assertEquals(0.0, RECTANGLE.inland(0, -5000), EXACT);
		// Along a straight side, inland is the distance to that side.
		assertEquals(500.0, RECTANGLE.inland(2500, 1000), EXACT);
		assertEquals(1.0, RECTANGLE.inland(2999, -3000), EXACT);
		assertEquals(1.0, RECTANGLE.inland(1000, 4999), EXACT);
		// radius_x ≠ radius_z: 2,999 north of the centre is 2,001 from the north side, deeper than the east side's 3,000.
		assertEquals(2001.0, RECTANGLE.inland(0, 2999), EXACT);
	}

	@Test
	void rectangleCornersAreRoundedByTheDeepestCoast() {
		float corner = Rectangle.CORNER;
		double cx = 3000 - corner;
		double cz = 5000 - corner;
		// The box corner itself is past the outline; the arc around (cx, cz) is the outline.
		assertEquals(corner - Math.hypot(corner, corner), RECTANGLE.inland(3000, 5000), EXACT);
		assertTrue(RECTANGLE.inland(3000, 5000) < 0);
		for (int a = 0; a <= 90; a += 15) {
			double x = cx + corner * Math.cos(Math.toRadians(a));
			double z = cz + corner * Math.sin(Math.toRadians(a));
			assertEquals(0.0, RECTANGLE.inland(x, z), 1e-6, "angle " + a);
		}
		// The deepest band edge (800 inland with the preset's band and outline depth) shrinks the arc to its centre, never past it.
		assertEquals(corner, RECTANGLE.inland(cx, cz), EXACT);
	}

	@Test
	void rectangleOutsideIsNegative() {
		assertEquals(-1000.0, RECTANGLE.inland(4000, 0), EXACT);
		assertEquals(-1000.0, RECTANGLE.inland(0, -6000), EXACT);
		assertEquals(-1000.0, RECTANGLE.inland(-1000, 6000), EXACT);
		assertTrue(RECTANGLE.inland(20000, 20000) < -20000);
	}

	@Test
	void triangleSidesAreRadiusFromTheCentre() {
		assertEquals(3000.0, TRIANGLE.inland(0, 0), EXACT);
		assertEquals(3000.0F, TRIANGLE.minSize());
		// The base faces south (+z); the slanted sides face north-east and north-west, 120° from it.
		for (double a : new double[] {90, -30, 210}) {
			double nx = Math.cos(Math.toRadians(a));
			double nz = Math.sin(Math.toRadians(a));
			assertEquals(0.0, TRIANGLE.inland(3000 * nx, 3000 * nz), 1e-6, "side at " + a);
			assertEquals(500.0, TRIANGLE.inland(2500 * nx, 2500 * nz), 1e-6, "side at " + a);
			assertEquals(-1000.0, TRIANGLE.inland(4000 * nx, 4000 * nz), 1e-6, "side at " + a);
		}
		// Along the base, away from its middle.
		assertEquals(1.0, TRIANGLE.inland(2000, 2999), 1e-6);
	}

	@Test
	void triangleCornersAreRoundedAndBoundTheBox() {
		float corner = Rectangle.CORNER;
		double inner = 3000 - corner; // the sharp triangle's inscribed radius
		// The apex points north, twice as far from the centre as the base; its arc's tip is the box's north edge.
		assertEquals(corner, TRIANGLE.inland(0, -2 * inner), 1e-6);
		assertEquals(2 * inner + corner, TRIANGLE.halfZ(), 1e-3);
		assertEquals(0.0, TRIANGLE.inland(0, -TRIANGLE.halfZ()), 1e-3);
		// A base corner's arc reaches the box's east edge.
		assertEquals(inner * Math.sqrt(3) + corner, TRIANGLE.halfX(), 1e-3);
		assertEquals(0.0, TRIANGLE.inland(TRIANGLE.halfX(), inner), 1e-3);
		assertTrue(TRIANGLE.inland(TRIANGLE.halfX(), -TRIANGLE.halfZ()) < 0);
	}

	/** EdgeDensityFunction's volume early-out skips a volume by its least inland column, which must lie at a corner. */
	@Test
	void leastInlandOfABoxIsAtACorner() {
		Random random = new Random(1);
		for (IslandShape shape : new IslandShape[] {new Circle(4000.0F), RECTANGLE, new Rectangle(3000.0F, 20000.0F), TRIANGLE}) {
			for (int i = 0; i < 20_000; i++) {
				double x0 = random.nextDouble(-25000, 25000);
				double z0 = random.nextDouble(-25000, 25000);
				double x1 = x0 + random.nextDouble(1, 200);
				double z1 = z0 + random.nextDouble(1, 200);
				double least = shape.leastInland(x0, z0, x1, z1);
				for (int s = 0; s <= 8; s++) {
					for (int t = 0; t <= 8; t++) {
						double x = x0 + (x1 - x0) * s / 8;
						double z = z0 + (z1 - z0) * t / 8;
						assertTrue(shape.inland(x, z) >= least - EXACT, shape + " box at " + x0 + ", " + z0 + ": " + x + ", " + z);
					}
				}
			}
		}
		// A box north-west of the centre is judged by its own corners, not mirrored ones.
		assertEquals(RECTANGLE.inland(-2900, -4900), RECTANGLE.leastInland(-2900, -4900, -2800, -4800), EXACT);
	}

	@Test
	void radiusOnlyIsACircleAndSavesWithoutShape() {
		assertEquals(new Circle(4000.0F), parse("{\"radius\":4000}").getOrThrow());
		assertEquals(new Circle(4000.0F), parse("{\"shape\":\"circle\",\"radius\":4000}").getOrThrow());
		assertEquals(json("{\"radius\":4000.0}"), encode(new Circle(4000.0F)));
	}

	@Test
	void rectangleRoundTrips() {
		assertEquals(RECTANGLE, parse("{\"shape\":\"rectangle\",\"radius_x\":3000,\"radius_z\":5000}").getOrThrow());
		assertEquals(json("{\"shape\":\"rectangle\",\"radius_x\":3000.0,\"radius_z\":5000.0}"), encode(RECTANGLE));
	}

	@Test
	void triangleRoundTrips() {
		assertEquals(TRIANGLE, parse("{\"shape\":\"triangle\",\"radius\":3000}").getOrThrow());
		assertEquals(json("{\"shape\":\"triangle\",\"radius\":3000.0}"), encode(TRIANGLE));
	}

	@ParameterizedTest
	@CsvSource({
		"radius, '{\"radius\":%s}'",
		"radius_x, '{\"shape\":\"rectangle\",\"radius_x\":%s,\"radius_z\":5000}'",
		"radius_z, '{\"shape\":\"rectangle\",\"radius_x\":3000,\"radius_z\":%s}'"
	})
	void sizesOutsideTheLimitsAreRejectedByName(String field, String template) {
		assertTrue(parse(template.formatted(3000)).isSuccess());
		assertTrue(parse(template.formatted(20000)).isSuccess());
		for (String size : new String[] {"2999", "20001", "-4000"}) {
			DataResult<IslandShape> result = parse(template.formatted(size));
			String message = result.error().orElseThrow(() -> new AssertionError(field + " " + size + " decoded")).message();
			assertTrue(message.contains(field + " " + Float.parseFloat(size)) && message.contains("3000 to 20000"), message);
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"{}", "{\"shape\":\"hexagon\",\"radius\":4000}", "{\"shape\":\"rectangle\",\"radius\":4000}", "{\"shape\":\"triangle\",\"radius_x\":3000}",
		"{\"shape\":\"rectangle\",\"radius_x\":3000}", "{\"shape\":\"circle\",\"radius_x\":3000,\"radius_z\":3000}"})
	void incompleteOrUnknownShapesAreRejected(String text) {
		assertTrue(parse(text).isError(), text);
	}

	private static DataResult<IslandShape> parse(String text) {
		return IslandShape.CODEC.codec().parse(JsonOps.INSTANCE, json(text));
	}

	private static JsonElement encode(IslandShape shape) {
		return IslandShape.CODEC.codec().encodeStart(JsonOps.INSTANCE, shape).getOrThrow();
	}

	private static JsonElement json(String text) {
		return JsonParser.parseString(text);
	}
}
