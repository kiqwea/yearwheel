package dev.yearwheel.client.body;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.client.ClientSeason;
import dev.yearwheel.weather.WindModel.Wind;
import dev.yearwheel.weather.Winds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/** A small arrow by the thermometer: where the wind blows, seen from where the player looks. Up is straight ahead. */
final class WindSign {
	static final int SIZE = 9;
	/** Ahead and ahead to the right, the other directions are these turned. */
	private static final String[][] ARROWS = {
		{
			"....#....",
			"...###...",
			"..#####..",
			".##.#.##.",
			"....#....",
			"....#....",
			"....#....",
			"....#....",
			"....#...."},
		{
			"...######",
			".....####",
			"....#####",
			"...###.##",
			"..###...#",
			".###.....",
			"###......",
			".#.......",
			"........."}};
	private static final String[] CALM = {
		".........",
		".........",
		"...###...",
		"..#...#..",
		"..#...#..",
		"..#...#..",
		"...###...",
		".........",
		"........."};

	private WindSign() {
	}

	/** The debug screen has its text in the same corner. */
	static boolean shown() {
		Minecraft minecraft = Minecraft.getInstance();
		return Yearwheel.config().hud.wind && ClientSeason.calendarTicks() >= 0 && ClientSeason.config().wind.enabled && minecraft.player != null
			&& !minecraft.player.isSpectator() && blows(minecraft.player.level()) && !minecraft.getDebugOverlay().showDebugScreen();
	}

	static boolean blows(Level level) {
		return level.dimension() != Level.NETHER && level.dimension() != Level.END;
	}

	static void draw(GuiGraphicsExtractor graphics, int x, int y) {
		Minecraft minecraft = Minecraft.getInstance();
		Level level = minecraft.player.level();
		BlockPos pos = minecraft.player.blockPosition();
		Wind wind = Winds.at(level, pos);
		// Under a roof it is only the wind outside.
		boolean inside = level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) > minecraft.player.getEyeY();
		int color = ARGB.color(inside ? 110 : 255, color(wind.strength()));

		if (wind.strength() < 0.1) {
			draw(graphics, CALM, 0, x, y, color);
			return;
		}

		int turn = turn(wind, minecraft.gameRenderer.mainCamera().yRot());
		draw(graphics, ARROWS[turn % 2], turn / 2, x, y, color);
	}

	/** Eighths of a circle clockwise from the way somebody looks to the way the wind blows. */
	static int turn(Wind wind, double yaw) {
		double heading = Math.toDegrees(Math.atan2(-wind.x(), wind.z()));
		return Math.floorMod((int) Math.round((heading - yaw) / 45), 8);
	}

	/** The steps have the names of the wind in {@link Winds#describe}. */
	private static int color(double strength) {
		return strength < 0.3 ? 0xB8C4CC : strength < 0.55 ? 0xFFFFFF : strength < 0.85 ? 0xFFD75E : 0xFF8A50;
	}

	private static void draw(GuiGraphicsExtractor graphics, String[] rows, int quarters, int x, int y, int color) {
		for (int row = 0; row < SIZE; row++) {
			for (int column = 0; column < SIZE; column++) {
				if (rows[row].charAt(column) != '#') {
					continue;
				}

				int atX = column;
				int atY = row;

				for (int quarter = 0; quarter < quarters; quarter++) {
					int turned = SIZE - 1 - atY;
					atY = atX;
					atX = turned;
				}

				graphics.fill(x + atX, y + atY, x + atX + 1, y + atY + 1, color);
			}
		}
	}
}
