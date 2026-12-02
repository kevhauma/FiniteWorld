package io.github.kevhauma.finiteworld;

import io.github.kevhauma.finiteworld.anchor.AnchorDensityFunction;
import io.github.kevhauma.finiteworld.anchor.AnchorPlanFunction;
import io.github.kevhauma.finiteworld.anchor.InlandOceans;
import io.github.kevhauma.finiteworld.edge.EdgeCapDensityFunction;
import io.github.kevhauma.finiteworld.edge.EdgeDensityFunction;
import io.github.kevhauma.finiteworld.shape.IslandShape;
import io.github.kevhauma.finiteworld.shape.ShapeKind;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.SpawnTargetPoint;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;
import net.minecraft.world.level.levelgen.densityfunction.DfRewriteRule;

/**
 * The island's size and shape, chosen once at world creation (UI-1, EDGE-4). The {@link IslandShape} lives inline in
 * every {@code finiteworld:edge}, {@code finiteworld:edge_cap} and {@code finiteworld:anchor_plan} node; a new shape
 * rewrites those nodes, which inlines them (and the path to them) into the noise settings, so the world's saved
 * generator settings carry the shape itself.
 * <p>
 * The node types use {@link IslandShape#CODEC}, which checks the limits here, and this class imports them back:
 * accepted, so the limits, parsing and rewrite of the one setting stay in one place.
 */
public final class FiniteRadius {
	/** Every size number of a shape is in [MIN, MAX]: a datapack or edited level.dat outside it fails to load. */
	public static final int MIN = 3000;
	// Planning cost grows with the area (about 0.3 s at radius 4,000), so 20,000 keeps world creation to seconds.
	public static final int MAX = 20000;

	private FiniteRadius() {
	}

	/** The radius typed into the field or the server config, if it is a whole number in [MIN, MAX]. */
	public static OptionalInt parse(String text) {
		try {
			int radius = Integer.parseInt(text.strip());
			return radius >= MIN && radius <= MAX ? OptionalInt.of(radius) : OptionalInt.empty();
		} catch (NumberFormatException e) {
			return OptionalInt.empty();
		}
	}

	/** The shape of a Finite overworld (its final density's {@code finiteworld:edge_cap}), empty for any other generator. */
	public static Optional<IslandShape> of(WorldDimensions dimensions) {
		return dimensions.overworld() instanceof NoiseBasedChunkGenerator generator ? of(generator.generatorSettings().value()) : Optional.empty();
	}

	public static Optional<IslandShape> of(NoiseGeneratorSettings settings) {
		return DfRewriteRule.INLINE_REFERENCE.rewrite(settings.noiseRouter().finalDensity()) instanceof EdgeCapDensityFunction cap
			? Optional.of(cap.shape())
			: Optional.empty();
	}

	/** The inland oceans of a Finite overworld (its continentalness {@code finiteworld:anchor}), empty for any other generator. */
	public static Optional<InlandOceans> inlandOceans(WorldDimensions dimensions) {
		return dimensions.overworld() instanceof NoiseBasedChunkGenerator generator ? inlandOceans(generator.generatorSettings().value()) : Optional.empty();
	}

	public static Optional<InlandOceans> inlandOceans(NoiseGeneratorSettings settings) {
		List<InlandOceans> found = new ArrayList<>();
		new DfRewriteRule() {
			@Override
			public DensityFunction rewrite(DensityFunction function) {
				if (function instanceof AnchorDensityFunction anchor && anchor.parameter() == AnchorDensityFunction.Parameter.CONTINENTS) {
					found.add(anchor.inlandOceans());
				}
				return function.rewriteChildren(this);
			}
		}.rewrite(settings.noiseRouter().continents());
		return found.stream().findFirst();
	}

	/** The dimensions with the Finite overworld in this shape, held directly so it is saved with the world. */
	public static WorldDimensions withShape(WorldDimensions dimensions, HolderLookup.Provider registries, IslandShape shape) {
		return withSettings(dimensions, registries, settings -> withShape(settings, shape));
	}

