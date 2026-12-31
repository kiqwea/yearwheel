package dev.yearwheel.test;

import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/** For pictures with the display of the mod alone: its thermometer, wind sign and date, without the hotbar and the hearts of the game. */
public final class ShowcaseHud implements ClientModInitializer {
	static volatile boolean only;

	@Override
	public void onInitializeClient() {
		if (!System.getProperty("yearwheel.test.scene", "").startsWith("showcase")) {
			return;
		}

		for (Identifier element : List.of(VanillaHudElements.CROSSHAIR, VanillaHudElements.ARMOR_BAR, VanillaHudElements.HEALTH_BAR, VanillaHudElements.FOOD_BAR,
			VanillaHudElements.AIR_BAR, VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL, VanillaHudElements.INFO_BAR_FOREGROUND,
			VanillaHudElements.HOTBAR, VanillaHudElements.HELD_ITEM_TOOLTIP, VanillaHudElements.MOB_EFFECTS, VanillaHudElements.OVERLAY_MESSAGE,
			VanillaHudElements.CHAT, VanillaHudElements.SUBTITLES, VanillaHudElements.MISC_OVERLAYS)) {
			HudElementRegistry.replaceElement(element, original -> new HudElement() {
				@Override
				public void update(DeltaTracker time) {
					original.update(time);
				}

				@Override
				public void extractRenderState(GuiGraphicsExtractor graphics) {
					if (!only) {
						original.extractRenderState(graphics);
					}
				}
			});
		}
	}
}
