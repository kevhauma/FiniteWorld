package io.github.kevhauma.finiteworld.shape;

import io.github.kevhauma.finiteworld.shape.ShapeKind.Size;

import java.util.List;

import com.mojang.serialization.DataResult;

/**
 * An equilateral triangle pointing north, {@code radius} from the centre to each side (its inscribed circle), corners rounded
 * like the rectangle's: {@code {"shape":"triangle","radius":3000}}. Centred on its centroid, so it reaches farther north (the
 * apex) than south (the base).
 */
public record Triangle(float radius) implements IslandShape {
	public static final ShapeKind<Triangle> KIND = new ShapeKind<>("triangle", Triangle.class, List.of(new Size("radius", "radius")),
		sizes -> DataResult.success(new Triangle(sizes.getFirst())), triangle -> List.of(triangle.radius));
	private static final double K = Math.sqrt(3.0);

	/** The sharp triangle {@link Rectangle#CORNER} smaller, grown back by that much: minus a rounded triangle's signed distance. */
	@Override
	public double inland(double x, double z) {
		double half = (this.radius - Rectangle.CORNER) * K; // half the sharp triangle's side
		double px = Math.abs(x) - half;
		double pz = half / K - z; // up is north; 0 on the base's line
		if (px + K * pz > 0.0) { // nearer the slanted side than the base: rotate it onto the base
			double rx = (px - K * pz) / 2.0;
			pz = (-K * px - pz) / 2.0;
			px = rx;
		}
		px -= Math.clamp(px, -2.0 * half, 0.0);
		return Rectangle.CORNER + Math.hypot(px, pz) * Math.signum(pz);
	}

	/** Half the base, plus the rounded corner. */
	@Override
	public float halfX() {
		return (float) ((this.radius - Rectangle.CORNER) * K + Rectangle.CORNER);
	}

	/** Centre to the apex, plus the rounded corner; the base is only {@code radius} south. */
	@Override
	public float halfZ() {
		return 2.0F * (this.radius - Rectangle.CORNER) + Rectangle.CORNER;
	}

	@Override
	public float minSize() {
		return this.radius;
	}

	@Override
	public ShapeKind<?> kind() {
		return KIND;
	}

	/** "triangle 3000". */
	@Override
	public String toString() {
		return "triangle " + (int) this.radius;
	}
}
