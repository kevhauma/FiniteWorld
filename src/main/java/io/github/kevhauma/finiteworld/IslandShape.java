package io.github.kevhauma.finiteworld;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.util.StringRepresentable;

/**
 * The island's outline (EDGE-4), sized centre to edge. Everything that knows the outline asks it how far inland a
 * column is: positive inside, 0 on the outline, negative past it. Every shape is convex, so inland is a concave
 * function and a box's least inland column is one of its corners ({@link #leastInland}); a shape that is not convex
 * (a donut, a crescent) must override that.
 * <p>
 * Saved inline in {@code finiteworld:edge}, {@code edge_cap} and {@code anchor_plan}: {@code {"radius":4000}} for a
 * circle (a node without {@code shape} is one, so radius-only nodes read as before), and
 * {@code {"shape":"rectangle","radius_x":3000,"radius_z":5000}} for a rectangle, {@code {"shape":"triangle","radius":3000}} for a triangle.
 */
public sealed interface IslandShape {
	/** Each size number is in [MIN, MAX], so every shape holds the radius-3,000 circle and its guarantees. */
	MapCodec<IslandShape> CODEC = RecordCodecBuilder.<Fields>mapCodec(i -> i.group(
			Kind.CODEC.optionalFieldOf("shape", Kind.CIRCLE).forGetter(Fields::kind),
			size("radius").forGetter(Fields::radius),
			size("radius_x").forGetter(Fields::radiusX),
			size("radius_z").forGetter(Fields::radiusZ)
		).apply(i, Fields::new))
		.flatXmap(Fields::shape, shape -> DataResult.success(Fields.of(shape)));

	/** How far inland (x, z) is: its distance to the outline, positive inside. */
	double inland(double x, double z);

	/** The least inland column of the box [x0, x1] × [z0, z1]: one of its corners, for a convex shape. */
	default double leastInland(double x0, double z0, double x1, double z1) {
		return Math.min(Math.min(this.inland(x0, z0), this.inland(x1, z0)), Math.min(this.inland(x0, z1), this.inland(x1, z1)));
	}

	/** Half the bounding box's east–west width. */
	float halfX();

	/** Half the bounding box's north–south width. */
	float halfZ();

	/** The smallest size number: the radius of the largest circle around the origin that the shape holds. */
	default float minSize() {
		return Math.min(this.halfX(), this.halfZ());
	}

	record Circle(float radius) implements IslandShape {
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

		/** "radius 4000", as the logs said before shapes (the test-server tools match it). */
		@Override
		public String toString() {
			return "radius " + (int) this.radius;
		}
	}

	/** {@code radiusX} east–west, {@code radiusZ} north–south; a square has both equal. */
	record Rectangle(float radiusX, float radiusZ) implements IslandShape {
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

		/** "rectangle 3000x5000", east–west first. */
		@Override
		public String toString() {
			return "rectangle " + (int) this.radiusX + "x" + (int) this.radiusZ;
		}
	}

	/**
	 * An equilateral triangle pointing north, {@code radius} from the centre to each side (its inscribed circle), corners rounded
	 * like the rectangle's. Centred on its centroid, so it reaches farther north (the apex) than south (the base).
	 */
	record Triangle(float radius) implements IslandShape {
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

		/** "triangle 3000". */
		@Override
		public String toString() {
			return "triangle " + (int) this.radius;
		}
	}

	private static MapCodec<Optional<Float>> size(String name) {
		return Codec.FLOAT.validate(size -> size >= FiniteRadius.MIN && size <= FiniteRadius.MAX
				? DataResult.success(size)
				: DataResult.error(() -> name + " " + size + " is outside " + FiniteRadius.MIN + " to " + FiniteRadius.MAX))
			.optionalFieldOf(name);
	}

	enum Kind implements StringRepresentable {
		CIRCLE("circle"), RECTANGLE("rectangle"), TRIANGLE("triangle");

		static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
		private final String name;

		Kind(String name) {
			this.name = name;
		}

		@Override
		public String getSerializedName() {
			return this.name;
		}
	}

	/** The saved fields, every size optional: which ones a shape needs depends on {@code shape}. */
	record Fields(Kind kind, Optional<Float> radius, Optional<Float> radiusX, Optional<Float> radiusZ) {
		static Fields of(IslandShape shape) {
			return switch (shape) {
				case Circle c -> new Fields(Kind.CIRCLE, Optional.of(c.radius()), Optional.empty(), Optional.empty());
				case Rectangle r -> new Fields(Kind.RECTANGLE, Optional.empty(), Optional.of(r.radiusX()), Optional.of(r.radiusZ()));
				case Triangle t -> new Fields(Kind.TRIANGLE, Optional.of(t.radius()), Optional.empty(), Optional.empty());
			};
		}

		DataResult<IslandShape> shape() {
			return switch (this.kind) {
				case CIRCLE -> this.radius.<DataResult<IslandShape>>map(r -> DataResult.success(new Circle(r)))
					.orElseGet(() -> DataResult.error(() -> "circle needs radius"));
				case RECTANGLE -> this.radiusX.isPresent() && this.radiusZ.isPresent()
					? DataResult.success(new Rectangle(this.radiusX.get(), this.radiusZ.get()))
					: DataResult.error(() -> "rectangle needs radius_x and radius_z");
				case TRIANGLE -> this.radius.<DataResult<IslandShape>>map(r -> DataResult.success(new Triangle(r)))
					.orElseGet(() -> DataResult.error(() -> "triangle needs radius"));
			};
		}
	}
}
