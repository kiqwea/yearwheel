package dev.yearwheel.client.season;

import dev.yearwheel.ModBlocks;
import dev.yearwheel.SidedSeason;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.heat.Temperatures;
import dev.yearwheel.nature.CropRules;
import dev.yearwheel.weather.WindModel.Wind;
import dev.yearwheel.weather.Winds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** What weather looks and sounds like around the camera: blizzards, frost on plants, the hush of snow. */
public final class SeasonalWeather {
	private static final int BLIZZARD_FLAKES = 60;
	private static final int GRAINS = 110;
	private static final int PLANT_CHECKS = 60;
	private static final int PLANT_RADIUS = 10;
	private static final double GLIDE = 0.02;

	private static double blizzard;
	private static double sandstorm;
	private static double sandSight = 40;
	private static double sight = 30;
	private static float volume = 1;

	private SeasonalWeather() {
	}

	public static void register() {
		SandGrain.register();
		ClientTickEvents.END_LEVEL_TICK.register(SeasonalWeather::tick);
		ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((minecraft, level) -> calm());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> calm());
	}

	/** The fog of a storm does not come along through a portal. */
	private static void calm() {
		blizzard = 0;
		sandstorm = 0;
		volume = 1;
	}

	/** Strength of the blizzard around the camera, 0 to 1. */
	public static double blizzard() {
		return blizzard;
	}

	public static double sight() {
		return sight;
	}

	/** Strength of the sandstorm around the camera, 0 to 1, and how far one sees in it. */
	public static double sandstorm() {
		return sandstorm;
	}

	public static double sandSight() {
		return sandSight;
	}

	/** Factor for the volume of the sounds of the world. */
	public static float volume() {
		return volume;
	}

	private static void tick(ClientLevel level) {
		Minecraft minecraft = Minecraft.getInstance();

		if (SidedSeason.ticks(level) < 0 || minecraft.isPaused()) {
			blizzard = 0;
			sandstorm = 0;
			volume = 1;
			return;
		}

		YearwheelConfig config = SidedSeason.config(level);
		Vec3 camera = minecraft.gameRenderer.mainCamera().position();
		BlockPos pos = BlockPos.containing(camera);
		double severe = Winds.severity(level);
		sight = Math.max(8, config.weather.blizzardSight + (config.weather.severeSight - config.weather.blizzardSight) * severe);
		sandSight = Math.max(8, config.weather.sandstormSight + (config.weather.severeSandstormSight - config.weather.sandstormSight) * severe);
		boolean outside = level.getBrightness(LightLayer.SKY, pos) >= 8;
		boolean snowing = level.isThundering() && level.getPrecipitationAt(pos) == Biome.Precipitation.SNOW;
		blizzard += ((outside && snowing ? 1 : 0) - blizzard) * GLIDE;
		sandstorm += ((outside ? Winds.sandstorm(level, pos) : 0) - sandstorm) * GLIDE;

		if (level.getGameTime() % 20 == 0) {
			volume = config.visuals.sounds.enabled && snowAround(level, pos) ? (float) Math.max(0, Math.min(1, config.visuals.sounds.snowVolume)) : 1;
		}

		RandomSource random = level.getRandom();

		if (outside && snowing) {
			drive(level, camera, random, ParticleTypes.SNOWFLAKE, BLIZZARD_FLAKES * blizzard * (1 + severe), -0.08);
		}

		if (outside && sandstorm > 0.02) {
			drive(level, camera, random, ModBlocks.SAND_GRAIN, GRAINS * sandstorm * (1 + severe), -0.01);
		}

		frost(level, pos, random, config);
		DryingWater.tick(level, pos, random);
	}

	/** Dense snow or sand driven by the wind, only under the open sky. */
	private static void drive(ClientLevel level, Vec3 camera, RandomSource random, ParticleOptions particle, double count, double fall) {
		Wind wind = Winds.at(level);

		for (int i = 0; i < count; i++) {
			// Most of them start on the side the wind comes from and fly past the camera.
			double before = random.nextDouble() * 24 - 8;
			double beside = random.nextDouble() * 16 - 8;
			double speed = 0.35 + random.nextDouble() * 0.2;
			double x = camera.x - wind.x() * before - wind.z() * beside;
			double y = camera.y + random.nextDouble() * 10 - 3;
			double z = camera.z - wind.z() * before + wind.x() * beside;

			if (y > level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z))) {
				level.addParticle(particle, x, y, z, wind.x() * speed, fall, wind.z() * speed);
			}
		}
	}

	/** Frost crystals on a crop that will soon be too cold to live. */
	private static void frost(ClientLevel level, BlockPos center, RandomSource random, YearwheelConfig config) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

		for (int i = 0; i < PLANT_CHECKS; i++) {
			pos.set(center.getX() + random.nextInt(PLANT_RADIUS * 2 + 1) - PLANT_RADIUS,
				center.getY() + random.nextInt(9) - 4,
				center.getZ() + random.nextInt(PLANT_RADIUS * 2 + 1) - PLANT_RADIUS);
			BlockState state = level.getBlockState(pos);

			if (CropRules.isCrop(state) && Temperatures.at(level, pos) < CropRules.of(state, config).diesBelow + config.plants.frostWarning) {
				level.addParticle(ParticleTypes.SNOWFLAKE, pos.getX() + random.nextDouble(), pos.getY() + random.nextDouble() * 0.6,
					pos.getZ() + random.nextDouble(), 0, 0.01, 0);
			}
		}
	}

	private static boolean snowAround(ClientLevel level, BlockPos center) {
		int found = 0;

		for (int x = -8; x <= 8; x += 4) {
			for (int z = -8; z <= 8; z += 4) {
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, center.getX() + x, center.getZ() + z);
				BlockPos top = new BlockPos(center.getX() + x, y, center.getZ() + z);

				if (level.getBlockState(top).is(Blocks.SNOW) || level.getBlockState(top.below()).is(Blocks.SNOW_BLOCK)) {
					found++;
				}
			}
		}

		return found >= 8;
	}
}
