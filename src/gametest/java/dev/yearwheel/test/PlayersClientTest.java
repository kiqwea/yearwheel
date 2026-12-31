package dev.yearwheel.test;

import dev.yearwheel.body.BodyService;
import dev.yearwheel.body.BodyState;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.heat.HeatProbe;
import dev.yearwheel.nature.ChunkRecords;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.level.chunk.LevelChunk;

/** What may go wrong for others: a big screen with a small interface, far chunks, a server without the mod. */
public final class PlayersClientTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (Screens.scene("scale")) {
			scale(context);
		}

		if (Screens.scene("far")) {
			far(context);
		}

		// Needs a server without the mod on this port, so it only runs when asked for.
		if (System.getProperty("yearwheel.test.scene", "").equals("plainserver")) {
			plainServer(context);
		}
	}

	/** Frost on the biggest interface there is: every pixel of a 4K screen. */
	private static void scale(ClientGameTestContext context) {
		int[][] screens = {{1280, 720, 2}, {1920, 1080, 1}, {2560, 1440, 1}, {3840, 2160, 2}, {3840, 2160, 1}, {3440, 1440, 1}};

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			server.runCommand("gamerule advance_time false");
			server.runCommand("season set winter 6");
			server.runCommand("gamemode survival @a");

			for (int[] screen : screens) {
				context.getInput().resizeWindow(screen[0], screen[1]);
				context.runOnClient(minecraft -> minecraft.options.guiScale().set(screen[2]));
				context.waitTicks(3);
				server.runOnServer(minecraft -> BodyService.set(minecraft.getPlayerList().getPlayers().getFirst(), new BodyState(-95, 0, 0)));
				long start = System.nanoTime();
				context.waitTicks(20);
				long took = (System.nanoTime() - start) / 1000000;
				String size = context.computeOnClient(minecraft -> minecraft.getWindow().getGuiScaledWidth() + "x" + minecraft.getWindow().getGuiScaledHeight());
				System.out.println("[yearwheel-test] frost at %dx%d scale %d: interface %s, 20 ticks took %d ms, memory %d MB".formatted(screen[0], screen[1], screen[2],
					size, took, (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) >> 20));
				context.takeScreenshot("frost-" + screen[0] + "-" + screen[2]);
			}

			context.getInput().resizeWindow(1280, 720);
			context.runOnClient(minecraft -> minecraft.options.guiScale().set(0));
			context.waitTicks(3);
		}
	}

	/** Chunks seen from afar follow the season too, and heat knows what is over the edge of a chunk. */
	private static void far(ClientGameTestContext context) {
		context.runOnClient(minecraft -> minecraft.options.renderDistance().set(12));

		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(creator -> {
			creator.setSeed("yearwheel");
			creator.setWorldType(creator.getNormalPresetList().getFirst());
		}).create()) {
			TestServerContext server = world.getServer();
			server.runCommand("gamemode spectator @a");
			server.runCommand("season set winter 6");
			server.runCommand("gamerule advance_time false");
			int[][] places = {{0, 0}, {3000, 3000}, {-4000, 2000}};

			for (int[] place : places) {
				server.runCommand("tp @a %d 90 %d".formatted(place[0], place[1]));
				context.waitTicks(900);
				String state = server.computeOnServer(minecraft -> {
					ServerPlayer player = minecraft.getPlayerList().getPlayers().getFirst();
					ServerLevel level = player.level();
					int[] all = new int[2];
					int[] behind = new int[2];

					for (int x = -11; x <= 11; x++) {
						for (int z = -11; z <= 11; z++) {
							LevelChunk chunk = level.getChunkSource().getChunkNow(player.chunkPosition().x() + x, player.chunkPosition().z() + z);
							int ring = Math.max(Math.abs(x), Math.abs(z)) <= 6 ? 0 : 1;

							if (chunk != null) {
								all[ring]++;
								behind[ring] += chunk.hasAttached(ChunkRecords.LAST_SEEN) ? 0 : 1;
							}
						}
					}

					int[] borders = HeatProbe.outdatedBorders(HeatField.of(level));
					return "near %d of %d chunks not brought up to date, farther %d of %d; heat: %d of %d sections with an outdated border".formatted(
						behind[0], all[0], behind[1], all[1], borders[1], borders[0]);
				});
				System.out.println("[yearwheel-test] at " + place[0] + ", " + place[1] + ": " + state);
				// Those at the edge have no neighbours all around and wait.
				Screens.check(server.computeOnServer(minecraft -> {
					ServerPlayer player = minecraft.getPlayerList().getPlayers().getFirst();
					int behind = 0;

					for (int x = -10; x <= 10; x++) {
						for (int z = -10; z <= 10; z++) {
							LevelChunk chunk = player.level().getChunkSource().getChunkNow(player.chunkPosition().x() + x, player.chunkPosition().z() + z);
							behind += chunk == null || chunk.hasAttached(ChunkRecords.LAST_SEEN) ? 0 : 1;
						}
					}

					return behind;
				}) < 10, "far chunks stay in the season they were made in: " + state);
				System.out.println("[yearwheel-test] server tick " + server.computeOnServer(minecraft -> minecraft.getAverageTickTimeNanos() / 1000) + " us");
			}

			// Staying at one place while the seasons go by. The date moves slowly enough to be no jump.
			server.runCommand("season set winter 11");
			context.waitTicks(400);
			long start = server.computeOnServer(dev.yearwheel.calendar.SeasonService::ticks);

			for (int step = 0; step < 1000; step++) {
				server.runOnServer(minecraft -> minecraft.clockManager().addTicks(minecraft.registryAccess().getOrThrow(net.minecraft.world.clock.WorldClocks.OVERWORLD), 150));
				context.waitTick();
			}

			String ages = server.computeOnServer(minecraft -> {
				ServerPlayer player = minecraft.getPlayerList().getPlayers().getFirst();
				long now = dev.yearwheel.calendar.SeasonService.ticks(minecraft);
				int chunks = 0;
				int old = 0;

				for (int x = -10; x <= 10; x++) {
					for (int z = -10; z <= 10; z++) {
						LevelChunk chunk = player.level().getChunkSource().getChunkNow(player.chunkPosition().x() + x, player.chunkPosition().z() + z);
						chunks += chunk == null ? 0 : 1;
						old += chunk != null && now - chunk.getAttachedOrElse(ChunkRecords.LAST_SEEN, 0L) > 60000 ? 1 : 0;
					}
				}

				return old + " of " + chunks + " chunks are more than 2.5 days behind after " + (now - start) / 24000 + " days";
			});
			System.out.println("[yearwheel-test] " + ages);
			Screens.check(ages.startsWith("0 "), ages);
		}
	}

	/** On a server that has never heard of the mod nothing of it may reach the server: it would throw the player out. */
	private static void plainServer(ClientGameTestContext context) {
		context.setScreen(TitleScreen::new);
		context.runOnClient(minecraft -> {
			String address = "127.0.0.1:" + System.getProperty("yearwheel.test.port", "25597");
			ConnectScreen.startConnecting(new TitleScreen(), minecraft, ServerAddress.parseString(address), new ServerData("plain", address, ServerData.Type.OTHER), false, null);
		});
		context.waitFor(minecraft -> minecraft.player != null && minecraft.level != null, 1200);
		context.waitFor(minecraft -> minecraft.player.getInventory().countItem(net.minecraft.world.item.Items.IRON_CHESTPLATE) == 1, 1200);
		context.setScreen(() -> new InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
		context.waitTicks(5);
		int[] slots = context.computeOnClient(minecraft -> {
			int[] found = new int[2];

			for (int i = 9; i < 45; i++) {
				var stack = minecraft.player.inventoryMenu.getSlot(i).getItem();
				found[0] = stack.is(net.minecraft.world.item.Items.IRON_CHESTPLATE) ? i : found[0];
				found[1] = stack.is(net.minecraft.world.item.Items.LEATHER_CHESTPLATE) ? i : found[1];
			}

			return found;
		});

		for (int[] click : new int[][]{{slots[1], 0}, {slots[0], 1}}) {
			context.runOnClient(minecraft -> minecraft.gameMode.handleContainerInput(minecraft.player.inventoryMenu.containerId, click[0], click[1],
				ContainerInput.PICKUP, minecraft.player));
			context.waitTicks(5);
		}

		context.waitTicks(40);
		String after = context.computeOnClient(minecraft -> minecraft.player == null || minecraft.level == null
			? "thrown out: " + (minecraft.gui.screen() == null ? "" : minecraft.gui.screen().getTitle().getString() + " " + minecraft.gui.screen().getNarrationMessage().getString()) : "still there");
		System.out.println("[yearwheel-test] a click with leather on armor on a plain server: " + after);
		context.takeScreenshot("plain-server");
		Screens.check(after.equals("still there"), after);
		context.runOnClient(minecraft -> minecraft.disconnectWithProgressScreen());
		context.setScreen(TitleScreen::new);
	}
}
