package dev.yearwheel;

import dev.yearwheel.body.BodyService;
import dev.yearwheel.body.Breath;
import dev.yearwheel.body.Lining;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.command.SeasonCommand;
import dev.yearwheel.config.ConfigIO;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.foliage.LeafLitterService;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.heat.HeatViews;
import dev.yearwheel.heat.SmokeHarm;
import dev.yearwheel.mobs.AnimalService;
import dev.yearwheel.mobs.AnimalState;
import dev.yearwheel.mobs.HerdService;
import dev.yearwheel.mobs.VillageService;
import dev.yearwheel.nature.ChunkRecords;
import dev.yearwheel.nature.LooseSnow;
import dev.yearwheel.nature.NatureEvents;
import dev.yearwheel.nature.NatureService;
import dev.yearwheel.nature.RoofSnow;
import dev.yearwheel.nature.Shelter;
import dev.yearwheel.network.Networking;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Yearwheel implements ModInitializer {
	public static final String MOD_ID = "yearwheel";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static YearwheelConfig config = new YearwheelConfig();

	/** The config of this game. A client must use the copy of the server it plays on instead. */
	public static YearwheelConfig config() {
		return config;
	}

	@Override
	public void onInitialize() {
		config = ConfigIO.load(FabricLoader.getInstance().getConfigDir().resolve("yearwheel.json"));
		ModBlocks.register();
		ModItems.register();
		Lining.register();
		Networking.register();
		ChunkRecords.register();
		AnimalState.register();
		SeasonService.register();
		LeafLitterService.register();
		HeatField.register();
		HeatViews.register();
		SmokeHarm.register();
		BodyService.register();
		Breath.register();
		Shelter.register();
		LooseSnow.register();
		NatureService.register();
		NatureEvents.register();
		RoofSnow.register();
		AnimalService.register();
		HerdService.register();
		VillageService.register();
		SeasonCommand.register();
		LOGGER.info("Yearwheel loaded");
	}
}
