package io.github.kevhauma.finiteworld;

import io.github.kevhauma.finiteworld.anchor.AnchorPlanFunction;
import io.github.kevhauma.finiteworld.anchor.AnchorPlanner.AnchorPlan;
import io.github.kevhauma.finiteworld.edge.EdgeDensityFunction;
import io.github.kevhauma.finiteworld.anchor.InlandOceans;
import io.github.kevhauma.finiteworld.edge.EdgeFalloff;
import io.github.kevhauma.finiteworld.shape.Circle;
import io.github.kevhauma.finiteworld.shape.Crescent;
import io.github.kevhauma.finiteworld.shape.Donut;
import io.github.kevhauma.finiteworld.shape.IslandShape;
import io.github.kevhauma.finiteworld.shape.Rectangle;
import io.github.kevhauma.finiteworld.shape.ShapeKind;
import io.github.kevhauma.finiteworld.shape.Triangle;
import io.github.kevhauma.finiteworld.structure.AnchoredStructurePlacement;
import io.github.kevhauma.finiteworld.structure.StructureStarts;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.DoubleSummaryStatistics;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import java.util.stream.Stream;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * TEST-1: builds the Finite world preset's generator for fixed seeds and shapes and checks the
 * design's hard rules. Edge: no land past the outline (asserted; EDGE-4 adds a square and a rectangle). Biomes: every checklist biome inside
 * the radius, from the biome source with the anchored climate (asserted, ANC-3). SPAWN-1: the initial spawn (vanilla's search,
 * steered by the Finite {@code spawn_target}) is on land near the origin (asserted). UI-1: radius 5,000, a non-default radius.
 * Structures: every checklist structure starts inside the island shape, from vanilla or an anchored fallback (STR-1 reports, STR-2 asserts).
 */
public class GuaranteeGameTest {
	private static final ResourceKey<WorldPreset> FINITE = ResourceKey.create(Registries.WORLD_PRESET, FiniteWorld.id("finite"));
	private static final List<Long> SEEDS = LongStream.rangeClosed(1, 20).boxed().toList();
	private static final List<IslandShape> SHAPES = List.of(new Circle(3000.0F), new Circle(4000.0F), new Circle(5000.0F),
		new Rectangle(3000.0F, 3000.0F), new Rectangle(3000.0F, 20000.0F), new Triangle(3000.0F),
		new Donut(9000.0F, 3000.0F), new Crescent(6000.0F, 6000.0F));
	// Ocean floor is sampled on this grid from the outline out to EDGE_DEPTH past it.
	private static final int EDGE_STEP = 64;
	private static final int EDGE_DEPTH = 1024;
	// 32 blocks or finer, so a small biome is not stepped over.
	private static final int BIOME_STEP = 32;
	// Vanilla's coldest and hottest temperature bands (OverworldBiomeBuilder): snow biomes below, desert, badlands and savanna above.
	private static final float FROZEN_BELOW = -0.45F;
	private static final float HOT_ABOVE = 0.55F;
	private static final List<Integer> CAVE_YS = IntStream.iterate(-56, y -> y <= 56, y -> y + 16).boxed().toList();
	private static final float SPAWN_RADIUS = 3000.0F;
	private static final int SPAWN_MAX_DISTANCE = 500;
	private static final List<Point> SPAWN_SPIRAL = spawnSpiral();
	private static final List<Long> STRUCTURE_SEEDS = LongStream.rangeClosed(1, 50).boxed().toList();
	private static final List<IslandShape> STRUCTURE_SHAPES = List.of(new Circle(3000.0F), new Circle(4000.0F),
		new Rectangle(3000.0F, 3000.0F), new Rectangle(3000.0F, 20000.0F), new Triangle(3000.0F),
		new Donut(9000.0F, 3000.0F), new Crescent(6000.0F, 6000.0F));
	// The design doc's structure checklist.
	private static final List<ResourceKey<Structure>> REQUIRED_STRUCTURES = List.of(
		BuiltinStructures.VILLAGE_PLAINS, BuiltinStructures.VILLAGE_DESERT, BuiltinStructures.VILLAGE_SAVANNA, BuiltinStructures.VILLAGE_SNOWY,
		BuiltinStructures.VILLAGE_TAIGA, BuiltinStructures.PILLAGER_OUTPOST, BuiltinStructures.WOODLAND_MANSION, BuiltinStructures.DESERT_PYRAMID,
		BuiltinStructures.JUNGLE_TEMPLE, BuiltinStructures.SWAMP_HUT, BuiltinStructures.IGLOO, BuiltinStructures.RUINED_PORTAL_STANDARD,
		BuiltinStructures.TRAIL_RUINS, BuiltinStructures.BURIED_TREASURE, BuiltinStructures.MINESHAFT, BuiltinStructures.MINESHAFT_MESA,
		BuiltinStructures.STRONGHOLD, BuiltinStructures.TRIAL_CHAMBERS, BuiltinStructures.ANCIENT_CITY);
	// Vanilla's pillager_outposts exclusion zone: no outpost within 10 chunks of the villages set.
	private static final int OUTPOST_VILLAGE_GAP = 10;

