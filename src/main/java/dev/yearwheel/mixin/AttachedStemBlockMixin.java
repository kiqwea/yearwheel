package dev.yearwheel.mixin;

import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

/** A stem with its fruit still freezes; the fruit itself does not. */
@Mixin(AttachedStemBlock.class)
abstract class AttachedStemBlockMixin extends VegetationBlock {
	private AttachedStemBlockMixin(Properties properties) {
		super(properties);
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return true;
	}
}
