package io.github.kevhauma.finiteworld.anchor;

import io.github.kevhauma.finiteworld.FiniteWorld;
import io.github.kevhauma.finiteworld.IslandShape;
import io.github.kevhauma.finiteworld.anchor.AnchorPlanner.AnchorPlan;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.util.concurrent.UncheckedExecutionException;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.codec.RegistryCodecs;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.Interval;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.DfRewriteRule;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

/**
 * {@code finiteworld:anchor_plan}: the world's anchor plan, shared by every {@code finiteworld:anchor}
 * node that references it. The children are the vanilla climate <em>without</em> anchors, so the
 * planner never reads its own output. Compiling it with a {@code RandomState}'s context seeds those
 * children; the plan is computed on the first compile and reused for every later one with the same
 * context. It samples as 0: only its {@link Sampler#plan()} is used.
 * <p>
 * The checklist is the {@code biomes} parameter list (vanilla's {@code minecraft:overworld}) minus the
 * {@code exclude} biomes ({@code #minecraft:is_ocean}); the codec resolves both from the registries at
 * datapack load, so nothing is hardcoded.
 * <p>
 * The island's outline is inline ({@link IslandShape}); until ANC-4 the planner works in the shape's largest circle
 * around the origin ({@link IslandShape#minSize()}), which is the shape itself for a circle.
 */
