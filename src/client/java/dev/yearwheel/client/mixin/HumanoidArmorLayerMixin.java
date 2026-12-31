package dev.yearwheel.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.yearwheel.client.body.LiningLook;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.EquipmentAsset;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The lining goes under the armor: it is drawn first, the armor one step later than usual. */
@Mixin(HumanoidArmorLayer.class)
abstract class HumanoidArmorLayerMixin {
	@WrapOperation(method = "renderArmorPiece", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/entity/layers/EquipmentLayerRenderer;renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;II)I"))
	private <S> int yearwheel$lining(EquipmentLayerRenderer renderer, EquipmentClientInfo.LayerType layer, ResourceKey<EquipmentAsset> asset,
		Model<? super S> model, S state, ItemStack armor, PoseStack pose, SubmitNodeCollector collector, int light, int outline,
		Operation<Integer> original) {
		if (LiningLook.submit(layer, model, state, armor, pose, collector, light, outline, 1)) {
			return renderer.renderLayers(layer, asset, model, state, armor, pose, collector, light, null, outline, 2);
		}

		return original.call(renderer, layer, asset, model, state, armor, pose, collector, light, outline);
	}
}
