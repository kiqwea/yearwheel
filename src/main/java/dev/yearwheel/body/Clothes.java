package dev.yearwheel.body;

import dev.yearwheel.config.YearwheelConfig;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** Leather keeps warm, worn on its own or sewn into other armor. */
public final class Clothes {
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	private Clothes() {
	}

	/** The slot a piece of leather armor belongs to, null for everything else. */
	public static @Nullable EquipmentSlot leatherSlot(ItemStack stack) {
		if (stack.is(Items.LEATHER_HELMET)) {
			return EquipmentSlot.HEAD;
		} else if (stack.is(Items.LEATHER_CHESTPLATE)) {
			return EquipmentSlot.CHEST;
		} else if (stack.is(Items.LEATHER_LEGGINGS)) {
			return EquipmentSlot.LEGS;
		} else if (stack.is(Items.LEATHER_BOOTS)) {
			return EquipmentSlot.FEET;
		}

		return null;
	}

	/** Degrees a leather piece of a slot gives. */
	public static double degrees(EquipmentSlot slot, YearwheelConfig.Body config) {
		return switch (slot) {
			case HEAD -> config.helmet;
			case CHEST -> config.chestplate;
			case LEGS -> config.leggings;
			case FEET -> config.boots;
			default -> 0;
		};
	}

	public static double warmth(LivingEntity wearer, YearwheelConfig.Body config) {
		double degrees = 0;

		for (EquipmentSlot slot : SLOTS) {
			degrees += warmth(wearer.getItemBySlot(slot), slot, config);
		}

		return degrees;
	}

	/** Degrees one worn thing gives: leather itself or the lining inside. */
	public static double warmth(ItemStack worn, EquipmentSlot slot, YearwheelConfig.Body config) {
		ItemStackTemplate lining = worn.get(Lining.COMPONENT);
		return leatherSlot(lining == null ? worn : lining.create()) == slot ? degrees(slot, config) : 0;
	}

	/** Whether a piece is leather or lined with it. */
	public static boolean leather(ItemStack worn, EquipmentSlot slot) {
		ItemStackTemplate lining = worn.get(Lining.COMPONENT);
		return leatherSlot(lining == null ? worn : lining.create()) == slot;
	}

	/** Whether somebody wears armor that could have a lining and has none. */
	public static boolean unlined(LivingEntity wearer) {
		for (EquipmentSlot slot : SLOTS) {
			ItemStack worn = wearer.getItemBySlot(slot);

			if (Lining.slotOf(worn) == slot && !worn.has(Lining.COMPONENT)) {
				return true;
			}
		}

		return false;
	}

	public static boolean lined(LivingEntity wearer) {
		for (EquipmentSlot slot : SLOTS) {
			if (wearer.getItemBySlot(slot).has(Lining.COMPONENT)) {
				return true;
			}
		}

		return false;
	}
}
