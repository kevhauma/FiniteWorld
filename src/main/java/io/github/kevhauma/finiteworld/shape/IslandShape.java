package io.github.kevhauma.finiteworld.shape;

import io.github.kevhauma.finiteworld.FiniteRadius;

import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;

/**
 * The island's outline (EDGE-4), sized centre to edge. Everything that knows the outline asks it how far inland a
 * column is: positive inside, 0 on the outline, negative past it. Inland changes at most one block per block. For a
 * convex shape inland is a concave function and a box's least inland column is one of its corners ({@link #leastInland});
 * a shape that is not convex overrides that.
 * <p>
 * Each shape is its own record with a {@link ShapeKind} that names it and its sizes; a new shape is a new record listed in
 * {@link ShapeKind#all}. Saved inline in {@code finiteworld:edge}, {@code edge_cap} and {@code anchor_plan} as {@code shape}
 * plus one field per size, e.g. {@code {"shape":"rectangle","radius_x":3000,"radius_z":5000}}; a node without {@code shape}
 * is the first kind, the circle, so radius-only nodes read as before.
 */
public interface IslandShape {
	/**
	 * Each size number is in [MIN, MAX], and each kind checks its own rule (a donut's ring, a crescent's back), so every shape
	 * holds a radius-3,000 circle and its guarantees.
	 */
	MapCodec<IslandShape> CODEC = new MapCodec<>() {
		@Override
		public <T> Stream<T> keys(DynamicOps<T> ops) {
			return ShapeKind.keys().map(ops::createString);
		}

		@Override
		public <T> DataResult<IslandShape> decode(DynamicOps<T> ops, MapLike<T> input) {
			T name = input.get("shape");
			return (name == null ? DataResult.success(ShapeKind.all().getFirst()) : Codec.STRING.parse(ops, name).flatMap(ShapeKind::named))
				.flatMap(kind -> kind.parse(size -> Optional.ofNullable(input.get(size)).map(value -> size(size).parse(ops, value))));
		}

		@Override
		public <T> RecordBuilder<T> encode(IslandShape shape, DynamicOps<T> ops, RecordBuilder<T> prefix) {
			ShapeKind<?> kind = shape.kind();
			if (kind != ShapeKind.all().getFirst()) {
				prefix.add("shape", ops.createString(kind.name()));
			}
			var values = kind.valuesOf(shape);
			IntStream.range(0, values.size()).forEach(i -> prefix.add(kind.sizes().get(i).name(), ops.createFloat(values.get(i))));
			return prefix;
		}
	};

	/** The thinnest donut ring and crescent back: twice MIN, so the land there holds a radius-MIN circle. */
	float THINNEST = 2.0F * FiniteRadius.MIN;

	/** How far inland (x, z) is: its distance to the outline, positive inside. */
	double inland(double x, double z);

	/** At most the least inland column of the box [x0, x1] × [z0, z1]; exactly that for a convex shape: one of its corners. */
	default double leastInland(double x0, double z0, double x1, double z1) {
		return Math.min(Math.min(this.inland(x0, z0), this.inland(x1, z0)), Math.min(this.inland(x0, z1), this.inland(x1, z1)));
	}

	/** Half the width, east–west, of a bounding box centred on the origin. */
	float halfX();

	/** Half the width, north–south, of a bounding box centred on the origin. */
	float halfZ();

	/** The smallest size number: the radius of the largest circle around the origin that the shape holds. */
	default float minSize() {
		return Math.min(this.halfX(), this.halfZ());
	}

	/** Whether you spawn on a small island at the centre, which the anchor planner pins its starter forest to. */
	default boolean starterIsland() {
		return false;
	}

	/** How this shape is saved, typed and shown. */
	ShapeKind<?> kind();

	/** Any shape's box: inland changes at most one block per block, so no column is lower than the centre's minus half the diagonal. */
	static double nearCentre(IslandShape shape, double x0, double z0, double x1, double z1) {
		return shape.inland((x0 + x1) / 2.0, (z0 + z1) / 2.0) - Math.hypot(x1 - x0, z1 - z0) / 2.0;
	}

	private static Codec<Float> size(String name) {
		return Codec.FLOAT.validate(size -> size >= FiniteRadius.MIN && size <= FiniteRadius.MAX
			? DataResult.success(size)
			: DataResult.error(() -> name + " " + size + " is outside " + FiniteRadius.MIN + " to " + FiniteRadius.MAX));
	}
}
