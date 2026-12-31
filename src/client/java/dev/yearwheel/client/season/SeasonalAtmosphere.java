package dev.yearwheel.client.season;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.climate.ClimateModel;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.foliage.FoliageModel;
import dev.yearwheel.weather.Winds;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.ARGB;
import net.minecraft.world.attribute.AmbientAdditionsSettings;
import net.minecraft.world.attribute.AmbientParticle;
import net.minecraft.world.attribute.AmbientSounds;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.levelgen.Heightmap;
import org.joml.Vector3fc;

/**
 * Sky, fog, fireflies and quiet sounds of the season, added as the last layers of the game's environment attributes.
 * The strengths are computed once per tick for the place of the camera and glide to their new values.
 */
public final class SeasonalAtmosphere {
	private static final double GLIDE = 0.04;
	private static final int FIREFLY_HEIGHT = 5;
	/** Chance per tick for a howl in a sandstorm. */
	private static final double STORM_WIND = 0.012;

	private static final Holder<SoundEvent> BIRDS = sound("ambient.spring_birds");
	private static final Holder<SoundEvent> INSECTS = sound("ambient.summer_insects");
	private static final Holder<SoundEvent> NIGHT_INSECTS = sound("ambient.summer_night_insects");
	private static final Holder<SoundEvent> AUTUMN_WIND = sound("ambient.autumn_wind");
	private static final Holder<SoundEvent> WINTER_WIND = sound("ambient.winter_wind");

	/** Strengths from 0 to 1. {@code day} is the brightness of the sky. */
	private record State(double winter, double summer, double autumn, double springMist, double autumnMist, double day) {
		static final State NONE = new State(0, 0, 0, 0, 0, 1);

		State glideTo(State target) {
			return new State(glide(this.winter, target.winter), glide(this.summer, target.summer), glide(this.autumn, target.autumn),
				glide(this.springMist, target.springMist), glide(this.autumnMist, target.autumnMist), target.day);
		}

		private static double glide(double from, double to) {
			return from + (to - from) * GLIDE;
		}
	}

	private static volatile State state = State.NONE;
	private static ClientLevel level;
	private static boolean settled;

	private SeasonalAtmosphere() {
	}

	public static void register() {
		ClientTickEvents.END_LEVEL_TICK.register(SeasonalAtmosphere::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> level = null);
	}

	private static void tick(ClientLevel current) {
		SeasonView view = SeasonalLook.view();

		if (current != level) {
			level = current;
			settled = false;
		}

		if (view == null || !view.config.visuals.atmosphere.enabled) {
			state = State.NONE;
			return;
		}

		BlockPos pos = BlockPos.containing(Minecraft.getInstance().gameRenderer.mainCamera().position());
		State target = target(current, view, pos);
		state = settled ? state.glideTo(target) : target;
		settled = true;
	}

	/** Skips the slow change, for screenshots and tests. */
	public static void settle() {
		settled = false;
	}

	private static State target(ClientLevel level, SeasonView view, BlockPos pos) {
		YearwheelConfig.Atmosphere air = view.config.visuals.atmosphere;
		int climate = view.climate(level.getBiome(pos).value());
		FoliageModel.Place place = SeasonView.place(climate);
		double temperature = view.meanTemperature(place, pos.getY());
		double cycle = FoliageModel.leafCycle(place, view.config.visuals);
		long time = Math.floorMod(level.getOverworldClockTime(), (long) CalendarMath.DAY_TICKS);
		double lowMist = curve(air.autumnMist, view.position) * curve(air.lowMistByDay, time) * curve(air.lowMistByHeight, pos.getY());
		return new State(
			curve(air.winterSky, temperature),
			curve(air.summerSky, temperature),
			curve(air.autumnSky, view.position) * cycle,
			curve(air.springMist, view.position) * curve(air.morning, time) * cycle,
			lowMist * cycle,
			daylight(time));
	}

	/** The same times of day at which the game darkens the sky. */
	private static double daylight(long time) {
		if (time >= 133 && time <= 11867) {
			return 1;
		}

		if (time > 11867 && time < 13670) {
			return (13670 - time) / 1803.0;
		}

		return time >= 13670 && time <= 22330 ? 0 : (Math.floorMod(time - 22330, (long) CalendarMath.DAY_TICKS)) / 1803.0;
	}

