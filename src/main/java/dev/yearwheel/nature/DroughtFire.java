package dev.yearwheel.nature;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.weather.Drought;
import dev.yearwheel.weather.WindModel.Wind;
import dev.yearwheel.weather.Winds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * In a drought the wind drives a fire on through dry grass. It needs grass in its way, so bare ground, water and a path
 * stop it, and it obeys the rule of the game for fire. What burns grows back when the drought is over.
 */
public final class DroughtFire {
	private static final int FARTHEST = 3;
	private static final int CROWD_REACH = 8;

	private DroughtFire() {
	}

	/** Called whenever a block of fire ticks. */
	public static void drive(ServerLevel level, BlockPos fire, RandomSource random) {
		YearwheelConfig.Weather config = Yearwheel.config().weather;

		if (config.droughtFire <= 0 || !NatureService.active(level) || !level.canSpreadFireAround(fire) || level.isRaining()) {
			return;
		}

		double drought = Drought.at(level);

		if (drought <= 0) {
			return;
		}

		Wind wind = Winds.at(level, fire);

		if (random.nextDouble() >= config.droughtFire * drought * wind.strength() * Winds.reaches(level, fire.above(), wind, true) || crowded(level, fire, config)) {
			return;
		}

		double away = 1 + random.nextInt(FARTHEST);
		double aside = (random.nextDouble() - 0.5) * away;
		int x = (int) Math.floor(fire.getX() + 0.5 + wind.x() * away - wind.z() * aside);
		int z = (int) Math.floor(fire.getZ() + 0.5 + wind.z() * away + wind.x() * aside);

		for (int up = 1; up >= -1; up--) {
			BlockPos to = new BlockPos(x, fire.getY() + up, z);

			if (level.isLoaded(to) && level.getBlockState(to).is(ModTags.TINDER)) {
				light(level, to);
				return;
			}
		}
	}

	private static boolean crowded(ServerLevel level, BlockPos fire, YearwheelConfig.Weather config) {
		int fires = 0;

		for (BlockPos near : BlockPos.betweenClosed(fire.offset(-CROWD_REACH, -2, -CROWD_REACH), fire.offset(CROWD_REACH, 2, CROWD_REACH))) {
			if (level.isLoaded(near) && level.getBlockState(near).is(Blocks.FIRE) && ++fires >= config.droughtFireMost) {
				return true;
			}
		}

		return false;
	}

	private static void light(ServerLevel level, BlockPos pos) {
		BlockState plant = level.getBlockState(pos);
		boolean tall = plant.getBlock() instanceof DoublePlantBlock;

		if (tall && plant.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER) {
			return;
		}

		BlockState flames = BaseFireBlock.getState(level, pos);

		if (!flames.canSurvive(level, pos)) {
			return;
		}

		LevelChunk chunk = level.getChunkAt(pos);

		// Fallen leaves come again in autumn by themselves.
		if (!plant.is(Blocks.LEAF_LITTER) && ChunkRecords.plant(chunk, ChunkRecords.pack(pos)) == null) {
			ChunkRecords.putPlant(chunk, new ChunkRecords.Plant(ChunkRecords.pack(pos), plant, ChunkRecords.Kind.WILD));
		}

		if (tall) {
			ChunkRecords.set(level, pos.above(), Blocks.AIR.defaultBlockState());
		}

		// The block that is placed starts to burn by itself: it schedules its first tick.
		ChunkRecords.setWeather(level, pos, flames);
	}
}
