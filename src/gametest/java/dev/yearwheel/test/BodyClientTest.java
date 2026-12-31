package dev.yearwheel.test;

import dev.yearwheel.body.BodyService;
import dev.yearwheel.body.BodyState;
import dev.yearwheel.body.Lining;
import dev.yearwheel.client.body.BodyHud;
import dev.yearwheel.heat.HeatField;
import java.awt.image.BufferedImage;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Items;

/** The player of section 6 as they see it: thermometer, frost, shimmering air, a lining put in by hand and elytra. */
public final class BodyClientTest implements FabricClientGameTest {
	private static final int GROUND = -60;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Screens.scene("body")) {
			return;
		}

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			float volume = context.computeOnClient(minecraft -> minecraft.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER)
				.get().floatValue());
			Screens.check(volume == 0, "a test game makes sound: " + volume);

			for (String rule : new String[]{"advance_time", "advance_weather", "spawn_mobs", "natural_health_regeneration", "send_command_feedback"}) {
				server.runCommand("gamerule " + rule + " false");
			}

			server.runCommand("weather clear");
			server.runCommand("season set winter 6");
			server.runCommand("time set 18000");
			server.runCommand("tp @a 0 %d 0 0 0".formatted(GROUND));
			server.runCommand("setblock 1 %d 4 minecraft:lantern".formatted(GROUND));
			server.runCommand("gamemode survival @a");
			context.waitTicks(100);

			// Cold.
			server.runOnServer(minecraft -> BodyService.set(minecraft.getPlayerList().getPlayers().getFirst(), new BodyState(-85, 0, 0)));
			context.waitTicks(20);
			context.takeScreenshot("body-freezing");
			Screens.check(context.computeOnClient(minecraft -> BodyHud.body() != null && BodyHud.body().warmth() <= -70),
				"the client does not know it is freezing");
			float air = context.computeOnClient(minecraft -> BodyHud.body().air());
			Screens.check(air < 0, "a winter night on the flat land at " + air);

			// The lining, clicked in the player's own inventory: the server has the last word.
			server.runCommand("gamemode survival @a");
			server.runCommand("clear @a");
			server.runCommand("item replace entity @a inventory.0 with minecraft:iron_chestplate");
			server.runCommand("item replace entity @a inventory.1 with minecraft:leather_chestplate[dyed_color=3355443]");
			context.waitTicks(10);
			context.setScreen(() -> new InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
			context.waitTicks(5);
			click(context, 10, 0);
			click(context, 9, 1);
			context.waitTicks(10);
			Screens.check(server.computeOnServer(minecraft -> {
				var inventory = minecraft.getPlayerList().getPlayers().getFirst().getInventory();
				return inventory.getItem(9).has(Lining.COMPONENT) && inventory.countItem(Items.LEATHER_CHESTPLATE) == 0;
			}), "the server did not sew the lining in");
			Screens.check(context.computeOnClient(minecraft -> minecraft.player.getInventory().getItem(9).has(Lining.COMPONENT)),
				"the client does not see the lining");
			context.getInput().setCursorPos(0, 0);
			context.takeScreenshot("body-inventory");
			click(context, 9, 1);
			click(context, 10, 0);
			context.waitTicks(10);
			Screens.check(server.computeOnServer(minecraft -> {
				var inventory = minecraft.getPlayerList().getPlayers().getFirst().getInventory();
				return !inventory.getItem(9).has(Lining.COMPONENT) && inventory.getItem(10).is(Items.LEATHER_CHESTPLATE)
					&& inventory.countItem(Items.LEATHER_CHESTPLATE) == 1;
			}), "the lining did not come out");
			context.setScreen(() -> null);

			// Heat: the air shimmers.
			server.runCommand("season set summer 6");
			server.runCommand("time set 6000");
			server.runOnServer(minecraft -> BodyService.set(minecraft.getPlayerList().getPlayers().getFirst(), BodyState.RESTED));
			context.waitTicks(100);
			// Without the HUD, so only the world can differ.
			context.runOnClient(minecraft -> minecraft.gui.hud.toggle());
			context.waitTicks(2);
			BufferedImage calm = Screens.shot(context, "body-calm");
			server.runOnServer(minecraft -> BodyService.set(minecraft.getPlayerList().getPlayers().getFirst(), new BodyState(65, 0, 0)));
			context.waitTicks(20);
			BufferedImage hot = Screens.shot(context, "body-hot");
			double shimmer = Screens.difference(calm, hot);
			System.out.println("[yearwheel-test] body: shimmer changes " + shimmer + " of the picture");
			Screens.check(shimmer > 0.005, "no shimmer: " + shimmer);
			context.runOnClient(minecraft -> minecraft.gui.hud.toggle());
			context.takeScreenshot("body-hud-hot");

			// Elytra over a lake of lava.
			server.runOnServer(minecraft -> BodyService.set(minecraft.getPlayerList().getPlayers().getFirst(), BodyState.RESTED));
			server.runCommand("gamemode creative @a");
			server.runCommand("fill -12 %d -12 12 %d 60 minecraft:lava".formatted(GROUND - 1, GROUND - 1));
			server.runCommand("tp @a 0 %d 0 0 0".formatted(GROUND + 14));
			context.waitTicks(30);
			server.runOnServer(minecraft -> HeatField.of(minecraft.overworld()).advance(400));
			server.runCommand("item replace entity @a armor.chest with minecraft:elytra");
			server.runCommand("gamemode survival @a");
			server.runCommand("effect give @a minecraft:fire_resistance 600 0 true");
			server.runCommand("tp @a 0 %d 0 0 0".formatted(GROUND + 18));
			context.waitTicks(5);
			server.runOnServer(minecraft -> minecraft.getPlayerList().getPlayers().getFirst().startFallFlying());
			context.waitTicks(15);
			float lift = context.computeOnClient(minecraft -> BodyHud.body().lift());
			boolean flying = context.computeOnClient(minecraft -> minecraft.player.isFallFlying());
			System.out.println("[yearwheel-test] body: lift over lava " + lift + ", flying " + flying);
			Screens.check(flying && lift > 0.02F, "no lift over lava: " + lift + ", flying " + flying);
			context.takeScreenshot("body-elytra");
			server.runCommand("gamemode creative @a");
		}

		System.out.println("[yearwheel-test] body passed");
	}

	private static void click(ClientGameTestContext context, int slot, int button) {
		context.runOnClient(minecraft -> minecraft.gameMode.handleContainerInput(minecraft.player.inventoryMenu.containerId, slot, button,
			ContainerInput.PICKUP, minecraft.player));
		context.waitTicks(2);
	}
}
