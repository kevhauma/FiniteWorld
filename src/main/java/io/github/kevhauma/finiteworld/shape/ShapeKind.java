package io.github.kevhauma.finiteworld.shape;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

import com.mojang.serialization.DataResult;

/**
 * One kind of island shape, as it is saved, typed into {@code generator-settings} and chosen on the Customize screen: its
 * name, its sizes in order, how to build a shape from them (checking the kind's own rule) and how to read them back.
 * Several kinds may build the same record: Square builds an equal {@link Rectangle}.
 */
public record ShapeKind<S extends IslandShape>(String name, Class<S> type, List<Size> sizes, Function<List<Float>, DataResult<S>> make,
	Function<S, List<Float>> values) {
	/** Every kind, in the Customize screen's order; the first is the one a node without {@code shape} means. Add a new shape here. */
	public static List<ShapeKind<?>> all() {
		return All.KINDS;
	}

	public static DataResult<ShapeKind<?>> named(String name) {
		List<String> names = all().stream().map(ShapeKind::name).toList();
		return all().stream().filter(kind -> kind.name.equals(name)).findFirst().<DataResult<ShapeKind<?>>>map(DataResult::success)
			.orElseGet(() -> DataResult.error(() -> "unknown shape " + name + ", expected "
				+ String.join(", ", names.subList(0, names.size() - 1)) + " or " + names.getLast()));
	}

	/** Every key a shape is saved or typed with: {@code shape} and each size's name. */
	public static Stream<String> keys() {
		return Stream.concat(Stream.of("shape"), all().stream().flatMap(kind -> kind.sizes.stream()).map(Size::name)).distinct();
	}

	/** The shape from its sizes, each looked up by name (empty when absent: the size's fallback, or an error naming it). */
	public DataResult<IslandShape> parse(Function<String, Optional<DataResult<Float>>> lookup) {
		List<DataResult<Float>> values = this.sizes.stream()
			.map(size -> lookup.apply(size.name).or(() -> size.fallback.map(DataResult::success))
				.orElseGet(() -> DataResult.error(() -> size.name + " is missing")))
			.toList();
		return values.stream().filter(DataResult::isError).findFirst()
			.map(error -> DataResult.<IslandShape>error(() -> error.error().orElseThrow().message()))
			.orElseGet(() -> this.make.apply(values.stream().map(DataResult::getOrThrow).toList()).map(shape -> shape));
	}

	/** The shape's sizes, in this kind's order; the shape must be this kind's record. */
	public List<Float> valuesOf(IslandShape shape) {
		return this.values.apply(this.type.cast(shape));
	}

	/** Whether this kind describes the shape: it is this kind's record, and building it back from its sizes gives the same shape. */
	public boolean describes(IslandShape shape) {
		return this.type.isInstance(shape) && this.make.apply(this.valuesOf(shape)).result().filter(shape::equals).isPresent();
	}

	/**
	 * One size: saved and typed as {@code name}, labelled on the Customize screen by {@code createWorld.customize.finiteworld.<label>}.
	 * {@code fallback} is the size when none is given; {@code start} is what the field shows on switching to this kind
	 * (none: the first field's number).
	 */
	public record Size(String name, String label, Optional<Float> fallback, Optional<Float> start) {
		public Size(String name, String label) {
			this(name, label, Optional.empty(), Optional.empty());
		}
	}

	// A holder, so a shape's KIND can be built while its class initialises without reading this list half-built.
	private static final class All {
		static final List<ShapeKind<?>> KINDS = List.of(Circle.KIND, Rectangle.SQUARE, Rectangle.KIND, Triangle.KIND, Donut.KIND, Crescent.KIND);
	}
}
