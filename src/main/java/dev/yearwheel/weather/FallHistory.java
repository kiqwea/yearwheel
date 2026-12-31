package dev.yearwheel.weather;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.config.YearwheelConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.RandomSource;

/**
 * When it rained or snowed in a world during the last days, in calendar ticks. A chunk that comes back gets snow for these
 * times only: without a snowfall no snow appears.
 */
public final class FallHistory {
	/** Nothing looks further back. */
	public static final int DAYS = 24;

	/** One fall without a break. Rain and snow are the same here, the air of a place decides between them. */
	public record Fall(long from, long to, boolean storm) {
		static final Codec<Fall> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("from").forGetter(Fall::from),
			Codec.LONG.fieldOf("to").forGetter(Fall::to),
			Codec.BOOL.optionalFieldOf("storm", false).forGetter(Fall::storm)
		).apply(i, Fall::new));
	}

	public static final Codec<FallHistory> CODEC = Fall.CODEC.listOf().xmap(FallHistory::new, history -> List.copyOf(history.falls));

	private final List<Fall> falls;

	private FallHistory(List<Fall> falls) {
		this.falls = new ArrayList<>(falls);
	}

	public static FallHistory of(Fall... falls) {
		return new FallHistory(List.of(falls));
	}

	/** The weather of days nobody has seen, as the seasons would have made it: before the world began, or skipped by a command. */
	public static FallHistory imagined(long ticks, YearwheelConfig config, RandomSource random) {
		FallHistory history = of();
		history.imagine(ticks - (long) DAYS * CalendarMath.DAY_TICKS, ticks, config, random);
		return history;
	}

	public void imagine(long from, long to, YearwheelConfig config, RandomSource random) {
		long time = Math.max(from, to - (long) DAYS * CalendarMath.DAY_TICKS);
		// Somewhere in the middle of a dry spell.
		time += (long) (WeatherSchedule.dryTicks(time, config, random) * random.nextDouble());

		while (time < to) {
			long end = Math.min(to, time + WeatherSchedule.rainTicks(time, config, random));
			this.record(time, end, WeatherSchedule.storm(time, time, config, random));
			time = end + WeatherSchedule.dryTicks(end, config, random);
		}
	}

	/** It has been raining or snowing between two moments. */
	public void record(long from, long to, boolean storm) {
		Fall last = this.falls.isEmpty() ? null : this.falls.getLast();

		if (last != null && last.to == from && last.storm == storm) {
			this.falls.set(this.falls.size() - 1, new Fall(last.from, to, storm));
			return;
		}

		this.falls.removeIf(fall -> fall.to < to - (long) DAYS * CalendarMath.DAY_TICKS);
		this.falls.add(new Fall(from, to, storm));
	}

	/** The falls between two moments, cut to that time, oldest first. */
	public List<Fall> between(long from, long to) {
		return this.falls.stream()
			.filter(fall -> fall.from < to && fall.to > from)
			.map(fall -> new Fall(Math.max(from, fall.from), Math.min(to, fall.to), fall.storm))
			.toList();
	}
}
