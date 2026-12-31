package dev.yearwheel.heat;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Looks into a heat field for tests. */
public final class HeatProbe {
	private HeatProbe() {
	}

	/** Sections, and those of them whose border is not what lies there now: they were read before their neighbours were loaded. */
	public static int[] outdatedBorders(HeatLevel heat) {
		try {
			Field field = HeatLevel.class.getDeclaredField("sections");
			field.setAccessible(true);
			Method look = HeatLevel.class.getDeclaredMethod("lookAround", HeatSection.class, byte[].class);
			look.setAccessible(true);
			int[] counts = new int[2];

			for (Object value : ((Long2ObjectOpenHashMap<?>) field.get(heat)).values()) {
				HeatSection section = (HeatSection) value;

				if (section.materials != null && !section.blocksChanged) {
					byte[] now = section.materials.clone();
					int unseen = section.unseen;
					look.invoke(heat, section, now);
					section.unseen = unseen;
					int wrong = 0;

					for (int i = 0; i < now.length; i++) {
						wrong += now[i] != section.materials[i] && (now[i] <= HeatMaterial.OPEN_AIR) != (section.materials[i] <= HeatMaterial.OPEN_AIR) ? 1 : 0;
					}

					counts[0]++;
					counts[1] += wrong > 8 ? 1 : 0;
				}
			}

			return counts;
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}
}
