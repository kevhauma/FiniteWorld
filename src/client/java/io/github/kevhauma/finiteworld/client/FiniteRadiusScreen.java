package io.github.kevhauma.finiteworld.client;

import io.github.kevhauma.finiteworld.FiniteRadius;
import io.github.kevhauma.finiteworld.FiniteWorld;
import io.github.kevhauma.finiteworld.anchor.InlandOceans;
import io.github.kevhauma.finiteworld.shape.IslandShape;
import io.github.kevhauma.finiteworld.shape.ShapeKind;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.google.gson.JsonObject;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.PresetEditor;
import net.minecraft.core.registries.Registries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.presets.WorldPreset;

/**
 * The Finite preset's Customize screen (UI-1, UI-2): a shape button and one size field per size the shape has, each centre to
 * edge, then an inland oceans button. Done only when every field is a whole number in [MIN, MAX]. Switching shape keeps the numbers typed so far.
 */
public class FiniteRadiusScreen extends Screen {
	public static final Optional<ResourceKey<WorldPreset>> PRESET = Optional.of(ResourceKey.create(Registries.WORLD_PRESET, FiniteWorld.id("finite")));
	// A datapack can replace the preset's overworld with one that has no shape; Customize then stays on the Create World screen.
	public static final PresetEditor EDITOR = (parent, settings) -> FiniteRadius.of(settings.selectedDimensions())
		.<Screen>map(shape -> new FiniteRadiusScreen(parent, shape, FiniteRadius.inlandOceans(settings.selectedDimensions()).orElse(InlandOceans.NORMAL),
			(chosen, oceans) -> parent.getUiState().updateDimensions((registries, dimensions) ->
				FiniteRadius.withInlandOceans(FiniteRadius.withShape(dimensions, registries, chosen), registries, oceans))))
		.orElse(parent);
	private static final String KEY = "createWorld.customize.finiteworld.";

	// Built afresh by each init(): switching shape rebuilds the widgets, and a reused layout would keep the old ones.
	private HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this);
	private final Screen parent;
	private final BiConsumer<IslandShape, InlandOceans> apply;
	private ShapeKind<?> kind;
	private InlandOceans oceans;
	// The numbers typed so far, one per field, as many as the kind with the most sizes; switching shape keeps them.
	private final List<String> typed;

	private FiniteRadiusScreen(Screen parent, IslandShape shape, InlandOceans oceans, BiConsumer<IslandShape, InlandOceans> apply) {
		super(Component.translatable("createWorld.customize.finiteworld.title"));
		this.parent = parent;
		this.apply = apply;
		this.oceans = oceans;
		// The first kind that describes it, so an equal rectangle opens as Square.
		this.kind = ShapeKind.all().stream().filter(kind -> kind.describes(shape)).findFirst().orElseThrow();
		List<Float> sizes = this.kind.valuesOf(shape);
		this.typed = IntStream.range(0, ShapeKind.all().stream().mapToInt(kind -> kind.sizes().size()).max().orElseThrow())
			.mapToObj(i -> whole(sizes.get(i < sizes.size() ? i : 0)))
			.collect(Collectors.toCollection(ArrayList::new));
	}

	@Override
	protected void init() {
		this.layout = new HeaderAndFooterLayout(this);
		this.layout.addTitleHeader(this.title, this.font);
		LinearLayout footer = this.layout.addToFooter(LinearLayout.horizontal().spacing(8));
		Button done = footer.addChild(Button.builder(CommonComponents.GUI_DONE, button -> {
			this.apply.accept(this.shape().orElseThrow(), this.oceans);
			this.onClose();
		}).build());
		footer.addChild(Button.builder(CommonComponents.GUI_CANCEL, button -> this.onClose()).build());
		done.active = this.shape().isPresent();

		LinearLayout contents = this.layout.addToContents(LinearLayout.vertical().spacing(4));
		contents.defaultCellSetting().alignHorizontallyCenter();
		contents.addChild(CycleButton.<ShapeKind<?>>builder(kind -> Component.translatable(KEY + "shape." + kind.name()), this.kind)
			.withValues(ShapeKind.all())
			.create(Component.translatable(KEY + "shape"), (button, next) -> {
				// Each later field starts at its size's start, or else the first field: Square 4,000 becomes Rectangle 4,000 × 4,000.
				IntStream.range(1, next.sizes().size()).forEach(i ->
					this.typed.set(i, next.sizes().get(i).start().map(FiniteRadiusScreen::whole).orElse(this.typed.getFirst())));
				this.kind = next;
				this.rebuildWidgets();
			}));
		List<EditBox> fields = IntStream.range(0, this.kind.sizes().size())
			.mapToObj(i -> this.sizeField(contents, done, KEY + this.kind.sizes().get(i).label(), i))
			.toList();
		contents.addChild(new StringWidget(Component.translatable(KEY + "range", FiniteRadius.MIN, FiniteRadius.MAX), this.font));
		// A shape with a rule of its own has a "<name>_rule" line, given THINNEST.
		String rule = KEY + this.kind.name() + "_rule";
		if (Language.getInstance().has(rule)) {
			contents.addChild(new StringWidget(Component.translatable(rule, (int) IslandShape.THINNEST), this.font));
		}
		contents.addChild(CycleButton.<InlandOceans>builder(oceans -> Component.translatable(KEY + "inland_oceans." + oceans.getSerializedName()), this.oceans)
			.withValues(InlandOceans.values())
			.create(Component.translatable(KEY + "inland_oceans"), (button, next) -> this.oceans = next));

		this.layout.visitWidgets(this::addRenderableWidget);
		this.setInitialFocus(fields.getFirst());
		this.repositionElements();
	}

	private EditBox sizeField(LinearLayout contents, Button done, String label, int index) {
		contents.addChild(new StringWidget(Component.translatable(label), this.font));
		EditBox field = contents.addChild(new EditBox(this.font, 200, 20, Component.translatable(label)));
		field.setValue(this.typed.get(index));
		field.setResponder(text -> {
			this.typed.set(index, text);
			done.active = this.shape().isPresent();
		});
		return field;
	}

	/** The shape the fields describe, read as generator-settings would; an empty field is left out, so it takes its size's fallback. */
	private Optional<IslandShape> shape() {
		JsonObject config = new JsonObject();
		config.addProperty("shape", this.kind.name());
		IntStream.range(0, this.kind.sizes().size())
			.filter(i -> !this.typed.get(i).isBlank())
			.forEach(i -> config.addProperty(this.kind.sizes().get(i).name(), this.typed.get(i)));
		return FiniteRadius.parseShape(config).result();
	}

	private static String whole(float size) {
		return Integer.toString((int) size);
	}

	@Override
	protected void repositionElements() {
		this.layout.arrangeElements();
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(this.parent);
	}
}
