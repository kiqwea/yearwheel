package dev.yearwheel.body;

import dev.yearwheel.SidedSeason;
import dev.yearwheel.Yearwheel;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import org.jspecify.annotations.Nullable;

/**
 * A piece of leather armor sewn into other armor of the same slot. The whole leather item is kept inside, with its color,
 * damage and enchantments; it adds warmth and nothing else.
 */
public final class Lining {
	public static final DataComponentType<ItemStackTemplate> COMPONENT = DataComponentType.<ItemStackTemplate>builder()
		.persistent(ItemStackTemplate.CODEC).networkSynchronized(ItemStackTemplate.STREAM_CODEC).build();

	private Lining() {
	}

	public static void register() {
		Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "lining"), COMPONENT);
	}

	/** The slot of armor that can take a lining, null for leather itself and for everything that is not armor. */
	public static @Nullable EquipmentSlot slotOf(ItemStack armor) {
		if (Clothes.leatherSlot(armor) != null) {
			return null;
		} else if (armor.is(ItemTags.HEAD_ARMOR)) {
			return EquipmentSlot.HEAD;
		} else if (armor.is(ItemTags.CHEST_ARMOR)) {
			return EquipmentSlot.CHEST;
		} else if (armor.is(ItemTags.LEG_ARMOR)) {
			return EquipmentSlot.LEGS;
		} else if (armor.is(ItemTags.FOOT_ARMOR)) {
			return EquipmentSlot.FEET;
		}

		return null;
	}

	/**
	 * A right click on armor: with a leather piece on the cursor it goes inside, with an empty cursor it comes out. A piece
	 * that was inside already changes places with the new one. The same code runs on the server, whose result counts.
	 *
	 * @param carried the cursor
	 * @return whether the click was used up
	 */
	public static boolean click(ItemStack armor, ItemStack held, Slot slot, ClickAction action, Player player, SlotAccess carried) {
		// A server without the mod does not know what a lining is and throws out whoever tells it about one.
		if (action != ClickAction.SECONDARY || armor.getCount() != 1 || SidedSeason.ticks(player.level()) < 0) {
			return false;
		}

		EquipmentSlot fits = slotOf(armor);
		ItemStackTemplate inside = armor.get(COMPONENT);

		if (fits == null || !slot.allowModification(player)) {
			return false;
		}

		if (held.isEmpty()) {
			if (inside == null) {
				return false;
			}

			carried.set(inside.create());
			armor.remove(COMPONENT);
		} else if (held.getCount() == 1 && Clothes.leatherSlot(held) == fits) {
			armor.set(COMPONENT, ItemStackTemplate.fromNonEmptyStack(held));
			carried.set(inside == null ? ItemStack.EMPTY : inside.create());
		} else {
			return false;
		}

		slot.setChanged();
		// A crafting grid does not notice a change inside an item: its result has to be worked out again.
		player.containerMenu.slotsChanged(player.getInventory());
		return true;
	}
}
