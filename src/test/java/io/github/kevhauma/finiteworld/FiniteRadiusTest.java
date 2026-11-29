package io.github.kevhauma.finiteworld;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.OptionalInt;

import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class FiniteRadiusTest {
	@ParameterizedTest
	@ValueSource(strings = {"3000", "4000", " 5000 ", "20000"})
	void acceptsWholeNumbersInRange(String text) {
		assertEquals(OptionalInt.of(Integer.parseInt(text.strip())), FiniteRadius.parse(text));
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "2999", "20001", "-4000", "4000.5", "4e3", "abc", "99999999999"})
	void rejectsAnythingElse(String text) {
		assertEquals(OptionalInt.empty(), FiniteRadius.parse(text));
	}

	@Test
	void parsesEachGeneratorSettingsForm() {
		assertEquals(new IslandShape.Circle(5000.0F), shape("{\"radius\":5000}"));
		assertEquals(new IslandShape.Circle(5000.0F), shape("{\"radius\":\"5000\"}"));
		assertEquals(new IslandShape.Circle(3000.0F), shape("{\"shape\":\"circle\",\"radius\":3000}"));
		assertEquals(new IslandShape.Rectangle(4000.0F, 4000.0F), shape("{\"shape\":\"square\",\"radius\":4000}"));
		assertEquals(new IslandShape.Rectangle(3000.0F, 5000.0F), shape("{\"shape\":\"rectangle\",\"radius_x\":3000,\"radius_z\":5000}"));
		assertEquals(new IslandShape.Rectangle(3000.0F, 20000.0F), shape("{\"shape\":\"rectangle\",\"radius_x\":3000,\"radius_z\":20000}"));
		assertEquals(new IslandShape.Triangle(3000.0F), shape("{\"shape\":\"triangle\",\"radius\":3000}"));
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"{\"radius\":2999}",
		"{\"radius\":20001}",
		"{\"shape\":\"square\",\"radius\":2999}",
		"{\"shape\":\"triangle\",\"radius\":20001}",
		"{\"shape\":\"rectangle\",\"radius_x\":3000,\"radius_z\":20001}",
		"{\"shape\":\"rectangle\",\"radius_x\":2999,\"radius_z\":5000}"
	})
	void rejectsSizesOutsideTheLimits(String json) {
		assertTrue(parse(json).isError(), json);
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"{\"shape\":\"rectangle\",\"radius_x\":3000}",
		"{\"shape\":\"rectangle\",\"radius\":3000}",
		"{\"shape\":\"square\",\"radius_x\":3000}",
		"{\"shape\":\"triangle\",\"radius_x\":3000}",
		"{\"radius_x\":3000,\"radius_z\":5000}",
		"{\"shape\":\"circle\"}"
	})
	void rejectsAMissingField(String json) {
		assertTrue(parse(json).isError(), json);
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"{\"radius\":\"abc\"}",
		"{\"radius\":4000.5}",
		"{\"radius\":{\"value\":4000}}",
		"{\"radius\":[4000]}",
		"{\"radius\":true}",
		"{\"shape\":\"square\",\"radius\":\"\"}"
	})
	void rejectsNonNumbers(String json) {
		assertTrue(parse(json).isError(), json);
	}

	@ParameterizedTest
	@ValueSource(strings = {"{\"shape\":\"hexagon\",\"radius\":4000}", "{\"shape\":\"Square\",\"radius\":4000}", "{\"shape\":{},\"radius\":4000}"})
	void rejectsAnUnknownShape(String json) {
		assertTrue(parse(json).isError(), json);
	}

	@Test
	void errorsNameTheField() {
		assertEquals("radius_z 20001 is not a whole number from 3000 to 20000",
			parse("{\"shape\":\"rectangle\",\"radius_x\":3000,\"radius_z\":20001}").error().orElseThrow().message());
		assertEquals("radius_z is missing", parse("{\"shape\":\"rectangle\",\"radius_x\":3000}").error().orElseThrow().message());
		assertEquals("unknown shape hexagon, expected circle, square, rectangle or triangle",
			parse("{\"shape\":\"hexagon\",\"radius\":4000}").error().orElseThrow().message());
	}

	private static DataResult<IslandShape> parse(String json) {
		return FiniteRadius.parseShape(JsonParser.parseString(json).getAsJsonObject());
	}

	private static IslandShape shape(String json) {
		return parse(json).getOrThrow();
	}
}
