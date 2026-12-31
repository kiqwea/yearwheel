package dev.yearwheel.client;

import dev.yearwheel.SidedSeason;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.client.body.BodyHud;
import dev.yearwheel.client.body.BreathPuffs;
import dev.yearwheel.client.body.WindPush;
import dev.yearwheel.client.glow.GlowRenderer;
import dev.yearwheel.client.heat.HeatSurfaces;
import dev.yearwheel.client.heat.Smoke;
import dev.yearwheel.client.heat.TemperatureOverlay;
import dev.yearwheel.client.leaves.BareLeaves;
import dev.yearwheel.client.season.SeasonalAtmosphere;
import dev.yearwheel.client.season.SeasonalColors;
import dev.yearwheel.client.season.SeasonalLook;
import dev.yearwheel.client.season.SeasonalWeather;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

public final class YearwheelClient implements ClientModInitializer {
	public static final KeyMapping.Category KEYS = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "main"));

	@Override
	public void onInitializeClient() {
		ClientSeason.register();
		SidedSeason.setClient(ClientSeason::calendarTicks, ClientSeason::lastStorm, ClientSeason::windSalt, ClientSeason::config);
		SeasonalLook.register();
		SeasonalColors.register();
		SeasonalAtmosphere.register();
		SeasonalWeather.register();
		BareLeaves.register();
		GlowRenderer.register();
		TemperatureOverlay.register();
		HeatSurfaces.register();
		Smoke.register();
		BodyHud.register();
		BreathPuffs.register();
		WindPush.register();
	}
}
