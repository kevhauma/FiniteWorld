package io.github.kevhauma.finiteworld;

import io.github.kevhauma.finiteworld.anchor.AnchorPlanFunction;
import io.github.kevhauma.finiteworld.anchor.AnchorPlanner.AnchorPlan;
import io.github.kevhauma.finiteworld.anchor.InlandOceans;
import io.github.kevhauma.finiteworld.shape.Circle;
import io.github.kevhauma.finiteworld.shape.Crescent;
import io.github.kevhauma.finiteworld.shape.Donut;
import io.github.kevhauma.finiteworld.shape.IslandShape;
import io.github.kevhauma.finiteworld.shape.Rectangle;
import io.github.kevhauma.finiteworld.shape.Triangle;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldDimensions;

/**
 * UI-1: a chosen radius is saved in the world's generator settings and reaches every radius node, spawn search included.
 * EDGE-4: radius-only nodes are circles that generate and save as before, a rectangle saves as one, and Default worlds hold no Finite node.
 * UI-2: every {@code generator-settings} form reaches the world, and a bad one keeps the preset.
 */
public class RadiusGameTest {
	private static final float RADIUS = 5000.0F;
	private static final Set<String> RADIUS_TYPES = Set.of("finiteworld:edge", "finiteworld:edge_cap", "finiteworld:anchor_plan");

	@GameTest
	public void radiusSavedInGeneratorSettings(GameTestHelper helper) {
		RegistryAccess registries = helper.getLevel().registryAccess();
		RegistryOps<JsonElement> ops = registries.createSerializationContext(JsonOps.INSTANCE);
		WorldDimensions preset = GuaranteeGameTest.finiteDimensions(registries);
		WorldDimensions custom = FiniteRadius.withShape(preset, registries, new Circle(RADIUS));

		// What world_gen_settings.dat stores: WorldGenSettings holds WorldDimensions.CODEC.
		JsonElement saved = WorldDimensions.CODEC.codec().encodeStart(ops, custom).getOrThrow();
		List<JsonObject> nodes = new ArrayList<>();
		collect(saved, nodes);
		Set<String> types = nodes.stream().map(node -> node.get("type").getAsString()).collect(Collectors.toSet());
		Set<Float> radii = nodes.stream().map(node -> node.get("radius").getAsFloat()).collect(Collectors.toSet());
		helper.assertTrue(types.equals(RADIUS_TYPES) && radii.equals(Set.of(RADIUS)) && nodes.stream().noneMatch(node -> node.has("shape")),
			Component.literal("Saved radius nodes " + types + " with radii " + radii + ", expected " + RADIUS_TYPES + " at " + RADIUS + " without a shape field"));

		WorldDimensions reloaded = WorldDimensions.CODEC.codec().parse(ops, saved).getOrThrow();
		helper.assertTrue(FiniteRadius.of(reloaded).orElseThrow().equals(new Circle(RADIUS))
				&& WorldDimensions.CODEC.codec().encodeStart(ops, reloaded).getOrThrow().equals(saved),
			Component.literal("Reloaded settings differ from the saved ones"));
		helper.succeed();
	}

	/** A rectangle reaches every shape node, saves with its shape and sizes, and reloads as the same rectangle. */
	@GameTest
	public void rectangleSavedInGeneratorSettings(GameTestHelper helper) {
		RegistryAccess registries = helper.getLevel().registryAccess();
		RegistryOps<JsonElement> ops = registries.createSerializationContext(JsonOps.INSTANCE);
		IslandShape rectangle = new Rectangle(3000.0F, 5000.0F);
		JsonElement saved = WorldDimensions.CODEC.codec()
			.encodeStart(ops, FiniteRadius.withShape(GuaranteeGameTest.finiteDimensions(registries), registries, rectangle)).getOrThrow();
		List<JsonObject> nodes = new ArrayList<>();
		collect(saved, nodes);
		Set<String> types = nodes.stream().map(node -> node.get("type").getAsString()).collect(Collectors.toSet());
		helper.assertTrue(types.equals(RADIUS_TYPES) && nodes.stream().allMatch(node -> "rectangle".equals(node.get("shape").getAsString())
				&& node.get("radius_x").getAsFloat() == 3000.0F && node.get("radius_z").getAsFloat() == 5000.0F && !node.has("radius")),
			Component.literal("Saved shape nodes " + types + ": " + nodes.stream().map(node -> node.get("shape") + " " + node.get("radius_x") + " " + node.get("radius_z")).toList()));
		helper.assertTrue(FiniteRadius.of(WorldDimensions.CODEC.codec().parse(ops, saved).getOrThrow()).orElseThrow().equals(rectangle),
			Component.literal("Reloaded shape differs from " + rectangle));
		helper.succeed();
	}

