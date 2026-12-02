package io.github.kevhauma.finiteworld.edge;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.kevhauma.finiteworld.shape.Circle;
import io.github.kevhauma.finiteworld.shape.IslandShape;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

/** EDGE-4: a circle shape gives what the radius-only nodes gave, across the band and past the outline. */
class CircleMatchesRadiusTest {
	private static final float RADIUS = 4000.0F;
	private static final IslandShape CIRCLE = new Circle(RADIUS);
	private static final int SEA_LEVEL = 63;

	@BeforeAll
	static void bootstrap() {
		// Loading the density function classes reads vanilla registries.
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void falloffMatchesTheRadiusFalloff() {
		for (int x = 2800; x <= 5200; x += 7) {
			for (int z : new int[] {0, 333, 1200, 2500}) {
				for (float band : new float[] {200.0F, 350.0F, 500.0F}) {
					for (float inset : new float[] {0.0F, 120.5F, 300.0F}) {
						for (float c = -1.5F; c <= 1.5F; c += 0.1F) {
							double distance = Math.sqrt((double) x * x + (double) z * z);
							assertEquals(radiusApply(c, distance + inset, RADIUS, band), EdgeFalloff.apply(c, CIRCLE.inland(x, z) - inset, band), 1e-6F,
								"x=" + x + " z=" + z + " band=" + band + " inset=" + inset + " c=" + c);
						}
					}
				}
			}
		}
	}

	@Test
	void capMatchesTheRadiusCap() {
		for (int x = 3900; x <= 4100; x++) {
			for (int z : new int[] {0, 1, 17, 280, 2400}) {
				for (int y : new int[] {SEA_LEVEL - 1, SEA_LEVEL, 200}) {
					boolean radiusCap = y >= SEA_LEVEL && (double) x * x + (double) z * z > (double) RADIUS * RADIUS;
					assertEquals(radiusCap, EdgeCapDensityFunction.capped(x, y, z, CIRCLE, SEA_LEVEL), "x=" + x + " y=" + y + " z=" + z);
				}
			}
		}
		// (2400, 3200) lies exactly on the radius: not capped, as before.
		assertEquals(false, EdgeCapDensityFunction.capped(2400, SEA_LEVEL, 3200, CIRCLE, SEA_LEVEL));
	}

	/** EdgeFalloff.apply before EDGE-4 (71e8be2), on the distance from the origin. */
	private static float radiusApply(float continentalness, double distance, float radius, float band) {
		float t = (float) Math.clamp((distance - (radius - band)) / band, 0.0, 1.0);
		t = t * t * (3.0F - 2.0F * t);
		if (t == 0.0F) {
			return continentalness;
		}
		float ocean = EdgeFalloff.ocean(continentalness);
		return t == 1.0F ? ocean : continentalness + t * (ocean - continentalness);
	}
}
