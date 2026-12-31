package dev.yearwheel.client.leaves;

import dev.yearwheel.client.season.SeasonalLook;
import dev.yearwheel.foliage.FoliageModel;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

final class SeasonalLeavesModel extends WrapperBlockStateModel {
	private static final int WHITE = 0xFFFFFFFF;

	private final List<ExtraModelKey<BlockStateModel>> bareKeys;
	private final boolean coloredTexture;

	private record TintedKey(Object model, int color) {
	}

	SeasonalLeavesModel(BlockStateModel wrapped, List<ExtraModelKey<BlockStateModel>> bareKeys, boolean coloredTexture) {
		super(wrapped);
		this.bareKeys = bareKeys;
		this.coloredTexture = coloredTexture;
	}

	@Override
	public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<@Nullable Direction> cullTest) {
		BlockStateModel bare = this.bareModel(level, pos, state);

		if (bare == null) {
			int color = this.color(level, pos, state);

			if (color == WHITE) {
				super.emitQuads(emitter, level, pos, state, random, cullTest);
				return;
			}

			emitter.pushTransform(quad -> {
				quad.multiplyColor(color);
				return true;
			});

			try {
				super.emitQuads(emitter, level, pos, state, random, cullTest);
			} finally {
				emitter.popTransform();
			}

			return;
		}

		// Parts are emitted directly: the default emitQuads turns every leaf block solid when "cutout leaves" is off,
		// which would paint the gaps between branches black.
		List<BlockStateModelPart> parts = new ArrayList<>(1);
		bare.collectParts(random, parts);

		for (BlockStateModelPart part : parts) {
			part.emitQuads(emitter, cullTest);
		}
	}

	@Override
	public @Nullable Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
		BlockStateModel bare = this.bareModel(level, pos, state);

		if (bare != null) {
			return bare;
		}

		Object key = super.createGeometryKey(level, pos, state, random);
		int color = this.color(level, pos, state);
		return key == null || color == WHITE ? key : new TintedKey(key, color);
	}

	private int color(BlockAndTintGetter level, BlockPos pos, BlockState state) {
		return this.coloredTexture ? SeasonalLook.leaves(state, WHITE, level, pos) : WHITE;
	}

	private @Nullable BlockStateModel bareModel(BlockAndTintGetter level, BlockPos pos, BlockState state) {
		if (!SeasonalLook.bare(state, level, pos)) {
			return null;
		}

		int variant = (int) (FoliageModel.hash(pos.getZ(), pos.getX(), pos.getY()) * this.bareKeys.size());
		return Minecraft.getInstance().getModelManager().getModel(this.bareKeys.get(variant));
	}
}
