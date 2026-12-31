package dev.yearwheel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.yearwheel.config.ConfigIO;
import dev.yearwheel.config.YearwheelConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The file is the one version 1.0.0 writes, with a few things changed by hand. */
class ConfigUpdateTest {
	@Test
	void aFileOfVersionOneGetsTheNewDefaults(@TempDir Path folder) throws IOException {
		Path file = folder.resolve("yearwheel.json");
		String old;

		try (var stream = ConfigUpdateTest.class.getResourceAsStream("/yearwheel-defaults-1.json")) {
			old = new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
		}

		old = old.replace("\"seasonLengthDays\": 12", "\"seasonLengthDays\": 20");
		Files.writeString(file, old);
		YearwheelConfig config = ConfigIO.load(file);
		YearwheelConfig fresh = new YearwheelConfig();
		assertEquals(20, config.calendar.seasonLengthDays);
		assertEquals(fresh.roofs.breaksPerMinute, config.roofs.breaksPerMinute);
		assertEquals(fresh.visuals.savannaGrassColors.getFirst().at, config.visuals.savannaGrassColors.getFirst().at);
		assertEquals(fresh.visuals.grassColors.size(), config.visuals.grassColors.size());
		assertEquals(old, Files.readString(folder.resolve("yearwheel.json.v1")));
		String now = Files.readString(file);
		assertTrue(now.contains("droughtChance") && now.contains("duneLayers") && !now.contains("savannaWetSeason"));

		// Only once, and never what somebody has chosen.
		ConfigIO.load(file);
		assertEquals(now, Files.readString(file));
		String own = old.replace("#8db24a", "#00ff00").replaceFirst("\"minecraft:desert\"", "\"example:dunes\"");
		Files.writeString(file, own);
		assertEquals("#00ff00", ConfigIO.load(file).visuals.savannaGrassColors.get(1).color);
		assertTrue(ConfigIO.load(file).climate.biomes.containsKey("example:dunes") && !ConfigIO.load(file).climate.biomes.containsKey("minecraft:desert"));
		assertTrue(ConfigIO.load(file).climate.biomes.containsKey("minecraft:ice_caves"), "entries of a list got lost");
		assertFalse(Files.readString(file).contains("savannaWetSeason"));
	}

	@Test
	void aFileNobodyMayWriteToStillCounts(@TempDir Path folder) throws IOException {
		Path file = folder.resolve("yearwheel.json");
		Files.writeString(file, "{\"calendar\": {\"seasonLengthDays\": 20}}");
		assertTrue(file.toFile().setReadOnly());

		try {
			assertEquals(20, ConfigIO.load(file).calendar.seasonLengthDays);
		} finally {
			file.toFile().setWritable(true);
		}
	}
}