	/**
	 * UI-2: each {@code generator-settings} form gives its shape, as the dedicated server's mixin applies it; a bad value is
	 * logged and keeps the preset's Round 4,000, and settings without a shape key leave the preset alone.
	 */
	@GameTest
	public void configuredShapes(GameTestHelper helper) {
		RegistryAccess registries = helper.getLevel().registryAccess();
		WorldDimensions preset = GuaranteeGameTest.finiteDimensions(registries);
		IslandShape kept = FiniteRadius.of(preset).orElseThrow();
		Map<String, IslandShape> expected = Map.ofEntries(
			Map.entry("{\"radius\":5000}", new Circle(5000.0F)),
			Map.entry("{\"shape\":\"square\",\"radius\":4000}", new Rectangle(4000.0F, 4000.0F)),
			Map.entry("{\"shape\":\"rectangle\",\"radius_x\":3000,\"radius_z\":5000}", new Rectangle(3000.0F, 5000.0F)),
			Map.entry("{\"shape\":\"triangle\",\"radius\":3000}", new Triangle(3000.0F)),
			Map.entry("{\"shape\":\"donut\",\"radius\":9000,\"inner_radius\":3000}", new Donut(9000.0F, 3000.0F)),
			Map.entry("{\"shape\":\"crescent\",\"radius\":8000}", new Crescent(8000.0F, 6000.0F)),
			Map.entry("{\"shape\":\"donut\",\"radius\":8000,\"inner_radius\":3000}", kept),
			Map.entry("{\"radius\":2999}", kept),
			Map.entry("{\"shape\":\"rectangle\",\"radius_x\":3000}", kept),
			Map.entry("{\"shape\":\"hexagon\",\"radius\":4000}", kept),
			Map.entry("{\"radius\":\"abc\"}", kept),
			Map.entry("{}", kept));
		List<String> wrong = expected.entrySet().stream()
			.filter(e -> !FiniteRadius.of(FiniteRadius.withConfiguredShape(preset, registries, JsonParser.parseString(e.getKey()).getAsJsonObject()))
				.orElseThrow().equals(e.getValue()))
			.map(e -> e.getKey() + " is not " + e.getValue())
			.toList();
		helper.assertTrue(kept.equals(new Circle(4000.0F)) && wrong.isEmpty(), Component.literal("generator-settings: " + wrong + ", preset " + kept));
		helper.succeed();
	}

	/** Inland oceans from {@code generator-settings} reach the world and survive its save; a bad value keeps the preset's normal. */
	@GameTest
	public void configuredInlandOceans(GameTestHelper helper) {
		RegistryAccess registries = helper.getLevel().registryAccess();
		RegistryOps<JsonElement> ops = registries.createSerializationContext(JsonOps.INSTANCE);
		WorldDimensions preset = GuaranteeGameTest.finiteDimensions(registries);
		Map<String, InlandOceans> expected = Map.of(
			"{\"inland_oceans\":\"none\"}", InlandOceans.NONE,
			"{\"inland_oceans\":\"fewer\",\"radius\":5000}", InlandOceans.FEWER,
			"{\"inland_oceans\":\"lots\"}", InlandOceans.NORMAL,
			"{}", InlandOceans.NORMAL);
		List<String> wrong = expected.entrySet().stream()
			.filter(e -> {
				JsonObject config = JsonParser.parseString(e.getKey()).getAsJsonObject();
				WorldDimensions configured = FiniteRadius.withConfiguredInlandOceans(FiniteRadius.withConfiguredShape(preset, registries, config), registries, config);
				WorldDimensions reloaded = WorldDimensions.CODEC.codec().parse(ops, WorldDimensions.CODEC.codec().encodeStart(ops, configured).getOrThrow()).getOrThrow();
				return FiniteRadius.inlandOceans(reloaded).orElseThrow() != e.getValue();
			})
			.map(e -> e.getKey() + " is not " + e.getValue())
			.toList();
		helper.assertTrue(wrong.isEmpty(), Component.literal("generator-settings inland oceans: " + wrong));
		helper.succeed();
	}

	/** Default worlds: vanilla's overworld noise settings hold no Finite node, so they read no shape and generate as vanilla. */
	@GameTest
	public void defaultWorldsHoldNoFiniteNode(GameTestHelper helper) {
		RegistryAccess registries = helper.getLevel().registryAccess();
		RegistryOps<JsonElement> ops = registries.createSerializationContext(JsonOps.INSTANCE);
		NoiseGeneratorSettings vanilla = registries.lookupOrThrow(Registries.NOISE_SETTINGS).getValueOrThrow(NoiseGeneratorSettings.OVERWORLD);
		String json = NoiseGeneratorSettings.DIRECT_CODEC.encodeStart(ops, vanilla).getOrThrow().toString();
		helper.assertTrue(FiniteRadius.of(vanilla).isEmpty() && !json.contains("finiteworld:"),
			Component.literal("Vanilla overworld settings reference the mod: shape " + FiniteRadius.of(vanilla)));
		helper.succeed();
	}

