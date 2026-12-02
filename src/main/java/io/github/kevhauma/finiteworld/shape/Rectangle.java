package io.github.kevhauma.finiteworld.shape;

import io.github.kevhauma.finiteworld.shape.ShapeKind.Size;

import java.util.List;

import com.mojang.serialization.DataResult;

/**
 * {@code radiusX} east–west, {@code radiusZ} north–south: {@code {"shape":"rectangle","radius_x":3000,"radius_z":5000}}.
 * A square has both equal; it is typed as {@code {"shape":"square","radius":4000}} and saved as a rectangle.
 */
public record Rectangle(float radiusX, float radiusZ) implements IslandShape {
	public static final ShapeKind<Rectangle> KIND = new ShapeKind<>("rectangle", Rectangle.class,
		List.of(new Size("radius_x", "east_west"), new Size("radius_z", "north_south")),
		sizes -> DataResult.success(new Rectangle(sizes.get(0), sizes.get(1))), rectangle -> List.of(rectangle.radiusX, rectangle.radiusZ));
	public static final ShapeKind<Rectangle> SQUARE = new ShapeKind<>("square", Rectangle.class, List.of(new Size("radius", "size")),
		sizes -> DataResult.success(new Rectangle(sizes.getFirst(), sizes.getFirst())), square -> List.of(square.radiusX));

	// shortcut: fixed to the preset's band + outline_depth (500 + 300), the deepest the coast sits, so no band edge has a
	// sharp corner; a datapack with a deeper coast gets one on the band's inner edge (looks only). Take it from the edge node if that matters.
	static final float CORNER = 800.0F;

	/** Minus the rounded box's signed distance (corner radius {@link #CORNER}), centred on the origin. */
	@Override
	public double inland(double x, double z) {
		double qx = Math.abs(x) - (this.radiusX - CORNER);
		double qz = Math.abs(z) - (this.radiusZ - CORNER);
		double outside = Math.hypot(Math.max(qx, 0.0), Math.max(qz, 0.0)) + Math.min(Math.max(qx, qz), 0.0);
		return CORNER - outside;
	}

	@Override
	public float halfX() {
		return this.radiusX;
	}

	@Override
	public float halfZ() {
		return this.radiusZ;
	}

	@Override
	public ShapeKind<?> kind() {
		return KIND;
	}

	/** "rectangle 3000x5000", east–west first. */
	@Override
	public String toString() {
		return "rectangle " + (int) this.radiusX + "x" + (int) this.radiusZ;
	}
}