	@GameTest
	public void guaranteeHoldsAcrossSeeds(GameTestHelper helper) {
		RegistryAccess registries = helper.getLevel().registryAccess();
		LevelStem overworld = finiteOverworld(registries);
		NoiseBasedChunkGenerator preset = (NoiseBasedChunkGenerator) overworld.generator();
		MultiNoiseBiomeSource biomes = (MultiNoiseBiomeSource) preset.getBiomeSource();
		LevelHeightAccessor heights = heights(overworld);
		// The design's checklist: vanilla's Overworld biome list without the ocean biomes.
		Set<Holder<Biome>> checklist = biomes.possibleBiomes().stream().filter(biome -> !biome.is(BiomeTags.IS_OCEAN)).collect(Collectors.toSet());

		List<Result> results = SHAPES.stream()
			.flatMap(shape -> SEEDS.stream().map(seed -> new Run(seed, shape)))
			.toList()
			.parallelStream()
			.map(run -> {
				NoiseGeneratorSettings settings = FiniteRadius.withShape(preset.generatorSettings().value(), run.shape());
				NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(biomes, Holder.direct(settings));
				RandomState random = RandomState.create(registries.lookupOrThrow(Registries.NOISE), run.seed(), settings);
				List<Point> edge = grid(EDGE_STEP, run.shape(), -EDGE_DEPTH, 0).toList();
				List<String> land = edge.stream()
					.map(p -> new Floor(p, generator.getBaseHeight(p.x(), p.z(), Heightmap.Types.OCEAN_FLOOR_WG, heights, random)))
					.filter(f -> f.y() > settings.seaLevel())
					.map(f -> "(" + f.point().x() + ", " + f.point().z() + ") floor y=" + f.y() + " C="
						+ random.sampleBlockValueUncached(settings.noiseRouter().continents(), f.point().x(), 0, f.point().z()))
					.toList();
				AnchorPlan plan = planOf(random, settings);
				return new Result(run.seed(), run.shape(), land, edge.size(), biomesInside(biomes, random, run.shape(), plan),
					plan, landShares(biomes, random, run.shape()));
			})
			.toList();

		results.forEach(result -> FiniteWorld.LOGGER.info(
			"[TEST-1] seed {} {}: edge {} land / {} columns; biomes {}/{} missing {}",
			result.seed(), result.shape(), result.landPastOutline().size(), result.edgeColumns(),
			checklist.stream().filter(result.found()::contains).count(), checklist.size(), names(missing(checklist, result))));
		FiniteWorld.LOGGER.info("[ANC-3] largest |offset| per parameter (router order) over all plans: {}", IntStream.range(0, 5)
			.mapToObj(p -> results.stream().flatMap(r -> r.plan().anchors().stream()).mapToDouble(a -> Math.abs(a.offset().get(p))).max().orElse(0)).toList());
		results.forEach(r -> FiniteWorld.LOGGER.info("[CLIMATE] seed {} {}: land frozen {} hot {} desert {}",
			r.seed(), r.shape(), percent(r.shares().frozen()), percent(r.shares().hot()), percent(r.shares().desert())));
		SHAPES.forEach(shape -> {
			List<Shares> shares = results.stream().filter(r -> r.shape().equals(shape)).map(Result::shares).toList();
			FiniteWorld.LOGGER.info("[CLIMATE] {} over {} seeds: land frozen {}, hot {}, desert {}; "
				+ "frozen over a third of the land in {} seeds, desert under 2% in {}",
				shape, shares.size(), spread(shares, Shares::frozen), spread(shares, Shares::hot), spread(shares, Shares::desert),
				shares.stream().filter(s -> s.frozen() > 1.0 / 3).count(), shares.stream().filter(s -> s.desert() < 0.02).count());
		});
		SHAPES.forEach(shape -> FiniteWorld.LOGGER.info("[TEST-1] {}: missing in some seed {}", shape,
			names(results.stream().filter(r -> r.shape().equals(shape)).flatMap(r -> missing(checklist, r).stream()).collect(Collectors.toSet()))));

		List<Result> failed = results.stream().filter(result -> !result.landPastOutline().isEmpty()).toList();
		helper.assertTrue(failed.isEmpty(), Component.literal("Land past the outline: " + failed.stream()
			.map(r -> "seed " + r.seed() + " " + r.shape() + " at " + r.landPastOutline().stream().limit(5).toList())
			.collect(Collectors.joining("; "))));
		List<String> uncovered = results.stream()
			.filter(r -> !missing(checklist, r).isEmpty())
			.map(r -> "seed " + r.seed() + " " + r.shape() + " missing " + missing(checklist, r).stream()
				.map(biome -> r.plan().anchors().stream().filter(a -> a.biome().equals(biome.getRegisteredName()))
					.findFirst().map(Object::toString).orElse(biome.getRegisteredName()))
				.toList())
			.toList();
		helper.assertTrue(uncovered.isEmpty(), Component.literal("Checklist biomes missing inside the outline: " + String.join("; ", uncovered)));
		helper.succeed();
	}

