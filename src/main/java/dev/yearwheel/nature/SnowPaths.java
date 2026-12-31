package dev.yearwheel.nature;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.config.YearwheelConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * Snow gives way under those who walk on it: where they come by often, a path forms. It is the same snow with fewer
 * layers, so the next snowfall fills it up again.
 */
public final class SnowPaths {
	/** Whoever is narrower than a grown player or villager is too light. */
	private static final float LIGHT = 0.6F;

	private SnowPaths() {
	}

	/** Somebody has come to another block. */
	public static void step(ServerLevel level, LivingEntity walker, BlockPos feet) {
		YearwheelConfig.Snow config = Yearwheel.config().snow;

		if (config.treadChance <= 0 || !walker.onGround() || walker.isSpectator() || walker.getBbWidth() < LIGHT || !NatureService.active(level)) {
			return;
		}

		BlockPos pos = level.getBlockState(feet).is(Blocks.SNOW) ? feet : feet.below();

		if (!level.getBlockState(pos).is(Blocks.SNOW) || !mayTread(level, walker, pos)) {
			return;
		}

		// The upper cell of a drift: the column gives way as a whole.
		if (level.getBlockState(pos.below()).is(Blocks.SNOW)) {
			pos = pos.below();
		}

		int depth = SeasonSnow.depth(level, pos);

		if (depth > config.treadLeast && level.getRandom().nextDouble() < (LooseSnow.at(level, pos) ? config.treadLooseChance : config.treadChance)) {
			SeasonSnow.set(level, pos.immutable(), depth - 1);
		}
	}

	private static boolean mayTread(ServerLevel level, LivingEntity walker, BlockPos pos) {
		Player player = walker instanceof Player self ? self : walker.getControllingPassenger() instanceof Player rider ? rider : null;
		return player == null ? level.getGameRules().get(GameRules.MOB_GRIEFING) : player.mayBuild() && level.mayInteract(player, pos);
	}
}
