package io.github.kevhauma.finiteworld.anchor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class InlandOceansTest {
	// OverworldBiomeBuilder (26.3) continentalness bounds.
	private static final float COAST_MIN = -0.19F;
	private static final float INLAND_MIN = -0.11F;

	@Test
	void liftsOnlyOceanAndCoastOutsideAnchors() {
		for (float c = -1.5F; c <= 1.5F; c += 0.01F) {
			for (InlandOceans oceans : InlandOceans.values()) {
				float land = oceans.land(c, 0.0F);
				assertTrue(c >= InlandOceans.LAND_FLOOR ? land == c : land >= c && land <= InlandOceans.LAND_FLOOR + 1e-6F,oceans + " c=" + c + " -> " + land);
				// an anchor's centre keeps the climate its offset was planned from
				assertEquals(c, oceans.land(c, 1.0F), oceans + " at an anchor centre, c=" + c);
			}
			assertEquals(c, InlandOceans.NORMAL.land(c, 0.0F));
			assertTrue(InlandOceans.NONE.land(c, 0.0F) > INLAND_MIN, "none leaves ocean or coast at c=" + c);
		}
		// fewer keeps only the deepest ocean
		assertTrue(InlandOceans.FEWER.land(-1.0F, 0.0F) < COAST_MIN);
		assertTrue(InlandOceans.FEWER.land(-0.4F, 0.0F) >= COAST_MIN);
	}
}