	@GameTest
	public void spawnOnLandNearCentre(GameTestHelper helper) {
		RegistryAccess registries = helper.getLevel().registryAccess();
		LevelStem overworld = finiteOverworld(registries);
		NoiseBasedChunkGenerator preset = (NoiseBasedChunkGenerator) overworld.generator();
		LevelHeightAccessor heights = heights(overworld);
		NoiseGeneratorSettings settings = FiniteRadius.withShape(preset.generatorSettings().value(), new Circle(SPAWN_RADIUS));
		NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(preset.getBiomeSource(), Holder.direct(settings));
		// The Default world's generator, logged beside each Finite spawn for comparison with a dedicated server.
		NoiseBasedChunkGenerator vanilla = new NoiseBasedChunkGenerator(preset.getBiomeSource(),
			registries.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD));

		List<String> failed = SEEDS.parallelStream()
			.map(seed -> {
				BlockPos spawn = spawn(generator, registries, seed, heights);
				double distance = Math.sqrt(spawn.distToCenterSqr(0, spawn.getY(), 0));
				FiniteWorld.LOGGER.info("[SPAWN-1] seed {} radius {}: spawn {}, {} blocks from (0, 0); Default world spawn {}",
					seed, (int) SPAWN_RADIUS, spawn.toShortString(), (int) distance, spawn(vanilla, registries, seed, heights).toShortString());
				return spawn.getY() > settings.seaLevel() && distance <= SPAWN_MAX_DISTANCE ? null : "seed " + seed + " at " + spawn.toShortString();
			})
			.filter(Objects::nonNull)
			.toList();