	/** Spawn search runs first in a new world; it must plan at the world's radius, or the world keeps the registry's 4,000 plan. */
	@GameTest
	public void spawnSearchPlansAtWorldRadius(GameTestHelper helper) {
		RegistryAccess registries = helper.getLevel().registryAccess();
		NoiseBasedChunkGenerator preset = (NoiseBasedChunkGenerator) GuaranteeGameTest.finiteOverworld(registries).generator();
		NoiseGeneratorSettings settings = FiniteRadius.withShape(preset.generatorSettings().value(), new Circle(RADIUS));
		NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(preset.getBiomeSource(), Holder.direct(settings));

		long start = AnchorPlanFunction.plansComputed();
		RandomState spawnFirst = RandomState.create(registries.lookupOrThrow(Registries.NOISE), 1L, settings);
		generator.getOrigin(spawnFirst);
		AnchorPlan plan = GuaranteeGameTest.planOf(spawnFirst, settings);
		long planned = AnchorPlanFunction.plansComputed() - start;
		AnchorPlan routerFirst = GuaranteeGameTest.planOf(RandomState.create(registries.lookupOrThrow(Registries.NOISE), 1L, settings), settings);

		helper.assertTrue(planned == 1 && plan.equals(routerFirst),
			Component.literal("Spawn search planned " + planned + " times; its plan " + (plan.equals(routerFirst) ? "matches" : "differs from") + " the router's"));
		helper.succeed();
	}

	/**
	 * EDGE-4: the preset (radius-only nodes, read as a circle) and a radius rewrite give the same final density and
	 * continentalness as the radius-only build (71e8be2, values in edge4-radius-only-density.txt): within float rounding
	 * (the falloff now works on inland distance, so the arithmetic runs in another order) and never solid where it was air.
	 */
	@GameTest
	public void radiusOnlyNodesGenerateAsBefore(GameTestHelper helper) throws IOException {
		RegistryAccess registries = helper.getLevel().registryAccess();
		NoiseGeneratorSettings preset = ((NoiseBasedChunkGenerator) GuaranteeGameTest.finiteOverworld(registries).generator()).generatorSettings().value();
		List<Float> values = Stream.concat(densities(registries, preset, 4000).stream(),
			densities(registries, FiniteRadius.withShape(preset, new Circle(RADIUS)), (int) RADIUS).stream()).toList();
		List<Float> before;
		try (InputStream in = RadiusGameTest.class.getResourceAsStream("/edge4-radius-only-density.txt")) {
			before = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().map(Float::parseFloat).toList();
		}
		List<Integer> indices = IntStream.range(0, values.size()).boxed().toList();
		double largest = indices.stream().mapToDouble(i -> Math.abs(values.get(i) - before.get(i))).max().orElseThrow();
		long same = indices.stream().filter(i -> values.get(i).equals(before.get(i))).count();
		List<String> flipped = indices.stream().filter(i -> values.get(i) > 0 != before.get(i) > 0).map(i -> i + ": " + before.get(i) + " -> " + values.get(i)).toList();
		FiniteWorld.LOGGER.info("[EDGE-4] {} of {} samples bit for bit as before, largest difference {}, solid/air flips {}", same, values.size(), largest, flipped);
		helper.assertTrue(values.size() == before.size() && largest <= DENSITY_TOLERANCE && flipped.isEmpty(),
			Component.literal(values.size() + " samples against " + before.size() + ": largest difference " + largest + ", flips " + flipped));
		helper.succeed();
	}

	private static final double DENSITY_TOLERANCE = 1e-6;

	/** Continentalness and final density at points from the centre across the band to past the radius, seed 12345. */
	private static List<Float> densities(RegistryAccess registries, NoiseGeneratorSettings settings, int radius) {
		RandomState random = RandomState.create(registries.lookupOrThrow(Registries.NOISE), 12345L, settings);
		List<Float> values = new ArrayList<>();
		for (int d : new int[] {0, radius - 1200, radius - 800, radius - 500, radius - 300, radius - 100, radius, radius + 200, radius + 600, radius + 1500}) {
			for (int a = 0; a < 12; a++) {
				int x = (int) Math.round(d * Math.cos(Math.PI * a / 6));
				int z = (int) Math.round(d * Math.sin(Math.PI * a / 6));
				values.add(random.sampleBlockValueUncached(settings.noiseRouter().continents(), x, 0, z));
				for (int y : new int[] {-40, 40, 62, 63, 64, 80, 120}) {
					values.add(random.sampleBlockValueUncached(settings.noiseRouter().finalDensity(), x, y, z));
				}
			}
		}
		return values;
	}

	private static void collect(JsonElement element, List<JsonObject> nodes) {
		if (element.isJsonObject()) {
			JsonObject object = element.getAsJsonObject();
			if (object.has("radius") || object.has("shape")) {
				nodes.add(object);
			}
			object.entrySet().forEach(entry -> collect(entry.getValue(), nodes));
		} else if (element.isJsonArray()) {
			element.getAsJsonArray().forEach(child -> collect(child, nodes));
		}
	}
}
