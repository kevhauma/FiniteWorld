package io.github.kevhauma.finiteworld.shape;

import io.github.kevhauma.finiteworld.shape.ShapeKind.Size;

import java.util.List;

import com.mojang.serialization.DataResult;

/** A circle, {@code radius} from the centre to the coast: {@code {"radius":4000}}. */
public record Circle(float radius) implements IslandShape {
	public static final ShapeKind<Circle> KIND = new ShapeKind<>("circle", Circle.class, List.of(new Size("radius", "radius")),
		sizes -> DataResult.success(new Circle(sizes.getFirst())), circle -> List.of(circle.radius));

	@Override
	public double inland(double x, double z) {
		return this.radius - Math.sqrt(x * x + z * z);
	}

	@Override
	public float halfX() {
		return this.radius;
	}

	@Override
	public float halfZ() {
		return this.radius;
	}

	@Override
	public ShapeKind<?> kind() {
		return KIND;
	}

	/** "radius 4000", as the logs said before shapes (the test-server tools match it). */
	@Override
	public String toString() {
		return "radius " + (int) this.radius;
	}
}
