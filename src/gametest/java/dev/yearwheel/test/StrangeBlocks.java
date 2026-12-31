package dev.yearwheel.test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Blocks as another mod would bring them, that Yearwheel has never heard of: no tags of ours. The game itself
 * wants whole blocks in {@code minecraft:blocks_motion}, or rain falls through them and they are no roof for anybody.
 */
final class StrangeBlocks {
	static Block marble;
	static Block timber;
	static Block chair;
	static Block oven;
	/** Needs to know where it stands, which nobody can tell in advance. */
	static Block pipe;

	private StrangeBlocks() {
	}

	static void register() {
		marble = add("marble", key -> new Block(BlockBehaviour.Properties.of().setId(key).instrument(NoteBlockInstrument.BASEDRUM).strength(1.5F)));
		timber = add("timber", key -> new Block(BlockBehaviour.Properties.of().setId(key).instrument(NoteBlockInstrument.BASS).strength(1.5F)));
		chair = add("chair", key -> new Shaped(BlockBehaviour.Properties.of().setId(key).instrument(NoteBlockInstrument.BASS).noOcclusion(), Block.box(4, 0, 4, 12, 10, 12)));
		oven = add("oven", key -> new Oven(BlockBehaviour.Properties.of().setId(key).instrument(NoteBlockInstrument.BASEDRUM)));
		pipe = add("pipe", key -> new Placed(BlockBehaviour.Properties.of().setId(key).noOcclusion().dynamicShape()));
	}

	private static Block add(String name, java.util.function.Function<ResourceKey<Block>, Block> make) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("yearwheel-test", name));
		return Registry.register(BuiltInRegistries.BLOCK, key, make.apply(key));
	}

	private static class Shaped extends Block {
		private final VoxelShape shape;

		Shaped(Properties properties, VoxelShape shape) {
			super(properties);
			this.shape = shape;
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return this.shape;
		}
	}

	private static final class Oven extends Block {
		Oven(Properties properties) {
			super(properties);
			this.registerDefaultState(this.stateDefinition.any().setValue(BlockStateProperties.LIT, true));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(BlockStateProperties.LIT);
		}
	}

	private static final class Placed extends Block {
		Placed(Properties properties) {
			super(properties);
		}

		@Override
		protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			if (!(level instanceof net.minecraft.world.level.Level)) {
				throw new IllegalStateException("no block entity here");
			}

			return Block.box(5, 0, 5, 11, 16, 11);
		}
	}
}
