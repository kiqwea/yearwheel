package dev.yearwheel.foliage;

import java.util.Map;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Leaves that change color and fall. Leaves placed by a player are building material and never take part. */
public final class DeciduousLeaves {
	/** Block to the name used for its bare model and its colors in the config. */
	public static final Map<Block, String> SPECIES = Map.of(
		Blocks.OAK_LEAVES, "oak",
		Blocks.DARK_OAK_LEAVES, "dark_oak",
		Blocks.BIRCH_LEAVES, "birch",
		Blocks.PALE_OAK_LEAVES, "pale_oak",
		Blocks.CHERRY_LEAVES, "cherry");

	private DeciduousLeaves() {
	}

	public static boolean follows(BlockState state) {
		return SPECIES.containsKey(state.getBlock()) && !state.getValue(LeavesBlock.PERSISTENT);
	}
}
