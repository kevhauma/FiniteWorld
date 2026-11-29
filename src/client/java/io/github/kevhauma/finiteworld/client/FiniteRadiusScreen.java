package io.github.kevhauma.finiteworld.client;

import io.github.kevhauma.finiteworld.FiniteRadius;
import io.github.kevhauma.finiteworld.FiniteWorld;
import io.github.kevhauma.finiteworld.IslandShape;

import java.util.Optional;
import java.util.function.Consumer;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.PresetEditor;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.presets.WorldPreset;

/**
 * The Finite preset's Customize screen (UI-1, UI-2): a shape button and one size field per size the shape has, each centre to
 * edge. Done only when every field is a whole number in [MIN, MAX]. Switching shape keeps the numbers typed so far.
 */
public class FiniteRadiusScreen extends Screen {
	public static final Optional<ResourceKey<WorldPreset>> PRESET = Optional.of(ResourceKey.create(Registries.WORLD_PRESET, FiniteWorld.id("finite")));
	// A datapack can replace the preset's overworld with one that has no shape; Customize then stays on the Create World screen.
	public static final PresetEditor EDITOR = (parent, settings) -> FiniteRadius.of(settings.selectedDimensions())
		.<Screen>map(shape -> new FiniteRadiusScreen(parent, shape, chosen -> parent.getUiState()
			.updateDimensions((registries, dimensions) -> FiniteRadius.withShape(dimensions, registries, chosen))))
		.orElse(parent);

	// Built afresh by each init(): switching shape rebuilds the widgets, and a reused layout would keep the old ones.
	private HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this);
	private final Screen parent;
	private final Consumer<IslandShape> apply;
	private Choice choice;
	// The radius (round or triangle), the square's size, or the rectangle's east–west size; then its north–south size.
	private String first;
	private String second;

	private FiniteRadiusScreen(Screen parent, IslandShape shape, Consumer<IslandShape> apply) {
		super(Component.translatable("createWorld.customize.finiteworld.title"));
		this.parent = parent;
		this.apply = apply;
		this.choice = switch (shape) {
			case IslandShape.Circle c -> Choice.ROUND;
			case IslandShape.Rectangle r -> r.radiusX() == r.radiusZ() ? Choice.SQUARE : Choice.RECTANGLE;
			case IslandShape.Triangle t -> Choice.TRIANGLE;
		};
		// A triangle's bounding box is wider than its radius.
		this.first = Integer.toString((int) (shape instanceof IslandShape.Triangle t ? t.radius() : shape.halfX()));
		this.second = Integer.toString((int) shape.halfZ());
	}

	@Override
	protected void init() {
		this.layout = new HeaderAndFooterLayout(this);
		this.layout.addTitleHeader(this.title, this.font);
		LinearLayout footer = this.layout.addToFooter(LinearLayout.horizontal().spacing(8));
		Button done = footer.addChild(Button.builder(CommonComponents.GUI_DONE, button -> {
			this.apply.accept(this.shape().orElseThrow());
			this.onClose();
		}).build());
		footer.addChild(Button.builder(CommonComponents.GUI_CANCEL, button -> this.onClose()).build());
		done.active = this.shape().isPresent();

		LinearLayout contents = this.layout.addToContents(LinearLayout.vertical().spacing(4));
		contents.defaultCellSetting().alignHorizontallyCenter();
		contents.addChild(CycleButton.builder(Choice::label, this.choice).withValues(Choice.values())
			.create(Component.translatable("createWorld.customize.finiteworld.shape"), (button, next) -> {
				if (next == Choice.RECTANGLE) {
					// Square 4,000 becomes Rectangle 4,000 × 4,000.
					this.second = this.first;
				}
				this.choice = next;
				this.rebuildWidgets();
			}));
		EditBox firstField = this.sizeField(contents, done, this.choice.firstLabel, this.first, text -> this.first = text);
		if (this.choice == Choice.RECTANGLE) {
			this.sizeField(contents, done, "createWorld.customize.finiteworld.north_south", this.second, text -> this.second = text);
		}
		contents.addChild(new StringWidget(Component.translatable("createWorld.customize.finiteworld.range", FiniteRadius.MIN, FiniteRadius.MAX), this.font));

		this.layout.visitWidgets(this::addRenderableWidget);
		this.setInitialFocus(firstField);
		this.repositionElements();
	}

	private EditBox sizeField(LinearLayout contents, Button done, String label, String value, Consumer<String> store) {
		contents.addChild(new StringWidget(Component.translatable(label), this.font));
		EditBox field = contents.addChild(new EditBox(this.font, 200, 20, Component.translatable(label)));
		field.setValue(value);
		field.setResponder(text -> {
			store.accept(text);
			done.active = this.shape().isPresent();
		});
		return field;
	}

	/** The shape the fields describe, if every field the choice shows is a valid size. */
	private Optional<IslandShape> shape() {
		Optional<Integer> first = FiniteRadius.parse(this.first).stream().boxed().findFirst();
		return switch (this.choice) {
			case ROUND -> first.map(IslandShape.Circle::new);
			case SQUARE -> first.map(size -> new IslandShape.Rectangle(size, size));
			case TRIANGLE -> first.map(IslandShape.Triangle::new);
			case RECTANGLE -> first.flatMap(x -> FiniteRadius.parse(this.second).stream().<IslandShape>mapToObj(z -> new IslandShape.Rectangle(x, z)).findFirst());
		};
	}

	@Override
	protected void repositionElements() {
		this.layout.arrangeElements();
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(this.parent);
	}

	private enum Choice {
		ROUND("round", "createWorld.customize.finiteworld.radius"),
		SQUARE("square", "createWorld.customize.finiteworld.size"),
		RECTANGLE("rectangle", "createWorld.customize.finiteworld.east_west"),
		TRIANGLE("triangle", "createWorld.customize.finiteworld.radius");

		private final Component label;
		private final String firstLabel;

		Choice(String name, String firstLabel) {
			this.label = Component.translatable("createWorld.customize.finiteworld.shape." + name);
			this.firstLabel = firstLabel;
		}

		private Component label() {
			return this.label;
		}
	}
}
