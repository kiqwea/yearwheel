package dev.yearwheel.client.leaves;

import dev.yearwheel.client.season.SeasonalLook;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Any leaves next to bare branches. With "see-through leaves" off the game drops the faces between two leaf blocks,
 * but one can look through bare branches, so the faces towards them stay.
 */
class LeavesModel extends WrapperBlockStateModel {
	private static final Direction[] DIRECTIONS = Direction.values();

	LeavesModel(BlockStateModel wrapped) {
		super(wrapped);
	}

	@Override
	public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<@Nullable Direction> cullTest) {
		int open = seeThrough() ? 0 : bareSides(level, pos);

		if (open == 0) {
			super.emitQuads(emitter, level, pos, state, random, cullTest);
			return;
		}

		emitter.pushTransform(quad -> {
			// The renderer asks about the side once more, after the model.
			if (isOpen(open, quad.cullFace())) {
				quad.cullFace(null);
			}

			return true;
		});

		try {
			super.emitQuads(emitter, level, pos, state, random, side -> !isOpen(open, side) && cullTest.test(side));
		} finally {
			emitter.popTransform();
		}
	}

	@Override
	public @Nullable Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
		return !seeThrough() && bareSides(level, pos) != 0 ? null : super.createGeometryKey(level, pos, state, random);
	}

	/** Paints the leaves without gaps, as the game does with "see-through leaves" off. */
	static void pushSolid(QuadEmitter emitter) {
		emitter.pushTransform(quad -> {
			quad.chunkLayer(ChunkSectionLayer.SOLID);
			return true;
		});
	}

	/** The video setting "see-through leaves". */
	static boolean seeThrough() {
		return Minecraft.getInstance().options.cutoutLeaves().get();
	}

	private static boolean isOpen(int open, @Nullable Direction side) {
		return side != null && (open & 1 << side.ordinal()) != 0;
	}

	private static int bareSides(BlockAndTintGetter level, BlockPos pos) {
		BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
		int sides = 0;

		for (Direction side : DIRECTIONS) {
			neighbor.setWithOffset(pos, side);

			if (SeasonalLook.bare(level.getBlockState(neighbor), level, neighbor)) {
				sides |= 1 << side.ordinal();
			}
		}

		return sides;
	}
}
