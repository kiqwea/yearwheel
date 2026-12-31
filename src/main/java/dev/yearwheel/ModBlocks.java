package dev.yearwheel;

import dev.yearwheel.nature.SandLayerBlock;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

public final class ModBlocks {
	public static final SandLayerBlock BLOWN_SAND = sand("blown_sand", Blocks.SAND);
	public static final SandLayerBlock BLOWN_RED_SAND = sand("blown_red_sand", Blocks.RED_SAND);

	private ModBlocks() {
	}

	/** Not solid for height maps, like snow: the ground is what lies below it. */
	private static SandLayerBlock sand(String name, Block of) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, name));
		return Registry.register(BuiltInRegistries.BLOCK, key, new SandLayerBlock(of, BlockBehaviour.Properties.of()
			.setId(key)
			.mapColor(of.defaultMapColor())
			.replaceable()
			.forceSolidOff()
			.strength(0.3F)
			.sound(BlockSoundSets.SAND)
			.isSuffocating((state, level, pos) -> false)
			.pushReaction(PushReaction.POPPED)));
	}

	/** A grain of sand in a storm. */
	public static final SimpleParticleType SAND_GRAIN = FabricParticleTypes.simple();

	static void register() {
		Registry.register(BuiltInRegistries.PARTICLE_TYPE, Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "sand_grain"), SAND_GRAIN);
	}
}
