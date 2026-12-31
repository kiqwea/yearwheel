package dev.yearwheel.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.climate.ClimateModel;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.heat.ClosedAir;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.heat.HeatLevel;
import dev.yearwheel.heat.Temperatures;
import dev.yearwheel.nature.NatureService;
import dev.yearwheel.weather.WindModel.Wind;
import dev.yearwheel.weather.Winds;
import java.util.Locale;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** {@code /season get|set|add|temp|wind|perf|restore|resume}, for operators. */
public final class SeasonCommand {
	private static final int MAX_ADD = 100_000;

	private SeasonCommand() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> {
			LiteralArgumentBuilder<CommandSourceStack> set = Commands.literal("set");

			for (Season season : Season.values()) {
				set.then(Commands.literal(season.id())
					.executes(command -> set(command.getSource(), season, 1))
					.then(Commands.argument("day", IntegerArgument.integer(1))
						.executes(command -> set(command.getSource(), season, IntegerArgument.getInteger(command, "day")))));
			}

			dispatcher.register(Commands.literal("season")
				.requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
				.then(Commands.literal("get").executes(command -> report(command.getSource(), false)))
				.then(set)
				.then(Commands.literal("add")
					.then(Commands.argument("days", IntegerArgument.integer(-MAX_ADD, MAX_ADD))
						.executes(command -> add(command.getSource(), IntegerArgument.getInteger(command, "days")))))
				.then(Commands.literal("temp").executes(command -> temperature(command.getSource())))
				.then(Commands.literal("wind").executes(command -> wind(command.getSource())))
				.then(Commands.literal("perf").executes(command -> performance(command.getSource())))
				.then(Commands.literal("restore").executes(command -> restore(command.getSource())))
				.then(Commands.literal("resume").executes(command -> resume(command.getSource()))));
		});
	}

	private static int set(CommandSourceStack source, Season season, int day) {
		YearwheelConfig.Calendar calendar = Yearwheel.config().calendar;

		if (day > calendar.seasonLengthDays) {
			source.sendFailure(Component.translatable("yearwheel.command.day_too_big", calendar.seasonLengthDays));
			return 0;
		}

		// The year and the time of day stay as they are.
		long now = SeasonService.ticks(source.getServer());
		long yearStart = Math.floorDiv(now, CalendarMath.yearTicks(calendar)) * CalendarMath.yearTicks(calendar);
		long timeOfDay = Math.floorMod(now, (long) CalendarMath.DAY_TICKS);
		SeasonService.setTicks(source.getServer(), yearStart + CalendarMath.ticksOf(season, day, calendar) + timeOfDay);
		return report(source, true);
	}

	private static int add(CommandSourceStack source, int days) {
		SeasonService.setTicks(source.getServer(), SeasonService.ticks(source.getServer()) + (long) days * CalendarMath.DAY_TICKS);
		return report(source, true);
	}

	private static int report(CommandSourceStack source, boolean changed) {
		YearwheelConfig.Calendar calendar = Yearwheel.config().calendar;
		long ticks = SeasonService.ticks(source.getServer());
		int day = CalendarMath.day(ticks, calendar);
		source.sendSuccess(() -> Component.translatable("yearwheel.command.date",
			Component.translatable(CalendarMath.season(ticks, calendar).translationKey()),
			day, calendar.seasonLengthDays, CalendarMath.year(ticks, calendar)), changed);
		return day;
	}

	private static int restore(CommandSourceStack source) {
		SeasonService.setPaused(source.getServer(), true);
		int count = NatureService.restore(source.getServer());
		source.sendSuccess(() -> Component.translatable("yearwheel.command.restored", count), true);
		return count;
	}

	private static int resume(CommandSourceStack source) {
		SeasonService.setPaused(source.getServer(), false);
		source.sendSuccess(() -> Component.translatable("yearwheel.command.resumed"), true);
		return 1;
	}

	private static int temperature(CommandSourceStack source) {
		BlockPos pos = BlockPos.containing(source.getPosition());
		double heat = HeatField.offset(source.getLevel(), pos) + ClosedAir.warmth(source.getLevel(), pos) + Temperatures.netherLava(source.getLevel(), pos);
		ClimateModel.Temperature t = WorldClimate.ambient(source.getLevel(), pos, SeasonService.ticks(source.getServer()), Yearwheel.config());
		source.sendSuccess(() -> Component.translatable("yearwheel.command.temp", degrees(t.total() + heat), pos.getX(), pos.getY(), pos.getZ()), false);
		source.sendSuccess(() -> Component.translatable("yearwheel.command.temp.parts",
			degrees(t.base()), degrees(t.season()), degrees(t.daily()), degrees(t.height()), degrees(t.weather()), degrees(t.underground()), degrees(heat)), false);
		return (int) Math.round(t.total() + heat);
	}

	private static int wind(CommandSourceStack source) {
		Wind wind = Winds.at(source.getLevel(), BlockPos.containing(source.getPosition()));
		source.sendSuccess(() -> Component.translatable("yearwheel.command.wind", Winds.describe(wind), Math.round(wind.from()), Math.round(wind.strength() * 100)), false);
		return (int) Math.round(wind.strength() * 100);
	}

	private static int performance(CommandSourceStack source) {
		HeatLevel heat = HeatField.of(source.getLevel());

		if (heat == null) {
			source.sendFailure(Component.translatable("yearwheel.command.perf.off"));
			return 0;
		}

		HeatLevel.Load load = heat.load();
		source.sendSuccess(() -> Component.translatable("yearwheel.command.perf", load.sections(), load.warm(),
			String.format(Locale.ROOT, "%.2f", load.averageMs()), String.format(Locale.ROOT, "%.2f", load.worstMs()), load.thinning()), false);
		return load.sections();
	}

	private static String degrees(double value) {
		return String.format(Locale.ROOT, "%.1f", value);
	}
}
