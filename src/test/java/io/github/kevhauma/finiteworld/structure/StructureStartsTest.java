package io.github.kevhauma.finiteworld.structure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.kevhauma.finiteworld.shape.Circle;
import io.github.kevhauma.finiteworld.shape.IslandShape;
import io.github.kevhauma.finiteworld.shape.Rectangle;

import java.util.List;

import org.junit.jupiter.api.Test;

import net.minecraft.world.level.ChunkPos;

class StructureStartsTest {
	private static final IslandShape RECTANGLE = new Rectangle(3000.0F, 20000.0F);

	@Test
	void circleMatchesTheOldDiscTest() {
		for (float radius : List.of(3000.0F, 4000.0F, 3500.5F)) {
			int extent = (int) radius / 16 + 2;
			for (int x = -extent; x <= extent; x++) {
				for (int z = -extent; z <= extent; z++) {
					ChunkPos chunk = new ChunkPos(x, z);
					// The pre-STR-3 test: the chunk's middle within the radius.
					boolean disc = (double) chunk.getMiddleBlockX() * chunk.getMiddleBlockX()
						+ (double) chunk.getMiddleBlockZ() * chunk.getMiddleBlockZ() <= (double) radius * radius;
					assertEquals(disc, StructureStarts.inside(chunk, new Circle(radius)), "chunk " + chunk + " at radius " + radius);
				}
			}
		}
	}

	@Test
	void rectangleCentreAndLongEndAreInside() {
		assertTrue(StructureStarts.inside(new ChunkPos(0, 0), RECTANGLE));
		// Middle z 16,008: far past the inscribed circle, still on the land.
		assertTrue(StructureStarts.inside(new ChunkPos(0, 1000), RECTANGLE));
		assertTrue(StructureStarts.inside(new ChunkPos(0, -1000), RECTANGLE));
	}

	@Test
	void rectangleEdgesAreAtTheirSizes() {
		// East–west at 3,000: middles 2,984 inside, 3,000 on the outline (inside), 3,016 past it.
		assertTrue(StructureStarts.inside(new ChunkPos(186, 0), RECTANGLE));
		assertTrue(StructureStarts.inside(new ChunkPos(187, 0), RECTANGLE));
		assertFalse(StructureStarts.inside(new ChunkPos(188, 0), RECTANGLE));
		assertFalse(StructureStarts.inside(new ChunkPos(-189, 0), RECTANGLE));
		// North–south at 20,000: middles 19,992 inside, 20,008 past it.
		assertTrue(StructureStarts.inside(new ChunkPos(0, 1249), RECTANGLE));
		assertFalse(StructureStarts.inside(new ChunkPos(0, 1250), RECTANGLE));
		assertTrue(StructureStarts.inside(new ChunkPos(0, -1250), RECTANGLE));
		assertFalse(StructureStarts.inside(new ChunkPos(0, -1251), RECTANGLE));
	}

	@Test
	void rectangleCornersFollowTheRoundedArc() {
		// The corner arc is centred on (2,200, 19,200) with radius 800: middle (2,760, 19,768) is 797.6 from it, (2,776, 19,784) 820.3.
		assertTrue(StructureStarts.inside(new ChunkPos(172, 1235), RECTANGLE));
		assertFalse(StructureStarts.inside(new ChunkPos(173, 1236), RECTANGLE));
		assertTrue(StructureStarts.inside(new ChunkPos(-173, -1236), RECTANGLE));
		// Inside the bounding box but past the rounded corner.
		assertFalse(StructureStarts.inside(new ChunkPos(187, 1249), RECTANGLE));
	}
}