	public static void addLayers(EnvironmentAttributeSystem.Builder builder, ClientLevel level) {
		builder.addTimeBasedLayer(EnvironmentAttributes.SKY_COLOR, (sky, tick) -> {
			State now = state;
			YearwheelConfig.Atmosphere air = air();
			sky = tint(sky, air.summerSkyColor, now.summer * now.day * 0.5);
			sky = tint(sky, air.autumnSkyColor, now.autumn * now.day * 0.45);
			sky = tint(sky, air.winterSkyColor, now.winter * now.day * 0.75);
			return tint(sky, air.sandstormColor, SeasonalWeather.sandstorm() * now.day * 0.85);
		});
		builder.addTimeBasedLayer(EnvironmentAttributes.FOG_COLOR, (fog, tick) -> {
			State now = state;
			YearwheelConfig.Atmosphere air = air();
			fog = tint(fog, air.heatFogColor, now.summer * now.day * 0.35);
			fog = tint(fog, air.autumnFogColor, Math.max(now.autumn * 0.4, now.autumnMist * 0.8) * now.day);
			fog = tint(fog, air.springFogColor, now.springMist * now.day * 0.7);
			fog = tint(fog, air.winterFogColor, now.winter * now.day * 0.8);
			return tint(fog, air.sandstormColor, SeasonalWeather.sandstorm() * now.day * 0.9);
		});
		builder.addTimeBasedLayer(EnvironmentAttributes.FOG_END_DISTANCE, (end, tick) -> fogEnd(end));
		builder.addTimeBasedLayer(EnvironmentAttributes.SKY_FOG_END_DISTANCE, (end, tick) -> {
			State now = state;
			return end * (float) (1 - 0.5 * Math.max(now.springMist, now.autumnMist));
		});
		builder.addTimeBasedLayer(EnvironmentAttributes.SKY_LIGHT_COLOR, (light, tick) -> {
			State now = state;
			return tint(light, air().coldNightLight, now.winter * (1 - now.day) * 0.4);
		});
		builder.addPositionalLayer(EnvironmentAttributes.AMBIENT_PARTICLES, (particles, pos, biomes) -> {
			State now = state;
			double chance = now.summer * air().fireflies * (now.day == 0 ? 1 : 0);
			return chance <= 0 || !nearGround(level, BlockPos.containing(pos)) ? particles
				: with(particles, new AmbientParticle(ParticleTypes.FIREFLY, (float) chance));
		});
		builder.addPositionalLayer(EnvironmentAttributes.AMBIENT_SOUNDS, (sounds, pos, biomes) -> {
			AmbientSounds result = sounds;

			for (AmbientAdditionsSettings addition : sounds(level, BlockPos.containing(pos))) {
				result = new AmbientSounds(result.loop(), result.mood(), with(result.additions(), addition));
			}

			return result;
		});
	}

	private static float fogEnd(float end) {
		State now = state;
		YearwheelConfig.Atmosphere air = air();
		// Blend in the density, not in the distance: half a mist should look like half a mist.
		double density = 1 / Math.max(1.0, end);
		density = Math.max(density, now.winter / air.winterHazeDistance);
		density = Math.max(density, now.summer / air.heatHazeDistance);
		density = Math.max(density, now.springMist / air.springMistDistance);
		density = Math.max(density, now.autumnMist / air.autumnMistDistance);
		density = Math.max(density, SeasonalWeather.blizzard() / SeasonalWeather.sight());
		density = Math.max(density, SeasonalWeather.sandstorm() / SeasonalWeather.sandSight());
		return (float) (1 / density);
	}

	private static List<AmbientAdditionsSettings> sounds(ClientLevel level, BlockPos pos) {
		SeasonView view = SeasonalLook.view();

		if (view == null || !view.config.visuals.sounds.enabled || level.getBrightness(LightLayer.SKY, pos) < 10) {
			return List.of();
		}

		YearwheelConfig.Sounds chances = view.config.visuals.sounds;
		State now = state;
		boolean day = now.day > 0.5;
		boolean dry = !level.isRaining();
		double spring = view.position < 1 ? Math.min(1, view.position * 4) * (1 - now.winter) : 0;
		List<AmbientAdditionsSettings> result = new ArrayList<>();
		add(result, BIRDS, day && dry ? chances.springBirds * spring : 0);
		add(result, INSECTS, day && dry ? chances.summerInsects * now.summer : 0);
		add(result, NIGHT_INSECTS, !day && dry ? chances.summerNightInsects * now.summer : 0);
		// As often as before in the usual wind of the season.
		double wind = view.config.wind.enabled ? 0.3 + 1.8 * Winds.at(level, pos).strength() : 1;
		add(result, AUTUMN_WIND, chances.autumnWind * now.autumn * wind);
		add(result, WINTER_WIND, Math.max(chances.winterWind * now.winter * wind, STORM_WIND * SeasonalWeather.sandstorm()));
		return result;
	}

	private static void add(List<AmbientAdditionsSettings> list, Holder<SoundEvent> sound, double chance) {
		if (chance > 0) {
			list.add(new AmbientAdditionsSettings(sound, chance));
		}
	}

	private static boolean nearGround(ClientLevel level, BlockPos pos) {
		int above = pos.getY() - level.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ());
		return above >= 0 && above < FIREFLY_HEIGHT;
	}

	private static YearwheelConfig.Atmosphere air() {
		SeasonView view = SeasonalLook.view();
		return view == null ? DEFAULTS : view.config.visuals.atmosphere;
	}

	private static final YearwheelConfig.Atmosphere DEFAULTS = new YearwheelConfig.Atmosphere();

	private static Vector3fc tint(Vector3fc color, String over, double share) {
		return share <= 0 ? color : ARGB.srgbLerp((float) share, color, ARGB.vector3fFromRGB24(YearwheelConfig.rgb(over)));
	}

	private static double curve(List<double[]> points, double x) {
		return ClimateModel.interpolate(points, x);
	}

	private static <T> List<T> with(List<T> list, T element) {
		List<T> result = new ArrayList<>(list);
		result.add(element);
		return result;
	}

	private static Holder<SoundEvent> sound(String name) {
		return Holder.direct(SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, name)));
	}
}
