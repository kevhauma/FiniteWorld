package io.github.kevhauma.finiteworld.shape;

import io.github.kevhauma.finiteworld.FiniteRadius;
import io.github.kevhauma.finiteworld.shape.ShapeKind.Size;

import java.util.List;
import java.util.Optional;

import com.mojang.serialization.DataResult;

/**
 * A ring of land around a lagoon, with a small starter island in the middle where you spawn (the anchor planner gives it a
 * forest, so a boat can always be built): {@code {"shape":"donut","radius":9000,"inner_radius":3000}}. {@code radius} is the
 * ring's outer edge and {@code innerRadius} the lagoon's, both from the centre; the ring is at least {@link IslandShape#THINNEST}
 * wide. Vanilla's stronghold rings repeat every 3,072 blocks and are each 1,280 wide, so the ring always has one whole
 * stronghold ring under it, at least 824 blocks from either coast.
 */
public record Donut(float radius, float innerRadius) implements IslandShape {
	public static final ShapeKind<Donut> KIND = new ShapeKind<>("donut", Donut.class,
		List.of(new Size("radius", "outer_radius"), new Size("inner_radius", "inner_radius", Optional.empty(), Optional.of((float) FiniteRadius.MIN))),
		sizes -> of(sizes.get(0), sizes.get(1)), donut -> List.of(donut.radius, donut.innerRadius));
	// band + outline_depth (800) plus an anchor's reach (192), so the forest anchored at the centre is never faded into the sea.
	public static final float STARTER = 1000.0F;

	/** A donut whose ring is at least {@link IslandShape#THINNEST} wide. */
	private static DataResult<Donut> of(float radius, float innerRadius) {
		return radius - innerRadius >= THINNEST
			? DataResult.success(new Donut(radius, innerRadius))
			: DataResult.error(() -> "donut ring from " + (int) innerRadius + " to " + (int) radius + " is narrower than " + (int) THINNEST);
	}

	/** The starter island or the ring, whichever is deeper inland. */
	@Override
	public double inland(double x, double z) {
		double d = Math.hypot(x, z);
		return Math.max(STARTER - d, Math.min(this.radius - d, d - this.innerRadius));
	}

	@Override
	public double leastInland(double x0, double z0, double x1, double z1) {
		return IslandShape.nearCentre(this, x0, z0, x1, z1);
	}

	@Override
	public float halfX() {
		return this.radius;
	}

	@Override
	public float halfZ() {
		return this.radius;
	}

	/** The starter island: the largest circle around the origin the donut holds. */
	@Override
	public float minSize() {
		return STARTER;
	}

	@Override
	public boolean starterIsland() {
		return true;
	}

	@Override
	public ShapeKind<?> kind() {
		return KIND;
	}

	/** "donut 9000/3000", outer edge first. */
	@Override
	public String toString() {
		return "donut " + (int) this.radius + "/" + (int) this.innerRadius;
	}
}
