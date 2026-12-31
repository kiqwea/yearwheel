package dev.yearwheel;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

public final class ModItems {
	private static final ResourceKey<Item> THERMOMETER_KEY = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "thermometer"));
	/** Shows temperatures while it is held; what it does is all on the client. */
	public static final Item THERMOMETER = Registry.register(BuiltInRegistries.ITEM, THERMOMETER_KEY, new Item(new Item.Properties().setId(THERMOMETER_KEY).stacksTo(1)));

	private ModItems() {
	}

	static void register() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.insertAfter(Items.SPYGLASS, THERMOMETER));
	}
}
