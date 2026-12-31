package dev.yearwheel.client.season;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Changes how many and which leaves drop from a leaf block. */
public final class FallingLeaves {
	private static final float MAX_CHANCE = 0.2F;
	/** The cherry petal is pink by itself, in autumn a brown leaf falls instead. */
	private static final int AUTUMN_CHERRY = 0xFFD98A5A;

	private FallingLeaves() {
	}

	public static float chance(float vanilla, ClientLevel level, BlockPos pos) {
		SeasonView view = SeasonalLook.view();

		if (view == null) {
			return vanilla;
		}

		BlockState state = level.getBlockState(pos);

		if (SeasonalLook.bare(state, level, pos)) {
			return 0;
		}

		double fall = SeasonalLook.leafFall(state, level, pos);
		return fall == 0 ? vanilla : Math.max(vanilla, Math.min(MAX_CHANCE, (float) (vanilla * (1 + fall * (view.config.visuals.leafFallParticles - 1)))));
	}

	public static ParticleOptions particle(ParticleOptions vanilla, ClientLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.is(Blocks.CHERRY_LEAVES) && SeasonalLook.leafFall(state, level, pos) > 0.3
			? ColorParticleOption.create(ParticleTypes.TINTED_LEAVES, AUTUMN_CHERRY)
			: vanilla;
	}
}