	/** The dimensions with the Finite overworld's continentalness {@code finiteworld:anchor} at these inland oceans, saved with the world. */
	public static WorldDimensions withInlandOceans(WorldDimensions dimensions, HolderLookup.Provider registries, InlandOceans oceans) {
		return withSettings(dimensions, registries, settings -> withInlandOceans(settings, oceans));
	}

	public static NoiseGeneratorSettings withInlandOceans(NoiseGeneratorSettings settings, InlandOceans oceans) {
		return rewrite(settings, rule(oceans));
	}

	private static WorldDimensions withSettings(WorldDimensions dimensions, HolderLookup.Provider registries, UnaryOperator<NoiseGeneratorSettings> change) {
		NoiseBasedChunkGenerator overworld = (NoiseBasedChunkGenerator) dimensions.overworld();
		NoiseGeneratorSettings settings = change.apply(overworld.generatorSettings().value());
		return dimensions.replaceOverworldGenerator(registries, new NoiseBasedChunkGenerator(overworld.getBiomeSource(), Holder.direct(settings)));
	}

	/** Dedicated servers: {@code "inland_oceans"} in {@code generator-settings} is {@code normal}, {@code fewer} or {@code none}; a bad value is logged and ignored. */
	public static WorldDimensions withConfiguredInlandOceans(WorldDimensions dimensions, HolderLookup.Provider registries, JsonObject config) {
		JsonElement value = config.get("inland_oceans");
		if (value == null || inlandOceans(dimensions).isEmpty()) {
			return dimensions;
		}
		return InlandOceans.CODEC.parse(JsonOps.INSTANCE, value)
			.resultOrPartial(error -> FiniteWorld.LOGGER.error("generator-settings {}: {}; keeping {}", config, error, inlandOceans(dimensions).orElseThrow()))
			.map(oceans -> withInlandOceans(dimensions, registries, oceans))
			.orElse(dimensions);
	}

	/**
	 * Dedicated servers: {@code level-type=finiteworld:finite} with a shape in {@code generator-settings} (see {@link #parseShape}).
	 * Without any shape key the preset's shape stays; like vanilla's Superflat settings, a bad value is logged and the preset's shape kept.
	 */
	public static WorldDimensions withConfiguredShape(WorldDimensions dimensions, HolderLookup.Provider registries, JsonObject config) {
		if (ShapeKind.keys().noneMatch(config::has) || of(dimensions).isEmpty()) {
			return dimensions;
		}
		return parseShape(config)
			.resultOrPartial(error -> FiniteWorld.LOGGER.error("generator-settings {}: {}; keeping {}", config, error, of(dimensions).orElseThrow()))
			.map(shape -> withShape(dimensions, registries, shape))
			.orElse(dimensions);
	}

	/**
	 * A shape from {@code generator-settings}: {@code shape} names its {@link ShapeKind} (the circle when left out, as
	 * {@code {"radius":5000}}; {@code "square"} makes an equal rectangle) and each size is a key of that kind, e.g.
	 * {@code {"shape":"rectangle","radius_x":3000,"radius_z":5000}}. Every size is a whole number in [MIN, MAX], as
	 * {@link #parse} reads it, and the kind checks its own rule.
	 */
	public static DataResult<IslandShape> parseShape(JsonObject config) {
		JsonElement kind = config.get("shape");
		return (kind == null ? DataResult.success(ShapeKind.all().getFirst()) : ShapeKind.named(kind.isJsonPrimitive() ? kind.getAsString() : kind.toString()))
			.flatMap(shape -> shape.parse(name -> config.has(name) ? Optional.of(size(config, name)) : Optional.empty()));
	}

	private static DataResult<Float> size(JsonObject config, String name) {
		JsonElement value = config.get(name);
		OptionalInt size = value != null && value.isJsonPrimitive() ? parse(value.getAsString()) : OptionalInt.empty();
		return size.isPresent()
			? DataResult.success((float) size.getAsInt())
			: DataResult.error(() -> value == null ? name + " is missing" : name + " " + value + " is not a whole number from " + MIN + " to " + MAX);
	}

