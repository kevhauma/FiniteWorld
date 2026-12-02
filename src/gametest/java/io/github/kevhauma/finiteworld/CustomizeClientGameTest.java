package io.github.kevhauma.finiteworld;

import io.github.kevhauma.finiteworld.client.FiniteRadiusScreen;
import io.github.kevhauma.finiteworld.shape.IslandShape;
import io.github.kevhauma.finiteworld.shape.Triangle;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;

import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.tabs.TabNavigationBar;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;

/**
 * UI-2 in a real client: Finite is a World Type with a Customize button, and Customize's shape button reaches Triangle, which
 * Done applies to the world. Also saves the README's two screenshots (create-world-finite.png, customize-finite.png).
 */
public class CustomizeClientGameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		context.runOnClient(minecraft -> CreateWorldScreen.openFresh(minecraft, () -> minecraft.gui.setScreen(new TitleScreen())));
		context.waitForScreen(CreateWorldScreen.class);
		context.runOnClient(minecraft -> {
			CreateWorldScreen screen = (CreateWorldScreen) minecraft.gui.screen();
			WorldCreationUiState state = screen.getUiState();
			state.setWorldType(state.getNormalPresetList().stream()
				.filter(entry -> entry.preset() != null && entry.preset().is(FiniteRadiusScreen.PRESET.orElseThrow()))
				.findFirst().orElseThrow());
			// The tabs are not buttons clickScreenButton finds; World is the second.
			screen.children().stream().filter(TabNavigationBar.class::isInstance).map(TabNavigationBar.class::cast)
				.findFirst().orElseThrow().selectTab(1, false);
		});
		context.waitTick();
		context.takeScreenshot(TestScreenshotOptions.of("create-world-finite").disableCounterPrefix());

		context.clickScreenButton("selectWorld.customizeType");
		context.waitForScreen(FiniteRadiusScreen.class);
		context.takeScreenshot(TestScreenshotOptions.of("customize-finite").disableCounterPrefix());

		// The shape button is the screen's first CycleButton; scrolling down steps it forward. Each step rebuilds the widgets.
		for (int i = 0; i < 3; i++) { // Round, Square, Rectangle, Triangle
			context.runOnClient(minecraft -> minecraft.gui.screen().children().stream().filter(CycleButton.class::isInstance)
				.findFirst().orElseThrow().mouseScrolled(0.0, 0.0, 0.0, -1.0));
		}
		context.clickScreenButton("gui.done");
		context.waitForScreen(CreateWorldScreen.class);
		IslandShape chosen = context.computeOnClient(minecraft ->
			FiniteRadius.of(((CreateWorldScreen) minecraft.gui.screen()).getUiState().getSettings().selectedDimensions()).orElseThrow());
		if (!chosen.equals(new Triangle(4000.0F))) {
			throw new AssertionError("Customize applied " + chosen + ", not triangle 4000");
		}
		context.clickScreenButton("gui.cancel"); // a client game test ends on the title screen
		context.waitForScreen(TitleScreen.class);
	}
}
