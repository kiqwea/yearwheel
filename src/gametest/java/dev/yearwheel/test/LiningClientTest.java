package dev.yearwheel.test;

import java.awt.image.BufferedImage;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;

/** What a lining looks like: on people, on the icon and in the tooltip. */
public final class LiningClientTest implements FabricClientGameTest {
	private static final int GROUND = -60;
	private static final String[] PIECES = {"helmet", "chestplate", "leggings", "boots"};
	static final String[] SLOTS = {"head", "chest", "legs", "feet"};

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Screens.scene("lining")) {
			return;
		}

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();

			for (String rule : new String[]{"advance_time", "advance_weather", "spawn_mobs", "show_advancement_messages", "send_command_feedback"}) {
				server.runCommand("gamerule " + rule + " false");
			}

			server.runCommand("weather clear");
			server.runCommand("season set summer 6");
			server.runCommand("time set 6000");
			server.runCommand("gamemode creative @a");
			server.runCommand("tp @a 0 %d 0 0 0".formatted(GROUND));
			context.waitTicks(60);
			// In Russian, whose lines are longer.
			var reload = context.computeOnClient(minecraft -> {
				minecraft.getLanguageManager().setSelected("ru_ru");
				return minecraft.reloadResourcePacks();
			});
			context.waitFor(minecraft -> reload.isDone(), 1200);
			context.waitTicks(80);

			// The player, plain and lined, seen from the front.
			context.runOnClient(minecraft -> {
				minecraft.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
				minecraft.gui.hud.toggle();
			});
			wear(server, "iron", null, "");
			context.waitTicks(20);
			BufferedImage plain = Screens.shot(context, "lining-player-without");
			wear(server, "iron", "", "");
			context.waitTicks(20);
			BufferedImage lined = Screens.shot(context, "lining-player-with");
			double changed = Screens.difference(plain, lined);
			System.out.println("[yearwheel-test] lining: changes " + changed + " of the picture of the player");
			Screens.check(changed > 0.001, "a lining cannot be seen on the player: " + changed);
			context.runOnClient(minecraft -> minecraft.options.setCameraType(CameraType.FIRST_PERSON));

			// Other armor and colors, from the front and from behind.
			people(server, 180);
			context.waitTicks(30);
			Screens.shot(context, "lining-row-front");
			server.runCommand("kill @e[type=minecraft:mannequin]");
			context.waitTicks(60);
			people(server, 0);
			context.waitTicks(30);
			Screens.shot(context, "lining-row-back");
			server.runCommand("kill @e[type=minecraft:mannequin]");

			// The same icons without and with a lining, in the inventory.
			context.runOnClient(minecraft -> minecraft.gui.hud.toggle());
			server.runCommand("gamemode survival @a");
			server.runCommand("clear @a");
			wear(server, "iron", "", "");
			String[] rows = {"iron", "diamond", "netherite"};

			for (int row = 0; row < rows.length; row++) {
				for (int i = 0; i < 4; i++) {
					give(server, row * 9 + i, item(rows[row], i, null, ""));
					give(server, row * 9 + 4 + i, item(rows[row], i, row == 0 ? "" : row == 1 ? "11546150" : "16383998",
						row == 1 ? "damage=200" : row == 2 ? "enchantments={\"minecraft:protection\":4}" : ""));
				}
			}

			give(server, 8, "minecraft:leather_chestplate");
			// Until the messages about new recipes and advancements are gone.
			context.waitTicks(400);
			context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
			context.getInput().setCursorPos(0, 0);
			context.waitTicks(10);
			Screens.shot(context, "lining-inventory");
			hover(context, 5, 0);
			Screens.shot(context, "lining-tooltip");
			hover(context, 8, 0);
			Screens.shot(context, "lining-tooltip-leather");
			context.setScreen(() -> null);
		}

		System.out.println("[yearwheel-test] lining passed");
	}

	/** @param color of the lining, empty for plain leather, null for no lining */
	static String item(String material, int piece, String color, String more) {
		String lining = color == null ? "" : "yearwheel:lining={id:\"minecraft:leather_%s\"%s}".formatted(PIECES[piece],
			color.isEmpty() ? "" : ",components:{\"minecraft:dyed_color\":" + color + "}");
		return "minecraft:%s_%s[%s%s%s]".formatted(material, PIECES[piece], lining, lining.isEmpty() || more.isEmpty() ? "" : ",", more);
	}

	private static void wear(TestServerContext server, String material, String color, String more) {
		for (int i = 0; i < 4; i++) {
			server.runCommand("item replace entity @a armor.%s with %s".formatted(SLOTS[i], item(material, i, color, more)));
		}
	}

	private static void give(TestServerContext server, int slot, String item) {
		server.runCommand("item replace entity @a inventory.%d with %s".formatted(slot, item));
	}

	private static void people(TestServerContext server, int yaw) {
		String[][] looks = {{"iron", null, ""}, {"iron", "", ""}, {"diamond", "11546150", ""}, {"netherite", "16383998", ""}, {"chainmail", "", ""},
			{"golden", "3949738", "trim={material:\"minecraft:amethyst\",pattern:\"minecraft:sentry\"},enchantments={\"minecraft:protection\":4}"}};

		for (int i = 0; i < looks.length; i++) {
			server.runCommand("summon minecraft:mannequin %s %d 4.4 {Tags:[\"look%d\"],Rotation:[%df,0f],NoGravity:1b}".formatted(
				Double.toString(3 - i * 1.2), GROUND, i, yaw));

			for (int piece = 0; piece < 4; piece++) {
				server.runCommand("item replace entity @e[tag=look%d] armor.%s with %s".formatted(i, SLOTS[piece], item(looks[i][0], piece, looks[i][1], looks[i][2])));
			}
		}
	}

	private static void hover(ClientGameTestContext context, int column, int row) {
		double[] at = context.computeOnClient(minecraft -> {
			double scale = minecraft.getWindow().getGuiScale();
			int left = (minecraft.getWindow().getGuiScaledWidth() - 176) / 2;
			int top = (minecraft.getWindow().getGuiScaledHeight() - 166) / 2;
			return new double[]{(left + 8 + column * 18 + 8) * scale, (top + 84 + row * 18 + 8) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(5);
	}
}
