package io.github.kevhauma.finiteworld.shape;

import io.github.kevhauma.finiteworld.shape.ShapeKind.Size;

import java.util.List;
import java.util.Optional;

import com.mojang.serialization.DataResult;

/**
 * A crescent with its bay opening north: a circle of {@code radius} with a circle of the same radius bitten out
 * {@code width} further north, tips rounded like the rectangle's corners: {@code {"shape":"crescent","radius":8000,"width":6000}}.
 * {@code width} is the land's thickness at the back (south), from {@link IslandShape#THINNEST} to {@code radius}; it may be left
 * out for {@link #WIDTH}. The origin sits in the middle of the back, so the crescent holds a circle of half the width around
 * it, and spawn, vanilla's first stronghold ring and the anchors work as on a circle.
 */
public record Crescent(float radius, float width) implements IslandShape {
	/** The width when none is saved or given: the thinnest. */
	public static final float WIDTH = THINNEST;
	public static final ShapeKind<Crescent> KIND = new ShapeKind<>("crescent", Crescent.class,
		List.of(new Size("radius", "radius"), new Size("width", "width", Optional.of(WIDTH), Optional.of(WIDTH))),
		sizes -> of(sizes.get(0), sizes.get(1)), crescent -> List.of(crescent.radius, crescent.width));

	/** A crescent whose width is from {@link IslandShape#THINNEST} to its radius. */
	private static DataResult<Crescent> of(float radius, float width) {
		return width < THINNEST
			? DataResult.error(() -> "crescent width " + (int) width + " is under " + (int) THINNEST)
			: width > radius
			? DataResult.error(() -> "crescent width " + (int) width + " is over its radius " + (int) radius)
			: DataResult.success(new Crescent(radius, width));
	}

	/**
	 * Inigo Quilez's exact moon distance (sdMoon) for the sharp crescent {@link Rectangle#CORNER} smaller, grown back by that
	 * much: the outer circle shrinks by it and the bite grows by it. Measured from the outer circle's centre, u north, v sideways.
	 */
	@Override
	public double inland(double x, double z) {
		double corner = Rectangle.CORNER;
		double ra = this.radius - corner;
		double rb = this.radius + corner;
		double d = this.width;
		double u = -z - (this.radius - d / 2.0);
		double v = Math.abs(x);
		// (a, b): the sharp tip, where the two circles meet.
		double a = (ra * ra - rb * rb + d * d) / (2.0 * d);
		double b = Math.sqrt(Math.max(ra * ra - a * a, 0.0));
		double outside = u * b - v * a > d * Math.max(b - v, 0.0)
			? Math.hypot(u - a, v - b)
			: Math.max(Math.hypot(u, v) - ra, rb - Math.hypot(u - d, v));
		return corner - outside;
	}

	@Override
	public double leastInland(double x0, double z0, double x1, double z1) {
		return IslandShape.nearCentre(this, x0, z0, x1, z1);
	}

	/** The outer circle's radius; neither the tips nor the back reach farther, as the width is at most the radius. */
	@Override
	public float halfX() {
		return this.radius;
	}

	@Override
	public float halfZ() {
		return this.radius;
	}

	@Override
	public float minSize() {
		return this.width / 2.0F;
	}

	@Override
	public ShapeKind<?> kind() {
		return KIND;
	}

	/** "crescent 8000/6000", radius first. */
	@Override
	public String toString() {
		return "crescent " + (int) this.radius + "/" + (int) this.width;
	}
}
