package dev.yearwheel.client.season;

import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.color.block.BlockTintSources;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/** Lays the season over the vanilla tints. Items keep their normal colors. */
public final class SeasonalColors {
	/** The vanilla constants for the two species that ignore the biome. */
	private static final int SPRUCE = -10380959;
	private static final int BIRCH = -8345771;

	private SeasonalColors() {
	}

	private interface Season {
		int apply(BlockState state, int natural, BlockAndTintGetter level, BlockPos pos);
	}

	public static void register() {
		Season grass = (state, natural, level, pos) -> SeasonalLook.grass(natural, level, pos);
		BlockColorRegistry.register(List.of(over(BlockTintSources.doubleTallGrass(), grass)), Blocks.LARGE_FERN, Blocks.TALL_GRASS);
		BlockColorRegistry.register(List.of(over(BlockTintSources.grass(), grass)), Blocks.FERN, Blocks.SHORT_GRASS, Blocks.BUSH);
		BlockColorRegistry.register(List.of(over(BlockTintSources.grassBlock(), grass)), Blocks.GRASS_BLOCK);
		BlockColorRegistry.register(List.of(BlockTintSources.constant(-1), over(BlockTintSources.grass(), grass)), Blocks.PINK_PETALS, Blocks.WILDFLOWERS);
		BlockColorRegistry.register(List.of(over(BlockTintSources.foliage(), grass)), Blocks.VINE);
		BlockColorRegistry.register(List.of(over(BlockTintSources.foliage(), SeasonalLook::leaves)), Blocks.OAK_LEAVES, Blocks.DARK_OAK_LEAVES);
		BlockColorRegistry.register(List.of(over(BlockTintSources.constant(BIRCH), SeasonalLook::leaves)), Blocks.BIRCH_LEAVES);
		BlockColorRegistry.register(List.of(over(BlockTintSources.constant(SPRUCE), SeasonalLook::spruce)), Blocks.SPRUCE_LEAVES);
	}

	private static BlockTintSource over(BlockTintSource vanilla, Season season) {
		return new BlockTintSource() {
			@Override
			public int color(BlockState state) {
				return vanilla.color(state);
			}

			@Override
			public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
				return season.apply(state, vanilla.colorInWorld(state, level, pos), level, pos);
			}

			@Override
			public int colorAsTerrainParticle(BlockState state, BlockAndTintGetter level, BlockPos pos) {
				int natural = vanilla.colorAsTerrainParticle(state, level, pos);
				// The grass block breaks into untinted dirt particles.
				return natural == -1 ? natural : season.apply(state, natural, level, pos);
			}

			@Override
			public Set<Property<?>> relevantProperties() {
				return vanilla.relevantProperties();
			}
		};
	}
}
