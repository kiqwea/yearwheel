package dev.yearwheel.client.heat;

import java.util.List;
import net.minecraft.util.ARGB;

/** Cold is blue, comfortable is pale, hot goes from orange to red and to the yellow of lava. */
public final class HeatColors {
	private record Point(double degrees, int color) {
	}

	private static final List<Point> POINTS = List.of(
		new Point(-20, 0x6FA8FF), new Point(-5, 0x8FD0FF), new Point(5, 0xC4ECFF), new Point(14, 0xFFF6C8), new Point(22, 0xFFDC6E),
		new Point(32, 0xFFA63C), new Point(50, 0xFF6A2C), new Point(120, 0xFF4A32), new Point(500, 0xFF9A3C), new Point(1000, 0xFFF08A));

	private HeatColors() {
	}

	/** Opaque color of a temperature. */
	public static int of(double degrees) {
		Point previous = POINTS.getFirst();

		for (Point point : POINTS) {
			if (degrees <= point.degrees) {
				float share = point == previous ? 0 : (float) ((degrees - previous.degrees) / (point.degrees - previous.degrees));
				return ARGB.srgbLerp(Math.max(0, share), ARGB.opaque(previous.color), ARGB.opaque(point.color));
			}

			previous = point;
		}

		return ARGB.opaque(previous.color);
	}
}
