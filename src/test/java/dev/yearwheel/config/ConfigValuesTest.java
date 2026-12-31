package dev.yearwheel.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import dev.yearwheel.heat.HeatKernel;
import dev.yearwheel.heat.HeatMaterial;
import dev.yearwheel.heat.HeatRates;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Whatever somebody writes into the file is either refused with a message or works. */
class ConfigValuesTest {
	private static final JsonElement[] ODD = {JsonNull.INSTANCE, new JsonPrimitive(0), new JsonPrimitive(-1), new JsonPrimitive(3), new JsonPrimitive(1e9),
		new JsonPrimitive("text"), new JsonPrimitive(true), new JsonArray(), new JsonObject()};

	@Test
	void oddValuesNeverBreakTheGame() {
		List<String> broken = new ArrayList<>();
		String defaults = ConfigIO.toJson(new YearwheelConfig());
		change(JsonParser.parseString(defaults).getAsJsonObject(), "", defaults, broken);
		assertEquals(List.of(), broken);
	}

	@Test
	void aMistakeOnlyCostsItsSection(@TempDir Path folder) throws IOException {
		Path file = folder.resolve("yearwheel.json");
		String text = "{\"version\": 2, \"calendar\": {\"seasonLengthDays\": 20}, \"heat\": {\"stepTicks\": -5}, \"hud\": {\"fahrenheit\": true}}";
		Files.writeString(file, text);
		YearwheelConfig config = ConfigIO.load(file);
		assertEquals(20, config.calendar.seasonLengthDays);
		assertEquals(5, config.heat.stepTicks);
		assertEquals(true, config.hud.fahrenheit);
		assertEquals(text, Files.readString(file));
		Files.writeString(file, "{\"calendar\": ");
		assertEquals(12, ConfigIO.load(file).calendar.seasonLengthDays);
	}

	/** Puts every odd value in the place of every value there is, one at a time. */
	private static void change(JsonObject at, String path, String defaults, List<String> broken) {
		for (String name : List.copyOf(at.keySet())) {
			String here = path + "/" + name;

			for (JsonElement odd : ODD) {
				JsonObject root = JsonParser.parseString(defaults).getAsJsonObject();
				JsonObject parent = root;

				for (String step : path.isEmpty() ? new String[0] : path.substring(1).split("/")) {
					parent = parent.getAsJsonObject(step);
				}

				parent.add(name, odd);
				String problem = problem(root.toString());

				if (problem != null) {
					broken.add(here + " = " + odd + ": " + problem);
				}
			}

			if (at.get(name) instanceof JsonObject inside && !here.contains("biomes") && !here.contains("Colors")) {
				change(inside, here, defaults, broken);
			}
		}
	}

	private static String problem(String json) {
		YearwheelConfig config;

		try {
			config = ConfigIO.parse(json);
		} catch (IllegalArgumentException | JsonParseException refused) {
			return null;
		} catch (RuntimeException e) {
			return "crashes with " + e;
		}

		try {
			return heat(config.heat);
		} catch (RuntimeException e) {
			return "heat crashes with " + e;
		}
	}

	/** Heat must not grow by itself: no cell ever gets hotter than the hottest or colder than the coldest one at the start. */
	private static String heat(YearwheelConfig.Heat heat) {
		HeatKernel.Rates rates = HeatRates.of(heat);
		Random random = new Random(1);
		byte[] materials = new byte[HeatKernel.SIZE];
		float[] now = new float[HeatKernel.SIZE];
		float[] next = new float[HeatKernel.SIZE];

		for (int i = 0; i < materials.length; i++) {
			// Pieces of the same material, so that every one of them also touches itself.
			materials[i] = (byte) (i / 40 % HeatMaterial.COUNT);
			now[i] = random.nextFloat() * 100;
		}

		for (int step = 0; step < 30; step++) {
			HeatKernel.rise(now, materials, rates, step % 2 == 1);
			HeatKernel.step(now, next, materials, rates);
			float[] old = now;
			now = next.clone();
			next = old;
		}

		for (float value : now) {
			if (!(value >= -1 && value <= 101)) {
				return "heat gets to " + value;
			}
		}

		return Arrays.stream(new double[]{heat.poolCapacity}).allMatch(Double::isFinite) ? null : "not a number";
	}
}