public record AnchorPlanFunction(
	IslandShape shape, float band, Holder<MultiNoiseBiomeSourceParameterList> biomes, HolderSet<Biome> exclude,
		DensityFunction temperature, DensityFunction vegetation, DensityFunction continents, DensityFunction erosion, DensityFunction ridges
) implements DensityFunction {
	// Coarse grid step in blocks; the planner refines near the chosen spots.
	static final int STEP = 64;
	// Vanilla's coast ends here (OverworldBiomeBuilder's near-inland start). Coast terrain sits at sea level, so an anchor
	// steered into a coast box can leave a biome with no ground above the sea (a desert with no room for its pyramid).
	private static final float INLAND = -0.11F;
	// RandomState makes one CompileContext and compiles every function with it, so the context identifies the world.
	// Weak (identity) keys drop the plan when the RandomState is collected; the plan holds no reference back.
	// shortcut: one plan per world, from whichever anchor_plan node compiles first; key on the node too if a world ever holds two.
	private static final Cache<CompileContext, AnchorPlan> PLANS = CacheBuilder.newBuilder().weakKeys().recordStats().build();

	public static final MapCodec<AnchorPlanFunction> CODEC = RecordCodecBuilder.<AnchorPlanFunction>mapCodec(i -> i.group(
			IslandShape.CODEC.forGetter(AnchorPlanFunction::shape),
			ExtraCodecs.POSITIVE_FLOAT.fieldOf("band").forGetter(AnchorPlanFunction::band),
			MultiNoiseBiomeSourceParameterList.CODEC.fieldOf("biomes").forGetter(AnchorPlanFunction::biomes),
			RegistryCodecs.holderSet(Registries.BIOME).fieldOf("exclude").forGetter(AnchorPlanFunction::exclude),
			DensityFunction.CODEC.fieldOf("temperature").forGetter(AnchorPlanFunction::temperature),
			DensityFunction.CODEC.fieldOf("vegetation").forGetter(AnchorPlanFunction::vegetation),
			DensityFunction.CODEC.fieldOf("continents").forGetter(AnchorPlanFunction::continents),
			DensityFunction.CODEC.fieldOf("erosion").forGetter(AnchorPlanFunction::erosion),
			DensityFunction.CODEC.fieldOf("ridges").forGetter(AnchorPlanFunction::ridges)
		)
		.apply(i, AnchorPlanFunction::new))
		.validate(AnchorPlanFunction::validate);

	/** Rejects a band that leaves no room for one anchor disc inside the shape's smallest size. */
	static DataResult<AnchorPlanFunction> validate(AnchorPlanFunction plan) {
		return plan.band > plan.shape.minSize() - AnchorPlanner.ANCHOR_RADIUS
			? DataResult.error(() -> "band (" + plan.band + ") must leave room for an anchor (" + AnchorPlanner.ANCHOR_RADIUS + ") inside the smallest size (" + plan.shape.minSize() + ")")
			: DataResult.success(plan);
	}

	/** How many plans have been computed in this JVM (one per Finite world load); failed plans don't count. */
	public static long plansComputed() {
		return PLANS.stats().loadSuccessCount();
	}

	/**
	 * The plan of the world (RandomState) these settings belong to, read through the settings' own plan node;
	 * empty without one (Default worlds), which plans nothing.
	 */
	public static Optional<AnchorPlan> planOf(RandomState random, NoiseGeneratorSettings settings) {
		List<AnchorPlanFunction> found = new ArrayList<>();
		new DfRewriteRule() {
			@Override
			public DensityFunction rewrite(DensityFunction function) {
				if (function instanceof AnchorPlanFunction plan) {
					found.add(plan);
				}
				return function.rewriteChildren(this);
			}
		}.rewrite(settings.noiseRouter().temperature());
		return found.stream().findFirst().map(node -> ((Sampler) random.getSampler(node)).plan());
	}

	@Override
	public Sampler compileSampler(final DensityFunction.CompileContext context) {
		try {
			return new Sampler(PLANS.get(context, () -> this.plan(context)));
		} catch (ExecutionException | UncheckedExecutionException e) {
			// The planner throws unchecked exceptions, which Guava wraps in UncheckedExecutionException.
			throw new IllegalStateException("Anchor planning failed", e.getCause());
		}
	}

	private AnchorPlan plan(final DensityFunction.CompileContext context) {
		long start = System.nanoTime();
		// Climate noises are 2D (y_scale 0), so y = 0 serves every height.
		List<AnchorPlanner.Climate> climate = List.of(this.temperature, this.vegetation, this.continents, this.erosion, this.ridges).stream()
			.map(function -> function.compileSampler(context))
			.<AnchorPlanner.Climate>map(sampler -> (x, z) -> sampler.sampleValue(SamplerContext.EMPTY_UNCACHED, x, 0, z))
			.toList();
		List<AnchorPlanner.Biome> checklist = this.checklist();
		FiniteWorld.LOGGER.debug("Checklist from {} minus {}: {} biomes, {} boxes: {}",
			this.biomes.getRegisteredName(), this.exclude.unwrapKey().map(tag -> "#" + tag.location()).orElse("a biome list"),
			checklist.size(), checklist.stream().mapToInt(biome -> biome.boxes().size()).sum(), checklist.stream().map(AnchorPlanner.Biome::id).toList());
		AnchorPlan plan = AnchorPlanner.plan(climate, checklist, this.shape.minSize(), this.band, STEP);
		// The hash is stable across runs (records of ints, floats and strings), so restarts and servers can be compared from the log.
		FiniteWorld.LOGGER.info("Planned {} anchors for {} band {}: {} grid points (step {}) in {} ms, plan hash {}",
			plan.anchors().size(), this.shape, (int) this.band, plan.gridPoints(), STEP, (System.nanoTime() - start) / 1_000_000, plan.hashCode());
		return plan;
	}

	/**
	 * One entry per biome in parameter-list order, with its distinct boxes cut to inland where it has any
	 * (depth and offset dropped: the planner steers the 2D climate).
	 */
	List<AnchorPlanner.Biome> checklist() {
		return this.biomes.value().parameters().values().stream()
			.filter(entry -> !this.exclude.contains(entry.getSecond()))
			.collect(Collectors.groupingBy(entry -> entry.getSecond().getRegisteredName(), LinkedHashMap::new,
				Collectors.mapping(entry -> box(entry.getFirst()), Collectors.toList())))
			.entrySet().stream()
			.map(entry -> new AnchorPlanner.Biome(entry.getKey(), AnchorPlanner.inland(entry.getValue().stream().distinct().toList(), INLAND)))
			.toList();
	}

	private static AnchorPlanner.Box box(Climate.ParameterPoint point) {
		return new AnchorPlanner.Box(Stream.of(point.temperature(), point.humidity(), point.continentalness(), point.erosion(), point.weirdness())
			.map(AnchorPlanFunction::range)
			.toList());
	}

	// Vanilla spans the climate as -1..1, but values past it still pick the box at that edge, so a side at the limit is open.
	private static AnchorPlanner.Range range(Climate.Parameter parameter) {
		float min = Climate.unquantizeCoord(parameter.min());
		float max = Climate.unquantizeCoord(parameter.max());
		return new AnchorPlanner.Range(min <= -1 ? Float.NEGATIVE_INFINITY : min, max >= 1 ? Float.POSITIVE_INFINITY : max);
	}

	@Override
	public DensityFunction rewriteChildren(final DfRewriteRule rule) {
		DensityFunction t = rule.rewrite(this.temperature);
		DensityFunction v = rule.rewrite(this.vegetation);
		DensityFunction c = rule.rewrite(this.continents);
		DensityFunction e = rule.rewrite(this.erosion);
		DensityFunction r = rule.rewrite(this.ridges);
		return t == this.temperature && v == this.vegetation && c == this.continents && e == this.erosion && r == this.ridges
			? this
			: new AnchorPlanFunction(this.shape, this.band, this.biomes, this.exclude, t, v, c, e, r);
	}

	@Override
	public Interval range() {
		return Interval.ofExact(0.0F);
	}

	/** All axes, so the compiler's axis slicing never wraps this node and parents can rely on its sampler type. */
	@Override
	public @DensityFunction.Axes int domainAxes() {
		return ALL_AXES;
	}

	@Override
	public MapCodec<AnchorPlanFunction> codec() {
		return CODEC;
	}

	public record Sampler(AnchorPlan plan) implements DensitySampler {
		@Override
		public void sampleVolume(final SamplerContext context, final DensityBuffer outputBuffer, final DensityVolume volume) {
			DensitySampler.sampleVolumeNaive(context, outputBuffer, volume, this);
		}

		@Override
		public float sampleValue(final SamplerContext context, final int blockX, final int blockY, final int blockZ) {
			return 0.0F;
		}
	}
}