		helper.assertTrue(failed.isEmpty(), Component.literal("Spawn not on land within " + SPAWN_MAX_DISTANCE + " blocks: " + failed));
		helper.succeed();
	}

	/** A donut's spawn is on its starter island, which has a forest at the centre: wood for a boat across the lagoon. */
	@GameTest
	public void donutSpawnsOnAForestStarterIsland(GameTestHelper helper) {
		RegistryAccess registries = helper.getLevel().registryAccess();
		LevelStem overworld = finiteOverworld(registries);
		NoiseBasedChunkGenerator preset = (NoiseBasedChunkGenerator) overworld.generator();
		MultiNoiseBiomeSource biomes = (MultiNoiseBiomeSource) preset.getBiomeSource();
		LevelHeightAccessor heights = heights(overworld);
		Donut donut = new Donut(9000.0F, 3000.0F);
		NoiseGeneratorSettings settings = FiniteRadius.withShape(preset.generatorSettings().value(), donut);
		NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(biomes, Holder.direct(settings));

		List<String> failed = SEEDS.parallelStream()
			.map(seed -> {
				BlockPos spawn = spawn(generator, registries, seed, heights);
				double distance = Math.sqrt(spawn.distToCenterSqr(0, spawn.getY(), 0));
				RandomState random = RandomState.create(registries.lookupOrThrow(Registries.NOISE), seed, settings);
				Climate.Sampler climate = random.createClimateSampler(SamplerContext.EMPTY_UNCACHED);
				Holder<Biome> centre = biomes.getNoiseBiome(Climate.target(climate.temperature().sampleValue(0, 0, 0), climate.humidity().sampleValue(0, 0, 0),
					climate.continentalness().sampleValue(0, 0, 0), climate.erosion().sampleValue(0, 0, 0), 0.0F, climate.weirdness().sampleValue(0, 0, 0)));
				// How far the starter island reaches along the 8 compass directions: its first column below sea level, in 16-block steps.
				List<Integer> reach = IntStream.range(0, 8).mapToObj(a -> IntStream.iterate(0, d -> d <= (int) Donut.STARTER, d -> d + 16)
						.filter(d -> generator.getBaseHeight((int) (d * Math.cos(a * Math.PI / 4)), (int) (d * Math.sin(a * Math.PI / 4)),
							Heightmap.Types.OCEAN_FLOOR_WG, heights, random) < settings.seaLevel())
						.findFirst().orElse(-1))
					.toList();
				FiniteWorld.LOGGER.info("[DONUT] seed {} {}: spawn {}, {} blocks from (0, 0); centre {}; island reach {}",
					seed, donut, spawn.toShortString(), (int) distance, centre.getRegisteredName(), reach);
				// The forest anchor pulls the centre only just inland, so the island can be dry land right at sea level: no water above it is enough.
				boolean dry = spawn.getY() >= settings.seaLevel() && spawn.getY() == generator.getBaseHeight(spawn.getX(), spawn.getZ(),
					Heightmap.Types.OCEAN_FLOOR_WG, heights, random);
				return dry && distance <= SPAWN_MAX_DISTANCE && centre.is(Biomes.FOREST)
					? null
					: "seed " + seed + " at " + spawn.toShortString() + ", centre " + centre.getRegisteredName();
			})
			.filter(Objects::nonNull)
			.toList();

		helper.assertTrue(failed.isEmpty(), Component.literal("Donut spawn not on a forest starter island: " + failed));
		helper.succeed();
	}

	/**
	 * Inland oceans: Fewer leaves fewer ocean columns inside the island than Normal, None leaves them only inside anchor discs
	 * (around an anchored mushroom field, say), and every checklist biome is still found.
	 */
	@GameTest
	public void inlandOceansShrink(GameTestHelper helper) {
		RegistryAccess registries = helper.getLevel().registryAccess();
		NoiseBasedChunkGenerator preset = (NoiseBasedChunkGenerator) finiteOverworld(registries).generator();
		MultiNoiseBiomeSource biomes = (MultiNoiseBiomeSource) preset.getBiomeSource();
		Set<Holder<Biome>> checklist = biomes.possibleBiomes().stream().filter(biome -> !biome.is(BiomeTags.IS_OCEAN)).collect(Collectors.toSet());
		IslandShape shape = new Circle(4000.0F);
		// Past the edge band plus its outline depth, where only the inland oceans setting changes continentalness.
		List<Point> inside = grid(BIOME_STEP, shape, 800, Double.POSITIVE_INFINITY).toList();
		List<String> wrong = LongStream.rangeClosed(1, 5).boxed().toList().parallelStream()
			.map(seed -> {
				Map<InlandOceans, String> problems = new EnumMap<>(InlandOceans.class);
				Map<InlandOceans, Long> oceans = Stream.of(InlandOceans.values()).collect(Collectors.toMap(level -> level, level -> {
					NoiseGeneratorSettings settings = FiniteRadius.withInlandOceans(FiniteRadius.withShape(preset.generatorSettings().value(), shape), level);
					RandomState random = RandomState.create(registries.lookupOrThrow(Registries.NOISE), seed, settings);
					Climate.Sampler climate = random.createClimateSampler(SamplerContext.EMPTY_UNCACHED);
					AnchorPlan plan = planOf(random, settings);
					Set<Holder<Biome>> found = biomesInside(biomes, random, shape, plan);
					List<Holder<Biome>> missing = checklist.stream().filter(biome -> !found.contains(biome)).toList();
					List<Point> ocean = inside.stream().filter(p -> biomes.getNoiseBiome(Climate.target(climate.temperature().sampleValue(p.x(), 0, p.z()),
						climate.humidity().sampleValue(p.x(), 0, p.z()), climate.continentalness().sampleValue(p.x(), 0, p.z()),
						climate.erosion().sampleValue(p.x(), 0, p.z()), 0.0F, climate.weirdness().sampleValue(p.x(), 0, p.z()))).is(BiomeTags.IS_OCEAN)).toList();
					long outsideAnchors = ocean.stream().filter(p -> plan.anchors().stream().noneMatch(a -> Math.hypot(p.x() - a.x(), p.z() - a.z()) < a.radius())).count();
					if (!missing.isEmpty() || level == InlandOceans.NONE && outsideAnchors > 0) {
						problems.put(level, "missing " + names(missing) + ", " + outsideAnchors + " ocean columns outside anchors");
					}
					return (long) ocean.size();
				}));
				FiniteWorld.LOGGER.info("[OCEANS] seed {} circle 4000: ocean columns of {} inside {}", seed, inside.size(), oceans);
				return problems.isEmpty() && oceans.get(InlandOceans.FEWER) < oceans.get(InlandOceans.NORMAL) ? null : "seed " + seed + ": " + oceans + " " + problems;
			})
			.filter(Objects::nonNull)
			.toList();
		helper.assertTrue(wrong.isEmpty(), Component.literal("Inland oceans: " + wrong));
		helper.succeed();
	}

	/**
	 * SPAWN-1's distance term, built from vanilla functions since M8-07, matches the {@code finiteworld:edge} ramp it
	 * replaced (input 1, radius 800, band 500) at any height; an {@code edge} with that radius no longer decodes.
	 */
	@GameTest
	public void spawnDistanceMatchesTheOldRamp(GameTestHelper helper) {
		RegistryAccess registries = helper.getLevel().registryAccess();
		DensityFunction ramp = registries.lookupOrThrow(Registries.DENSITY_FUNCTION)
			.getValueOrThrow(ResourceKey.create(Registries.DENSITY_FUNCTION, FiniteWorld.id("spawn_distance")));
		NoiseGeneratorSettings settings = ((NoiseBasedChunkGenerator) finiteOverworld(registries).generator()).generatorSettings().value();
		RandomState random = RandomState.create(registries.lookupOrThrow(Registries.NOISE), 1L, settings);
		// (0.6 d, 0.8 d) lies d blocks from the origin.
		List<String> off = IntStream.of(0, 300, 550, 800, 2000).boxed()
			.flatMap(d -> IntStream.of(-64, 64, 200).mapToObj(y -> {
				float value = random.sampleBlockValueUncached(ramp, d * 3 / 5, y, d * 4 / 5);
				float old = EdgeFalloff.apply(1.0F, 800.0 - d, 500.0F);
				return Math.abs(value - old) <= 0.01F ? null : "distance " + d + " y " + y + ": " + value + ", was " + old;
			}))
			.filter(Objects::nonNull)
			.toList();
		helper.assertTrue(off.isEmpty(), Component.literal("Spawn ramp differs from the old edge ramp: " + off));
		JsonObject smallEdge = JsonParser.parseString("{\"input\": 1.0, \"radius\": 800.0, \"band\": 500.0}").getAsJsonObject();
		helper.assertTrue(EdgeDensityFunction.CODEC.codec().parse(registries.createSerializationContext(JsonOps.INSTANCE), smallEdge).isError(),
			Component.literal("An edge with radius 800 decoded"));
		helper.succeed();
	}

	/**
	 * STR-1 and STR-2: every checklist structure starts inside the island shape, from vanilla's own sets or from
	 * a {@code finiteworld:anchored} fallback, and a fallback exists only where vanilla starts none. Logs
	 * vanilla's misses per structure (the STR-1 table) and the nearest start to the origin per structure,
	 * for comparing with {@code /locate structure} from (0, 0).
	 */
	@GameTest
	public void structuresInsideRadius(GameTestHelper helper) {
		RegistryAccess registries = helper.getLevel().registryAccess();
		LevelStem overworld = finiteOverworld(registries);
		NoiseBasedChunkGenerator preset = (NoiseBasedChunkGenerator) overworld.generator();
		LevelHeightAccessor heights = heights(overworld);
		StructureTemplateManager templates = helper.getLevel().getServer().getStructureTemplateManager();
		List<Holder<Structure>> required = REQUIRED_STRUCTURES.stream().<Holder<Structure>>map(registries.lookupOrThrow(Registries.STRUCTURE)::getOrThrow).toList();
		Holder<Structure> outpost = registries.lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.PILLAGER_OUTPOST);
		StructureSet villages = registries.lookupOrThrow(Registries.STRUCTURE_SET).getValueOrThrow(BuiltinStructureSets.VILLAGES);

		List<StructureResult> results = STRUCTURE_SHAPES.stream()
			.flatMap(shape -> STRUCTURE_SEEDS.stream().map(seed -> new StructureRun(seed, shape)))
			.toList()
			.parallelStream()
			.map(run -> {
				NoiseGeneratorSettings settings = FiniteRadius.withShape(preset.generatorSettings().value(), run.shape());
				NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(preset.getBiomeSource(), Holder.direct(settings));
				StructureStarts starts = structureStarts(generator, registries, templates, heights, run.seed());
				Map<Holder<Structure>, ChunkPos> fallback = startsInside(starts, run.shape(), true);
				// Every village start an outpost inside the shape could neighbour: vanilla's, and the fallback villages.
				List<ChunkPos> villageStarts = Stream.concat(
						starts.startChunks(villages, grown(run.shape(), 16 * (OUTPOST_VILLAGE_GAP + 1))).filter(chunk -> starts.generatingAt(villages, chunk) != null),
						fallback.entrySet().stream().filter(e -> e.getKey().is(StructureTags.VILLAGE)).map(Map.Entry::getValue))
					.toList();
				return new StructureResult(run.seed(), run.shape(), startsInside(starts, run.shape(), false), fallback, villageStarts);
			})
			.toList();

		results.forEach(result -> FiniteWorld.LOGGER.info("[STR-1] seed {} {}: vanilla misses {}; fallbacks {}; nearest {}",
			result.seed(), result.shape(),
			required.stream().filter(s -> !result.vanilla().containsKey(s)).map(Holder::getRegisteredName).toList(),
			names(result.fallback()),
			names(merge(result.vanilla(), result.fallback()))));
		STRUCTURE_SHAPES.forEach(shape -> FiniteWorld.LOGGER.info("[STR-1] {}: vanilla misses per structure over {} seeds {}",
			shape, STRUCTURE_SEEDS.size(), required.stream()
				.map(s -> s.getRegisteredName() + "=" + results.stream().filter(r -> r.shape().equals(shape) && !r.vanilla().containsKey(s)).count())
				.toList()));

		List<String> missing = results.stream()
			.filter(r -> !merge(r.vanilla(), r.fallback()).keySet().containsAll(required))
			.map(r -> "seed " + r.seed() + " " + r.shape() + " missing "
				+ required.stream().filter(s -> !r.vanilla().containsKey(s) && !r.fallback().containsKey(s)).map(Holder::getRegisteredName).toList())
			.toList();
		helper.assertTrue(missing.isEmpty(), Component.literal("Checklist structures missing inside the shape: " + String.join("; ", missing)));
		List<String> needless = results.stream()
			.flatMap(r -> r.fallback().keySet().stream().filter(r.vanilla()::containsKey)
				.map(s -> "seed " + r.seed() + " " + r.shape() + " " + s.getRegisteredName()))
			.toList();
		helper.assertTrue(needless.isEmpty(), Component.literal("Fallback placed although vanilla starts one: " + needless));
		List<String> raided = results.stream()
			.filter(r -> r.fallback().containsKey(outpost)
				&& r.villages().stream().anyMatch(v -> v.getChessboardDistance(r.fallback().get(outpost)) <= OUTPOST_VILLAGE_GAP))
			.map(r -> "seed " + r.seed() + " " + r.shape() + " outpost at chunk " + r.fallback().get(outpost))
			.toList();
		FiniteWorld.LOGGER.info("[STR-2] fallback outposts: {}, within {} chunks of a village: {}",
			results.stream().filter(r -> r.fallback().containsKey(outpost)).count(), OUTPOST_VILLAGE_GAP, raided);
		helper.assertTrue(raided.isEmpty(), Component.literal("Fallback outpost within " + OUTPOST_VILLAGE_GAP + " chunks of a village: " + raided));

		// Default worlds: the anchored sets are global data, but without a plan they place nothing and plan nothing.
		long plansBefore = AnchorPlanFunction.plansComputed();
		NoiseBasedChunkGenerator vanilla = new NoiseBasedChunkGenerator(preset.getBiomeSource(),
			registries.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD));
		StructureStarts defaults = structureStarts(vanilla, registries, templates, heights, STRUCTURE_SEEDS.getFirst());
		Map<Holder<Structure>, ChunkPos> defaultFallbacks = startsInside(defaults, new Circle(Float.MAX_VALUE), true);
		helper.assertTrue(defaultFallbacks.isEmpty() && AnchorPlanFunction.plansComputed() == plansBefore,
			Component.literal("A Default world placed fallbacks " + names(defaultFallbacks) + " or planned anchors"));
		helper.succeed();
	}

	/** A world's structure state, registered with the anchored fallback as the ChunkMap mixin does for a real world. */
	private static StructureStarts structureStarts(NoiseBasedChunkGenerator generator, RegistryAccess registries,
		StructureTemplateManager templates, LevelHeightAccessor heights, long seed) {
		RandomState random = RandomState.create(registries.lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value());
		ChunkGeneratorStructureState state = generator.createState(registries.lookupOrThrow(Registries.STRUCTURE_SET), random, seed);
		AnchoredStructurePlacement.register(state, generator, registries, templates, heights);
		return new StructureStarts(state, generator, registries, templates, heights);
	}

	/** Per structure, its start nearest the origin inside the shape, from the anchored sets or from vanilla's. */
	private static Map<Holder<Structure>, ChunkPos> startsInside(StructureStarts starts, IslandShape shape, boolean anchored) {
		return starts.state().possibleStructureSets().stream()
			.map(Holder::value)
			.filter(set -> set.placement() instanceof AnchoredStructurePlacement == anchored)
			.<Map.Entry<Holder<Structure>, ChunkPos>>mapMulti((set, hits) -> starts.startChunks(set, shape).forEach(chunk -> {
				Holder<Structure> structure = starts.generatingAt(set, chunk);
				if (structure != null) {
					hits.accept(Map.entry(structure, chunk));
				}
			}))
			.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, GuaranteeGameTest::nearer));
	}

	/** The shape grown {@code margin} all round: inland changes at most one block per block, so every column within margin of it is in. */
	private static IslandShape grown(IslandShape shape, float margin) {
		return new Grown(shape, margin);
	}

	private record Grown(IslandShape shape, float margin) implements IslandShape {
		@Override
		public double inland(double x, double z) {
			return this.shape.inland(x, z) + this.margin;
		}

		@Override
		public float halfX() {
			return this.shape.halfX() + this.margin;
		}

		@Override
		public float halfZ() {
			return this.shape.halfZ() + this.margin;
		}

		// Never saved: it only bounds a structure search.
		@Override
		public ShapeKind<?> kind() {
			return this.shape.kind();
		}
	}

	private static Map<Holder<Structure>, ChunkPos> merge(Map<Holder<Structure>, ChunkPos> a, Map<Holder<Structure>, ChunkPos> b) {
		return Stream.concat(a.entrySet().stream(), b.entrySet().stream())
			.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, GuaranteeGameTest::nearer));
	}

	private static ChunkPos nearer(ChunkPos a, ChunkPos b) {
		return distanceSqr(a) <= distanceSqr(b) ? a : b;
	}

	private static double distanceSqr(ChunkPos chunk) {
		return (double) chunk.getMiddleBlockX() * chunk.getMiddleBlockX() + (double) chunk.getMiddleBlockZ() * chunk.getMiddleBlockZ();
	}

	private static List<String> names(Map<Holder<Structure>, ChunkPos> starts) {
		return starts.entrySet().stream().sorted(Comparator.comparing(e -> e.getKey().getRegisteredName()))
			.map(e -> e.getKey().getRegisteredName() + " " + e.getValue().getMinBlockX() + " " + e.getValue().getMinBlockZ()).toList();
	}

	/**
	 * Vanilla's initial spawn (MinecraftServer.setInitialSpawn): the climate search picks a chunk
	 * (getOrigin), then the 11 x 11 chunk spiral takes the first column whose top is solid, not
	 * fluid (PlayerSpawnFinder.getLevelRespawnPos). Terrain only: features such as trees are not
	 * placed, so y can differ from a real world where a tree or lake sits on that column.
	 */
	private static BlockPos spawn(NoiseBasedChunkGenerator generator, RegistryAccess registries, long seed, LevelHeightAccessor heights) {
		RandomState random = RandomState.create(registries.lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value());
		ChunkPos origin = generator.getOrigin(random);
		return SPAWN_SPIRAL.stream()
			.map(offset -> new ChunkPos(origin.x() + offset.x(), origin.z() + offset.z()))
			.flatMap(chunk -> IntStream.rangeClosed(chunk.getMinBlockX(), chunk.getMaxBlockX()).boxed()
				.flatMap(x -> IntStream.rangeClosed(chunk.getMinBlockZ(), chunk.getMaxBlockZ()).mapToObj(z -> new BlockPos(x, 0, z))))
			.map(p -> p.atY(generator.getBaseHeight(p.getX(), p.getZ(), Heightmap.Types.OCEAN_FLOOR_WG, heights, random)))
			.filter(p -> p.getY() == generator.getBaseHeight(p.getX(), p.getZ(), Heightmap.Types.WORLD_SURFACE_WG, heights, random))
			.findFirst()
			// Vanilla falls back to the origin chunk's centre at y 64; the surface height here makes the land check catch it.
			.orElseGet(() -> origin.getWorldPosition().offset(8, generator.getBaseHeight(origin.getMiddleBlockX(), origin.getMiddleBlockZ(),
				Heightmap.Types.WORLD_SURFACE_WG, heights, random), 8));
	}

	/** The chunk offsets MinecraftServer.setInitialSpawn visits, in its order. */
	private static List<Point> spawnSpiral() {
		List<Point> offsets = new ArrayList<>();
		int x = 0;
		int z = 0;
		int dx = 0;
		int dz = -1;
		for (int i = 0; i < 11 * 11; i++) {
			if (x >= -5 && x <= 5 && z >= -5 && z <= 5) {
				offsets.add(new Point(x, z));
			}
			if (x == z || x < 0 && x == -z || x > 0 && x == 1 - z) {
				int turn = dx;
				dx = -dz;
				dz = turn;
			}
			x += dx;
			z += dz;
		}
		return offsets;
	}

	static LevelStem finiteOverworld(RegistryAccess registries) {
		return registries.lookupOrThrow(Registries.WORLD_PRESET).getValueOrThrow(FINITE).overworld().orElseThrow();
	}

	static WorldDimensions finiteDimensions(RegistryAccess registries) {
		return registries.lookupOrThrow(Registries.WORLD_PRESET).getValueOrThrow(FINITE).createWorldDimensions();
	}

	private static LevelHeightAccessor heights(LevelStem stem) {
		DimensionType dimension = stem.type().value();
		return LevelHeightAccessor.create(dimension.minY(), dimension.height());
	}

	/** Every biome the climate picks at the anchor centres and on a grid inside the outline, at the surface and at cave depths. */
	private static Set<Holder<Biome>> biomesInside(MultiNoiseBiomeSource biomes, RandomState random, IslandShape shape, AnchorPlan plan) {
		Climate.Sampler climate = random.createClimateSampler(SamplerContext.EMPTY_UNCACHED);
		return Stream.concat(plan.anchors().stream().map(a -> new Point(a.x(), a.z())), grid(BIOME_STEP, shape, 1, Double.POSITIVE_INFINITY)).<Holder<Biome>>mapMulti((p, found) -> {
			int x = p.x();
			int z = p.z();
			// All climate noises but depth are 2D (y_scale 0), so one sample serves every height.
			float t = climate.temperature().sampleValue(x, 0, z);
			float h = climate.humidity().sampleValue(x, 0, z);
			float c = climate.continentalness().sampleValue(x, 0, z);
			float e = climate.erosion().sampleValue(x, 0, z);
			float w = climate.weirdness().sampleValue(x, 0, z);
			// Surface biomes are placed at climate depth 0 (OverworldBiomeBuilder), so the surface needs no height search.
			found.accept(biomes.getNoiseBiome(Climate.target(t, h, c, e, 0.0F, w)));
			CAVE_YS.forEach(y -> found.accept(biomes.getNoiseBiome(Climate.target(t, h, c, e, climate.depth().sampleValue(x, y, z), w))));
		}).collect(Collectors.toSet());
	}

	/** Shares of the land columns (surface biome not an ocean) on the biome grid inside the outline, from the anchored climate. */
	private static Shares landShares(MultiNoiseBiomeSource biomes, RandomState random, IslandShape shape) {
		Climate.Sampler climate = random.createClimateSampler(SamplerContext.EMPTY_UNCACHED);
		List<Column> land = grid(BIOME_STEP, shape, 1, Double.POSITIVE_INFINITY)
			.map(p -> {
				float t = climate.temperature().sampleValue(p.x(), 0, p.z());
				return new Column(t, biomes.getNoiseBiome(Climate.target(t, climate.humidity().sampleValue(p.x(), 0, p.z()),
					climate.continentalness().sampleValue(p.x(), 0, p.z()),
					climate.erosion().sampleValue(p.x(), 0, p.z()), 0.0F, climate.weirdness().sampleValue(p.x(), 0, p.z()))));
			})
			.filter(c -> !c.biome().is(BiomeTags.IS_OCEAN))
			.toList();
		return new Shares(share(land, c -> c.temperature() < FROZEN_BELOW), share(land, c -> c.temperature() > HOT_ABOVE),
			share(land, c -> c.biome().is(Biomes.DESERT)));
	}

	private static double share(List<Column> land, Predicate<Column> test) {
		return land.isEmpty() ? 0 : (double) land.stream().filter(test).count() / land.size();
	}

	private static String percent(double share) {
		return Math.round(share * 100) + "%";
	}

	/** Mean and range over seeds, e.g. "31% (4%..78%)". */
	private static String spread(List<Shares> shares, ToDoubleFunction<Shares> value) {
		DoubleSummaryStatistics stats = shares.stream().mapToDouble(value).summaryStatistics();
		return percent(stats.getAverage()) + " (" + percent(stats.getMin()) + ".." + percent(stats.getMax()) + ")";
	}

	/** The plan this world (RandomState) uses, read through the settings' own plan node. */
	static AnchorPlan planOf(RandomState random, NoiseGeneratorSettings settings) {
		return AnchorPlanFunction.planOf(random, settings).orElseThrow();
	}

	/** Grid points (x, z) that lie [min, max] blocks inland of the shape's outline (negative past it). */
	private static Stream<Point> grid(int step, IslandShape shape, double min, double max) {
		int extentX = (int) (shape.halfX() - Math.min(min, 0)) / step * step;
		int extentZ = (int) (shape.halfZ() - Math.min(min, 0)) / step * step;
		return IntStream.iterate(-extentX, x -> x <= extentX, x -> x + step).boxed()
			.flatMap(x -> IntStream.iterate(-extentZ, z -> z <= extentZ, z -> z + step).mapToObj(z -> new Point(x, z)))
			.filter(p -> {
				double inland = shape.inland(p.x(), p.z());
				return inland >= min && inland <= max;
			});
	}

	private static Set<Holder<Biome>> missing(Set<Holder<Biome>> checklist, Result result) {
		return checklist.stream().filter(biome -> !result.found().contains(biome)).collect(Collectors.toSet());
	}

	private static List<String> names(Collection<Holder<Biome>> biomes) {
		return biomes.stream().map(Holder::getRegisteredName).sorted().toList();
	}

	private record Run(long seed, IslandShape shape) {
	}

	private record StructureRun(long seed, IslandShape shape) {
	}

	private record StructureResult(long seed, IslandShape shape, Map<Holder<Structure>, ChunkPos> vanilla,
		Map<Holder<Structure>, ChunkPos> fallback, List<ChunkPos> villages) {
	}

	private record Result(long seed, IslandShape shape, List<String> landPastOutline, int edgeColumns, Set<Holder<Biome>> found, AnchorPlan plan, Shares shares) {
	}

	private record Column(float temperature, Holder<Biome> biome) {
	}

	/** A block column (x, z). */
	private record Point(int x, int z) {
	}

	/** A column's ocean-floor height. */
	private record Floor(Point point, int y) {
	}

	private record Shares(double frozen, double hot, double desert) {
	}
}
