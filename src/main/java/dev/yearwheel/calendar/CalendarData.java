package dev.yearwheel.calendar;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.yearwheel.Yearwheel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** The calendar of a world. Fabric lets mods leave the data fixer type out. */
public final class CalendarData extends SavedData {
	private static final Codec<CalendarData> CODEC = RecordCodecBuilder.create(i -> i.group(
		Codec.LONG.fieldOf("calendar_ticks").forGetter(data -> data.calendarTicks),
		Codec.LONG.fieldOf("last_clock_ticks").forGetter(data -> data.lastClockTicks),
		Codec.FLOAT.optionalFieldOf("applied_rate", 1.0F).forGetter(data -> data.appliedRate),
		Codec.BOOL.optionalFieldOf("paused", false).forGetter(data -> data.paused),
		Codec.LONG.optionalFieldOf("last_storm", -1L).forGetter(data -> data.lastStorm)
	).apply(i, CalendarData::new));

	static final SavedDataType<CalendarData> TYPE = new SavedDataType<>(
		Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "calendar"), CalendarData::new, CODEC, null);

	/** Ticks since the start of spring of year 1; negative until the world gets its starting date. */
	long calendarTicks;
	long lastClockTicks;
	/** Clock speed the mod set last. Any other speed besides 1 was chosen by an admin. */
	float appliedRate;

	/** After {@code /season restore}: the seasons go on, but the mod leaves the blocks of the world alone. */
	boolean paused;
	/** The last tick of the last storm, negative if there was none yet. */
	long lastStorm;

	private CalendarData() {
		this(-1, 0, 1.0F, false, -1);
	}

	private CalendarData(long calendarTicks, long lastClockTicks, float appliedRate, boolean paused, long lastStorm) {
		this.calendarTicks = calendarTicks;
		this.lastClockTicks = lastClockTicks;
		this.appliedRate = appliedRate;
		this.paused = paused;
		this.lastStorm = lastStorm;
	}
}
