package dev.yearwheel.client.body;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.body.Clothes;
import dev.yearwheel.body.Lining;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.DyedItemColor;
import org.jspecify.annotations.Nullable;

/** Fur that sticks out from under lined armor, in the color of the leather inside: on whoever wears it and on the icon. */
public final class LiningLook {
	private static final int LEATHER = 0xFFA06540;
	private static final Identifier OUTER = texture("outer");
	private static final Identifier INNER = texture("inner");

	private LiningLook() {
	}

	private static Identifier texture(String name) {
		return Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "textures/entity/lining/" + name + ".png");
	}

	/** The leather inside, null when there is none or it is something else. */
	private static @Nullable ItemStack inside(ItemStack armor) {
		ItemStackTemplate template = armor.get(Lining.COMPONENT);

		if (template == null) {
			return null;
		}

		ItemStack lining = template.create();
		return Clothes.leatherSlot(lining) == null ? null : lining;
	}

	/**
	 * Draws the lining of a worn piece on the model of the armor itself. The armor has to come after it in the same place: it
	 * covers everything but the edges.
	 *
	 * @return whether there was something to draw
	 */
	public static <S> boolean submit(EquipmentClientInfo.LayerType layer, Model<? super S> model, S state, ItemStack armor, PoseStack pose,
		SubmitNodeCollector collector, int light, int outline, int order) {
		// The armor of babies is laid out differently and too small for fur.
		boolean legs = layer == EquipmentClientInfo.LayerType.HUMANOID_LEGGINGS;

		if (!legs && layer != EquipmentClientInfo.LayerType.HUMANOID) {
			return false;
		}

		ItemStack lining = inside(armor);

		if (lining == null) {
			return false;
		}

		int color = ARGB.opaque(DyedItemColor.getOrDefault(lining, LEATHER));
		collector.order(order).submitModel(model, state, pose, RenderTypes.armorCutoutNoCull(legs ? INNER : OUTER), light, OverlayTexture.NO_OVERLAY,
			color, null, outline);
		return true;
	}

	/** An item that looks like the fur of a lining alone, to be drawn over the icon of the armor. Null without a lining. */
	public static @Nullable ItemStack icon(ItemStack armor) {
		ItemStack lining = inside(armor);
		EquipmentSlot slot = lining == null ? null : Clothes.leatherSlot(lining);

		if (slot == null) {
			return null;
		}

		String name = switch (slot) {
			case HEAD -> "helmet";
			case CHEST -> "chestplate";
			case LEGS -> "leggings";
			default -> "boots";
		};
		ItemStack icon = new ItemStack(lining.getItem());
		icon.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "lining_" + name));
		icon.set(DataComponents.DYED_COLOR, lining.get(DataComponents.DYED_COLOR));
		// Shines together with the armor, not because of the enchantments of the leather.
		icon.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, armor.hasFoil());
		return icon;
	}
}