	/**
	 * The settings with every shape node in this shape.
	 * {@code spawn_target} only holds references, so it is left alone (see {@link #withShape(List, IslandShape)}).
	 */
	public static NoiseGeneratorSettings withShape(NoiseGeneratorSettings settings, IslandShape shape) {
		return rewrite(settings, rule(shape));
	}

	private static NoiseGeneratorSettings rewrite(NoiseGeneratorSettings settings, DfRewriteRule rule) {
		NoiseRouter r = settings.noiseRouter();
		NoiseRouter router = new NoiseRouter(rule.rewrite(r.temperature()), rule.rewrite(r.vegetation()), rule.rewrite(r.continents()),
			rule.rewrite(r.erosion()), rule.rewrite(r.depth()), rule.rewrite(r.ridges()), rule.rewrite(r.chunkSurfaceLevel()), rule.rewrite(r.finalDensity()));
		Optional<Aquifer.Config> aquifers = settings.aquifers().map(a -> new Aquifer.Config(rule.rewrite(a.barrierNoise()),
			rule.rewrite(a.fluidLevelFloodednessNoise()),
			rule.rewrite(a.fluidLevelSpreadNoise()), rule.rewrite(a.lavaNoise()), rule.rewrite(a.exclusion()), rule.rewrite(a.surfaceLevel())));
		NoiseGeneratorSettings.DebugFunctions debug = new NoiseGeneratorSettings.DebugFunctions(settings.debugFunctions().functions().stream()
			.map(entry -> new NoiseGeneratorSettings.DebugFunctionEntry(entry.label(), rule.rewrite(entry.function())))
			.toList());
		return new NoiseGeneratorSettings(settings.noiseSettings(), settings.defaultBlock(), settings.defaultFluid(), router, settings.materialRule(),
			settings.spawnTarget(), settings.seaLevel(), settings.disableMobGeneration(), aquifers, settings.useLegacyRandomSource(), debug);
	}

	/**
	 * The spawn targets with their functions in this shape, for the spawn search only: they must stay references to be saved.
	 * Without this the search would compile the registry's radius-4,000 anchor plan first, and the world would keep it.
	 */
	public static List<SpawnTargetPoint> withShape(List<SpawnTargetPoint> targets, IslandShape shape) {
		DfRewriteRule rule = rule(shape);
		return targets.stream()
			.map(target -> new SpawnTargetPoint(target.parameters().entrySet().stream().collect(Collectors.toMap(entry -> {
				DensityFunction reference = new DensityFunctions.HolderHolder(entry.getKey());
				DensityFunction rewritten = rule.rewrite(reference);
				return rewritten == reference ? entry.getKey() : Holder.direct(rewritten);
			}, Map.Entry::getValue))))
			.toList();
	}

	/** Replaces the shape bottom-up; untouched references stay references, rewritten ones are inlined by {@code HolderHolder}. */
	private static DfRewriteRule rule(IslandShape shape) {
		return new DfRewriteRule() {
			@Override
			public DensityFunction rewrite(DensityFunction function) {
				return switch (function.rewriteChildren(this)) {
					case EdgeDensityFunction e when !e.shape().equals(shape) -> e.withShape(shape);
					case EdgeCapDensityFunction c when !c.shape().equals(shape) -> new EdgeCapDensityFunction(c.input(), shape, c.seaLevel());
					case AnchorPlanFunction p when !p.shape().equals(shape) ->
						new AnchorPlanFunction(shape, p.band(), p.biomes(), p.exclude(), p.temperature(), p.vegetation(), p.continents(), p.erosion(), p.ridges());
					case DensityFunction same -> same;
				};
			}
		};
	}

	private static DfRewriteRule rule(InlandOceans oceans) {
		return new DfRewriteRule() {
			@Override
			public DensityFunction rewrite(DensityFunction function) {
				return switch (function.rewriteChildren(this)) {
					case AnchorDensityFunction a when a.parameter() == AnchorDensityFunction.Parameter.CONTINENTS && a.inlandOceans() != oceans ->
						a.withInlandOceans(oceans);
					case DensityFunction same -> same;
				};
			}
		};
	}
}
