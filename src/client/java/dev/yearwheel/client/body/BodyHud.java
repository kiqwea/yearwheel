package dev.yearwheel.client.body;

import com.mojang.blaze3d.platform.InputConstants;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.client.YearwheelClient;
import dev.yearwheel.body.Clothes;
import dev.yearwheel.body.Lining;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.client.ClientSeason;
import dev.yearwheel.client.heat.HeatColors;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.network.BodyPayload;
import dev.yearwheel.weather.Drought;
import dev.yearwheel.weather.Winds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import org.jspecify.annotations.Nullable;

/**
 * The player's own side of section 6: a small thermometer with the {@link WindSign}, the date when a day begins, frost at the edges of the screen,
 * lift for elytra and the note on lined armor.
 */
public final class BodyHud {
	private static final KeyMapping DATE_KEY = new KeyMapping("key.yearwheel.date", InputConstants.KEY_J,
		YearwheelClient.KEYS);

	private static @Nullable BodyPayload body;
	private static long day = Long.MIN_VALUE;
	private static int dateTicks;

	private BodyHud() {
	}

	/** What the server last said, for tests. */
	public static @Nullable BodyPayload body() {
		return body;
	}

	public static void register() {
		KeyMappingHelper.registerKeyMapping(DATE_KEY);
		ClientPlayNetworking.registerGlobalReceiver(BodyPayload.TYPE, (payload, context) -> body = payload);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			body = null;
			day = Long.MIN_VALUE;
			dateTicks = 0;
			FrostOverlay.reset();
		});
		ClientTickEvents.END_CLIENT_TICK.register(BodyHud::tick);
		HudElementRegistry.attachElementBefore(VanillaHudElements.CROSSHAIR,
			Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "frost"), FrostOverlay::draw);
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR,
			Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "body"), BodyHud::draw);
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> tooltip(stack, lines));
	}

	private static void tooltip(ItemStack stack, java.util.List<Component> lines) {
		ItemStackTemplate inside = stack.get(Lining.COMPONENT);

		if (inside == null) {
			if (ClientSeason.calendarTicks() >= 0 && ClientSeason.config().body.enabled && Lining.slotOf(stack) != null) {
				lines.add(Component.translatable("yearwheel.unlined").withStyle(ChatFormatting.GRAY));
				lines.add(Component.translatable("yearwheel.unlined.how").withStyle(ChatFormatting.DARK_GRAY));
			} else if (ClientSeason.calendarTicks() >= 0 && ClientSeason.config().body.enabled && Clothes.leatherSlot(stack) != null) {
				lines.add(Component.translatable("yearwheel.lining.sew").withStyle(ChatFormatting.DARK_GRAY));
			}

			return;
		}

		ItemStack lining = inside.create();
		EquipmentSlot slot = Clothes.leatherSlot(lining);
		long degrees = slot == null ? 0 : Math.round(Clothes.degrees(slot, ClientSeason.config().body));
		lines.add(Math.min(1, lines.size()), Component.translatable("yearwheel.lining", lining.getHoverName(), degrees).withStyle(ChatFormatting.GRAY));
		lines.add(Math.min(2, lines.size()), Component.translatable("yearwheel.lining.out").withStyle(ChatFormatting.DARK_GRAY));
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		FrostOverlay.tick(minecraft, body);
		long ticks = ClientSeason.calendarTicks();

		if (player == null || ticks < 0) {
			return;
		}

		// The game moves the player on the client, so the warm air has to push here.
		if (body != null && body.lift() != 0 && player.isFallFlying() && !minecraft.isPaused()) {
			player.setDeltaMovement(player.getDeltaMovement().add(0, body.lift(), 0));
		}

		long today = ticks / CalendarMath.DAY_TICKS;
		boolean asked = false;

		while (DATE_KEY.consumeClick()) {
			asked = true;
		}

		if (today != day || asked) {
			day = today;
			dateTicks = (int) (Yearwheel.config().hud.dateSeconds * 20);
		} else if (dateTicks > 0) {
			dateTicks--;
		}
	}

	/** Whether the thermometer is on screen. The debug screen has its text in the same corner. */
	public static boolean shown() {
		Minecraft minecraft = Minecraft.getInstance();
		return Yearwheel.config().hud.enabled && body != null && minecraft.player != null && !minecraft.player.isSpectator()
			&& !minecraft.getDebugOverlay().showDebugScreen();
	}

	private static void draw(GuiGraphicsExtractor graphics) {
		Minecraft minecraft = Minecraft.getInstance();
		YearwheelConfig.Hud hud = Yearwheel.config().hud;
		long ticks = ClientSeason.calendarTicks();

		if (ticks < 0 || minecraft.player == null) {
			return;
		}

		if (dateTicks > 0) {
			YearwheelConfig.Calendar calendar = ClientSeason.config().calendar;
			Component date = Component.translatable("yearwheel.hud.date",
				Component.translatable(CalendarMath.season(ticks, calendar).translationKey()), CalendarMath.day(ticks, calendar));
			int alpha = Math.clamp(dateTicks * 16, 4, 255);
			graphics.centeredText(minecraft.font, date, graphics.guiWidth() / 2, 24, ARGB.color(alpha, 0xFFFFFF));

			if (ClientSeason.config().wind.enabled && WindSign.blows(minecraft.player.level())) {
				graphics.centeredText(minecraft.font, Winds.describe(Winds.at(minecraft.player.level(), minecraft.player.blockPosition())),
					graphics.guiWidth() / 2, 36, ARGB.color(alpha, 0xD0DCE6));
			}

			if (Drought.at(minecraft.player.level()) > 0) {
				graphics.centeredText(minecraft.font, Component.translatable("yearwheel.drought"), graphics.guiWidth() / 2, 48, ARGB.color(alpha, 0xF0A850));
			}
		}

		boolean wind = WindSign.shown();

		if (!shown()) {
			if (wind) {
				int side = WindSign.SIZE + 4;
				int x = hud.position.endsWith("right") ? graphics.guiWidth() - side - 4 : 4;
				int y = hud.position.startsWith("bottom") ? graphics.guiHeight() - side - 3 : 4;
				graphics.fill(x, y, x + side, y + side, 0x70000000);
				WindSign.draw(graphics, x + 2, y + 2);
			}

			return;
		}

		double air = body.air();
		String degrees = hud.degrees(air);
		Component state = Component.translatable(stateKey(body.warmth()));

		if (body.wet()) {
			state = state.copy().append(", ").append(Component.translatable("yearwheel.body.wet"));
		}

		int width = 12 + Math.max(minecraft.font.width(degrees), minecraft.font.width(state)) + (wind ? WindSign.SIZE + 4 : 0);
		int x = hud.position.endsWith("right") ? graphics.guiWidth() - width - 4 : 4;
		int y = hud.position.startsWith("bottom") ? graphics.guiHeight() - 24 : 4;
		graphics.fill(x, y, x + width + 2, y + 21, 0x70000000);
		tube(graphics, x + 3, y + 3, air, HeatColors.of(air));
		graphics.text(minecraft.font, degrees, x + 11, y + 2, HeatColors.of(air));
		graphics.text(minecraft.font, state, x + 11, y + 12, stateColor(body.warmth()));

		if (wind) {
			WindSign.draw(graphics, x + width - WindSign.SIZE, y + 6);
		}
	}

	/** A thermometer of a few pixels, filled by the temperature from -30 to 50. */
	private static void tube(GuiGraphicsExtractor graphics, int x, int y, double air, int color) {
		int filled = (int) Math.round(Math.clamp((air + 30) / 80, 0, 1) * 11);
		graphics.fill(x + 1, y, x + 4, y + 12, 0xFFDDDDDD);
		graphics.fill(x + 2, y + 12 - filled, x + 3, y + 12, color | 0xFF000000);
		graphics.fill(x, y + 11, x + 5, y + 15, color | 0xFF000000);
	}

	private static String stateKey(long warmth) {
		YearwheelConfig.Body config = ClientSeason.config().body;
		String name = warmth <= -config.freezing ? "freezing" : warmth <= -config.chilled ? "chilled" : warmth <= -15 ? "cool"
			: warmth >= config.scorching ? "scorching" : warmth >= config.overheated ? "hot" : warmth >= 15 ? "warm" : "fine";
		return "yearwheel.body." + name;
	}

	private static int stateColor(long warmth) {
		return warmth <= -40 ? 0xFF7FC8FF : warmth <= -15 ? 0xFFBFE3FF : warmth >= 40 ? 0xFFFF8A50 : warmth >= 15 ? 0xFFFFD27A : 0xFFE8E8E8;
	}
}
