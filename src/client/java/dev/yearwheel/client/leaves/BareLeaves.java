package dev.yearwheel.client.leaves;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.foliage.DeciduousLeaves;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.fabricmc.fabric.api.client.model.loading.v1.SimpleUnbakedExtraModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;

/** Loads the branches that replace leaves in winter and wraps the leaf models. The blocks stay what they are. */
public final class BareLeaves {
	/** Differently grown branches, so a crown does not look like wallpaper. */
	private static final int VARIANTS = 4;
	/** Their texture has its own color, so the season is multiplied into it instead of being the block's tint. */
	private static final Set<String> COLORED_TEXTURE = Set.of("cherry", "pale_oak");

	private BareLeaves() {
	}

	public static void register() {
		Map<Block, List<ExtraModelKey<BlockStateModel>>> keys = new LinkedHashMap<>();
		DeciduousLeaves.SPECIES.forEach((block, name) -> {
			List<ExtraModelKey<BlockStateModel>> variants = new ArrayList<>();

			for (int i = 0; i < VARIANTS; i++) {
				String label = "yearwheel bare " + name + " " + i;
				variants.add(ExtraModelKey.create(() -> label));
			}

			keys.put(block, List.copyOf(variants));
		});

		ModelLoadingPlugin.register(context -> {
			keys.forEach((block, variants) -> {
				for (int i = 0; i < VARIANTS; i++) {
					context.addModel(variants.get(i), SimpleUnbakedExtraModel.blockStateModel(Identifier.fromNamespaceAndPath(
						Yearwheel.MOD_ID, "block/bare_leaves/" + DeciduousLeaves.SPECIES.get(block) + "_" + i)));
				}
			});
			context.modifyBlockModelAfterBake().register(ModelModifier.WRAP_PHASE, (model, bake) -> {
				Block block = bake.state().getBlock();

				if (!(block instanceof LeavesBlock)) {
					return model;
				}

				// Leaves placed by a player and evergreens keep their look, they only have to be whole next to bare branches.
				return DeciduousLeaves.follows(bake.state())
					? new SeasonalLeavesModel(model, keys.get(block), COLORED_TEXTURE.contains(DeciduousLeaves.SPECIES.get(block)))
					: new LeavesModel(model);
			});
		});
	}
}
