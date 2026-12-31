package dev.yearwheel.test;

import dev.yearwheel.heat.HeatLevel;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;

/** Things players build and what they expect of them. */
public final class LogicGameTest {
	private static final int MINUTE = 240;

	/** A stone over a fire stays hot when another one lies on top. The upper one gets warm from it, only less. */
	@GameTest(skyAccess = true, padding = 12)
	public void stonesOverAFirePassTheHeatOn(GameTestHelper helper) {
		HeatGameTest.room(helper, 5, 4, Blocks.AIR, Blocks.AIR);
		helper.setBlock(new BlockPos(3, 0, 3), Blocks.NETHERRACK);
		helper.setBlock(new BlockPos(3, 1, 3), Blocks.FIRE);
		HeatLevel heat = HeatGameTest.heat(helper, 10);
		double[] lower = new double[4];
		double upper = 0;

		for (int stones = 1; stones <= 3; stones++) {
			helper.setBlock(new BlockPos(3, stones + 1, 3), Blocks.COBBLESTONE);
			heat.lookAgain();
			heat.advance(2 * MINUTE);
			lower[stones] = heat.temperature(helper.absolutePos(new BlockPos(3, 2, 3)));
			upper = heat.temperature(helper.absolutePos(new BlockPos(3, stones + 1, 3)));
			HeatGameTest.check(helper, stones == 1 || upper > 100 && upper < lower[stones], "the stone on top is at " + upper);
		}

		HeatGameTest.log("the lowest stone over a fire: alone %.0f, under one more %.0f, under two %.0f, the highest of them %.0f", lower[1], lower[2], lower[3], upper);
		HeatGameTest.check(helper, lower[1] > 400 && lower[3] > 330, "the stone loses its heat: " + lower[3]);
		HeatGameTest.room(helper, 5, 4, Blocks.AIR, Blocks.AIR);
		helper.succeed();
	}

	private record House(double floor, double ceiling, double smoke, double head) {
		@Override
		public String toString() {
			return String.format(Locale.ROOT, "%.1f/%.1f smoke %.2f, at the head %.2f", this.floor, this.ceiling, this.smoke, this.head);
		}
	}

	/** A house of 5x5x3 with a campfire, a pipe of 1x1 and a door, its corner at a place. */
	private static House house(net.minecraft.server.level.ServerLevel level, BlockPos corner, net.minecraft.world.level.block.Rotation turn, java.util.function.BiConsumer<net.minecraft.server.level.ServerLevel, java.util.function.Function<BlockPos, BlockPos>> change) {
		java.util.function.Function<BlockPos, BlockPos> at = pos -> corner.offset(pos.offset(-3, 0, -3).rotate(turn)).offset(3, 0, 3);

		for (BlockPos pos : BlockPos.betweenClosed(-2, -1, -2, 8, 13, 8)) {
			level.setBlock(at.apply(pos), Blocks.AIR.defaultBlockState(), 2);
		}

		for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 6, 4, 6)) {
			boolean wall = pos.getX() % 6 == 0 || pos.getZ() % 6 == 0 || pos.getY() % 4 == 0;
			level.setBlock(at.apply(pos), (wall ? Blocks.OAK_PLANKS : Blocks.AIR).defaultBlockState(), 2);
		}

		for (BlockPos pos : BlockPos.betweenClosed(0, 4, 2, 2, 7, 4)) {
			level.setBlock(at.apply(pos), (pos.getX() == 1 && pos.getZ() == 3 ? Blocks.AIR : Blocks.COBBLESTONE).defaultBlockState(), 2);
		}

		level.setBlock(at.apply(new BlockPos(1, 1, 3)), Blocks.CAMPFIRE.defaultBlockState(), 2);
		change.accept(level, at);
		HeatLevel heat = new HeatLevel(level, dev.yearwheel.Yearwheel.config().heat, pos -> -10);
		heat.hold(at.apply(new BlockPos(3, 2, 3)));
		heat.advance(4 * MINUTE);
		double[] sum = new double[4];

		for (BlockPos pos : BlockPos.betweenClosed(1, 1, 1, 5, 3, 5)) {
			sum[0] += pos.getY() == 1 && pos.getX() > 1 ? heat.temperature(at.apply(pos)) / 20 : 0;
			sum[1] += pos.getY() == 3 ? heat.temperature(at.apply(pos)) / 25 : 0;
			sum[2] += heat.smoke(at.apply(pos)) / 75;
			sum[3] += pos.getY() == 2 ? heat.smoke(at.apply(pos)) / 25 : 0;
		}

		for (BlockPos pos : BlockPos.betweenClosed(-2, -1, -2, 8, 13, 8)) {
			level.setBlock(at.apply(pos), Blocks.AIR.defaultBlockState(), 2);
		}

		return new House(sum[0], sum[1], sum[2], sum[3]);
	}

	/** The same house is as warm and as clear wherever it stands and whichever way it looks. */
	@GameTest(skyAccess = true, padding = 48, maxTicks = 400)
	public void aHouseIsTheSameEverywhere(GameTestHelper helper) {
		var level = helper.getLevel();
		BlockPos base = helper.absolutePos(new BlockPos(0, 40, 0));
		BlockPos corner = new BlockPos(base.getX() & ~15, base.getY() & ~15, base.getZ() & ~15);
		double[] least = {1000, 1000, 1000};
		double[] most = {-1000, -1000, -1000};

		for (int turn = 0; turn < 4; turn++) {
			for (int shift = turn == 0 ? 0 : 5; shift < (turn == 0 ? 48 : 6); shift += turn == 0 ? 3 : 1) {
				BlockPos at = corner.offset(shift < 16 ? shift : 5, shift >= 16 && shift < 32 ? shift - 16 : 5, shift >= 32 ? shift - 32 : 5);
				House house = house(level, at, net.minecraft.world.level.block.Rotation.values()[turn], (world, place) -> {
				});
				HeatGameTest.log("house turned %d, at %d %d %d in its section: %s", turn, at.getX() & 15, at.getY() & 15, at.getZ() & 15, house);
				double[] values = {house.floor, house.ceiling, house.smoke};

				for (int i = 0; i < 3; i++) {
					least[i] = Math.min(least[i], values[i]);
					most[i] = Math.max(most[i], values[i]);
				}
			}
		}

		HeatGameTest.check(helper, most[0] - least[0] < 2 && most[1] - least[1] < 2 && most[2] - least[2] < 0.05,
			"a house depends on where it stands: floor %.1f to %.1f, ceiling %.1f to %.1f, smoke %.2f to %.2f".formatted(least[0], most[0], least[1], most[1], least[2], most[2]));
		helper.succeed();
	}




	/** Candles warm a little, more of them a little more, and no number of them heats a room like a torch. */
	@GameTest(skyAccess = true, padding = 12)
	public void candlesWarmALittle(GameTestHelper helper) {
		HeatGameTest.room(helper, 5, 3, Blocks.OAK_PLANKS, Blocks.OAK_PLANKS);
		var candle = Blocks.CANDLE.defaultBlockState();
		var lit = net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;
		var count = net.minecraft.world.level.block.state.properties.BlockStateProperties.CANDLES;
		double[] beside = new double[8];

		for (int i = 0; i < beside.length; i++) {
			BlockPos at = new BlockPos(3, 2, 3);

			if (i < 5) {
				helper.setBlock(at, i == 0 ? candle.setValue(count, 4) : candle.setValue(count, i).setValue(lit, true));
			} else if (i == 5) {
				helper.setBlock(at, Blocks.CANDLE_CAKE.defaultBlockState().setValue(lit, true));
			} else if (i == 6) {
				helper.setBlock(at, Blocks.TORCH);
			} else {
				for (BlockPos pos : BlockPos.betweenClosed(1, 2, 1, 5, 2, 5)) {
					helper.setBlock(pos, candle.setValue(count, 4).setValue(lit, true));
				}
			}

			HeatLevel heat = HeatGameTest.heat(helper, 14);
			heat.advance(2 * MINUTE);
			beside[i] = heat.offset(helper.absolutePos(new BlockPos(4, 2, 3)));
		}

		HeatGameTest.log("beside unlit candles %.1f, one %.1f, two %.1f, three %.1f, four %.1f, a cake %.1f, a torch where 15 is the limit %.1f, a floor full of candles %.1f",
			beside[0], beside[1], beside[2], beside[3], beside[4], beside[5], beside[6], beside[7]);
		HeatGameTest.check(helper, beside[0] == 0 && beside[1] > 0.5 && beside[7] <= 1.01 && beside[5] == beside[1], "candles are wrong");
		helper.setBlock(new BlockPos(3, 2, 3), Blocks.AIR);
		HeatGameTest.room(helper, 5, 3, Blocks.OAK_PLANKS, Blocks.OAK_PLANKS);
		double[] cold = new double[5];

		for (int i = 1; i < 5; i++) {
			helper.setBlock(new BlockPos(3, 2, 3), candle.setValue(count, i).setValue(lit, true));
			HeatLevel heat = HeatGameTest.heat(helper, 0);
			heat.advance(40);
			cold[i] = heat.offset(helper.absolutePos(new BlockPos(4, 2, 3)));
		}

		HeatGameTest.log("in cold air: one candle %.1f, two %.1f, three %.1f, four %.1f", cold[1], cold[2], cold[3], cold[4]);
		HeatGameTest.check(helper, cold[1] < cold[2] && cold[2] < cold[3] && cold[3] < cold[4] && cold[4] <= 3, "more candles do not warm a little more");
		HeatGameTest.room(helper, 5, 3, Blocks.AIR, Blocks.AIR);
		helper.succeed();
	}

	/** Somebody comes home: the heat is not saved, so how long is it cold there? A furnace, a campfire with a pipe. */
	@GameTest(skyAccess = true, padding = 16)
	public void comingHome(GameTestHelper helper) {
		for (int kind = 0; kind < 4; kind++) {
			HeatGameTest.room(helper, kind == 3 ? 11 : 7, 4, kind == 1 ? Blocks.STONE_BRICKS : Blocks.OAK_PLANKS, Blocks.OAK_PLANKS);
			var furnace = Blocks.FURNACE.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT, true);
			helper.setBlock(new BlockPos(1, 2, 4), kind == 2 ? Blocks.CAMPFIRE.defaultBlockState() : furnace);

			if (kind == 2) {
				helper.setBlock(new BlockPos(1, 6, 4), Blocks.AIR);
			}

			if (kind == 3) {
				helper.setBlock(new BlockPos(11, 2, 4), furnace);
			}

			HeatLevel heat = HeatGameTest.heat(helper, -15);
			StringBuilder line = new StringBuilder();

			for (int seconds = 0; seconds <= 300; seconds += seconds < 60 ? 10 : 60) {
				double sum = 0;

				for (BlockPos pos : BlockPos.betweenClosed(3, 3, 3, 6, 3, 6)) {
					sum += heat.temperature(helper.absolutePos(pos)) / 16;
				}

				line.append(String.format(Locale.ROOT, " %ds %.0f", seconds, sum));
				heat.advance((seconds < 60 ? 10 : 60) * 4);
			}

			// The same as the game runs it, tick by tick.
			HeatLevel lived = HeatGameTest.heat(helper, -15);

			for (int tick = 0; tick < 30 * 20; tick++) {
				lived.tick();
			}

			double soon = lived.temperature(helper.absolutePos(new BlockPos(4, 3, 4)));
			line.append(String.format(Locale.ROOT, " | in the game after 30 s %.0f", soon));
			HeatGameTest.check(helper, kind == 2 || soon > 0, "a home is still cold after half a minute: " + soon);
			HeatGameTest.log("home %s: %s", new String[]{"planks, furnace", "stone, furnace", "planks, campfire and pipe", "big, two furnaces"}[kind], line);
		}

		HeatGameTest.room(helper, 11, 4, Blocks.AIR, Blocks.AIR);
		helper.succeed();
	}

	/** Chimneys of every shape over a campfire or something else that smokes: the smoke in the room after ten minutes. */
	@GameTest(skyAccess = true, padding = 48, maxTicks = 400)
	public void chimneysOfEveryShape(GameTestHelper helper) {
		var level = helper.getLevel();
		BlockPos base = helper.absolutePos(new BlockPos(0, 40, 0));
		BlockPos corner = new BlockPos((base.getX() & ~15) + 4, (base.getY() & ~15) + 3, (base.getZ() & ~15) + 4);
		var none = net.minecraft.world.level.block.Rotation.NONE;
		java.util.Map<String, java.util.function.BiConsumer<net.minecraft.server.level.ServerLevel, java.util.function.Function<BlockPos, BlockPos>>> shapes = new java.util.LinkedHashMap<>();
		shapes.put("a pipe of 1x1", (world, at) -> {
		});
		shapes.put("closed", (world, at) -> world.setBlock(at.apply(new BlockPos(1, 4, 3)), Blocks.OAK_PLANKS.defaultBlockState(), 2));

		for (String cap : new String[]{"iron_bars", "oak_fence", "oak_trapdoor[open=true]", "oak_trapdoor", "ladder[facing=east]"}) {
			shapes.put("in the pipe: " + cap, (world, at) -> put(world, at.apply(new BlockPos(1, 6, 3)), cap));
		}

		shapes.put("a window high in the wall", (world, at) -> {
			put(world, at.apply(new BlockPos(1, 4, 3)), "oak_planks");
			put(world, at.apply(new BlockPos(6, 3, 3)), "air");
		});
		for (int aside = 1; aside <= 3; aside++) {
			int length = aside;
			shapes.put("the pipe goes " + length + " aside and up again", (world, at) -> {
				for (BlockPos pos : BlockPos.betweenClosed(0, 5, 2, length + 2, 9, 4)) {
					boolean pipe = pos.getZ() == 3 && (pos.getY() == 6 && pos.getX() >= 1 && pos.getX() <= 1 + length || pos.getX() == 1 && pos.getY() < 6 || pos.getX() == 1 + length && pos.getY() > 6);
					put(world, at.apply(pos), pipe ? "air" : "cobblestone");
				}
			});
			int height = 2 * aside + 2;
			shapes.put("a straight pipe " + height + " high", (world, at) -> {
				for (BlockPos pos : BlockPos.betweenClosed(0, 5, 2, 2, 3 + height, 4)) {
					put(world, at.apply(pos), pos.getX() == 1 && pos.getZ() == 3 ? "air" : "cobblestone");
				}
			});
			shapes.put("the same with a fence on top, " + height + " high", (world, at) -> {
				for (BlockPos pos : BlockPos.betweenClosed(0, 5, 2, 2, 3 + height, 4)) {
					put(world, at.apply(pos), pos.getX() == 1 && pos.getZ() == 3 ? pos.getY() == 3 + height ? "oak_fence" : "air" : "cobblestone");
				}
			});
		}

		java.util.Set<String> smoky = java.util.Set.of("closed", "in the pipe: oak_trapdoor", "a window high in the wall");
		House straight = house(level, corner, none, shapes.get("a pipe of 1x1"));

		shapes.forEach((name, change) -> {
			House house = house(level, corner, none, change);
			HeatGameTest.log("chimney, %s: %s", name, house);
			HeatGameTest.check(helper, smoky.contains(name) ? house.smoke > 0.3 : house.head < 0.1, "smoke with " + name + ": " + house);
			// A bend or a fence on top does not make a house much warmer than a pipe that goes straight up.
			HeatGameTest.check(helper, smoky.contains(name) || Math.abs(house.floor - straight.floor) < 4, "warmth with " + name + ": " + house + ", with a straight pipe " + straight);
		});
		helper.succeed();
	}

	private static void put(net.minecraft.server.level.ServerLevel level, BlockPos pos, String text) {
		try {
			level.setBlock(pos, net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(net.minecraft.core.registries.BuiltInRegistries.BLOCK, "minecraft:" + text, false).blockState(), 2 | 16);
		} catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
			throw new IllegalArgumentException(text, e);
		}
	}

	/** Blocks and lands of another mod, without any tag of ours. */
	@GameTest(skyAccess = true, padding = 24)
	public void blocksAndLandsOfAnotherMod(GameTestHelper helper) {
		HeatGameTest.check(helper, dev.yearwheel.heat.HeatField.material(StrangeBlocks.marble.defaultBlockState()) == dev.yearwheel.heat.HeatMaterial.STONE
			&& dev.yearwheel.heat.HeatField.material(StrangeBlocks.timber.defaultBlockState()) == dev.yearwheel.heat.HeatMaterial.WOOD
			&& dev.yearwheel.heat.HeatMaterial.isAir(dev.yearwheel.heat.HeatField.material(StrangeBlocks.chair.defaultBlockState()))
			&& !dev.yearwheel.heat.HeatMaterial.isSource(dev.yearwheel.heat.HeatField.material(StrangeBlocks.oven.defaultBlockState())), "strange blocks are taken for something else");
		HeatGameTest.log("a strange pipe that cannot tell its shape counts as %d", dev.yearwheel.heat.HeatField.material(StrangeBlocks.pipe.defaultBlockState()));
		double[] warm = new double[2];

		for (int kind = 0; kind < 2; kind++) {
			HeatGameTest.room(helper, 5, 3, kind == 0 ? Blocks.STONE_BRICKS : StrangeBlocks.marble, kind == 0 ? Blocks.OAK_PLANKS : StrangeBlocks.timber);
			helper.setBlock(new BlockPos(1, 2, 3), Blocks.FURNACE.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT, true));
			helper.setBlock(new BlockPos(4, 2, 4), kind == 0 ? Blocks.AIR : StrangeBlocks.chair);
			HeatLevel heat = HeatGameTest.heat(helper, -5);
			heat.advance(3 * MINUTE);
			warm[kind] = heat.temperature(helper.absolutePos(new BlockPos(3, 3, 3)));
		}

		HeatGameTest.log("a house of our own blocks %.1f, of strange ones %.1f", warm[0], warm[1]);
		HeatGameTest.check(helper, Math.abs(warm[0] - warm[1]) < 1, "a house of strange blocks is at " + warm[1] + " instead of " + warm[0]);
		HeatGameTest.room(helper, 5, 3, Blocks.AIR, Blocks.AIR);

		var level = helper.getLevel();
		var config = dev.yearwheel.Yearwheel.config();
		var lands = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME);
		double[] winter = new double[3];
		double[] summer = new double[3];
		String[] names = {"strange_tundra", "strange_meadow", "strange_waste"};

		for (int i = 0; i < 3; i++) {
			BlockPos pos = helper.absolutePos(new BlockPos(3, 3, 3));
			net.minecraft.server.commands.FillBiomeCommand.fill(level, pos.offset(-4, -4, -4), pos.offset(4, 4, 4),
				lands.getOrThrow(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BIOME, net.minecraft.resources.Identifier.fromNamespaceAndPath("yearwheel-test", names[i]))));
			winter[i] = dev.yearwheel.climate.WorldClimate.dailyMean(level, pos, dev.yearwheel.calendar.CalendarMath.ticksOf(dev.yearwheel.calendar.Season.WINTER, 6, config.calendar), config);
			summer[i] = dev.yearwheel.climate.WorldClimate.dailyMean(level, pos, dev.yearwheel.calendar.CalendarMath.ticksOf(dev.yearwheel.calendar.Season.SUMMER, 6, config.calendar), config);
			HeatGameTest.log("%s: winter %.0f, summer %.0f", names[i], winter[i], summer[i]);
			helper.setBlock(new BlockPos(3, 1, 3), Blocks.GRASS_BLOCK);
			dev.yearwheel.nature.NatureService.visit(level, level.getChunkAt(pos), dev.yearwheel.calendar.SeasonService.ticks(level.getServer()), config);
		}

		HeatGameTest.check(helper, winter[0] < winter[1] && winter[1] < winter[2] && summer[0] < summer[1] && summer[1] < summer[2] && winter[1] < 0 && summer[1] > 15,
			"strange lands have a strange climate");
		helper.succeed();
	}

	/** Rain, storm and animals in a house with a chimney: it is a closed place like one without. */
	@GameTest(skyAccess = true, padding = 24)
	public void aChimneyLetsNoStormIn(GameTestHelper helper) {
		var level = helper.getLevel();
		double[] shade = new double[5];
		double[] cows = new double[5];
		String[] names = {"closed", "a pipe of 1x1", "a pipe of 2x2", "an open door", "a yard of 3x3"};
		List<net.minecraft.world.entity.Entity> herd = new java.util.ArrayList<>();

		for (int i = 0; i < 3; i++) {
			herd.add(helper.spawn(net.minecraft.world.entity.EntityTypes.COW, new BlockPos(3 + i, 2, 5)));
		}

		for (int kind = 0; kind < 5; kind++) {
			HeatGameTest.room(helper, 7, 3, Blocks.OAK_PLANKS, Blocks.OAK_PLANKS);

			if (kind == 3) {
				helper.setBlock(new BlockPos(0, 2, 4), Blocks.AIR);
				helper.setBlock(new BlockPos(0, 3, 4), Blocks.AIR);
			} else if (kind > 0) {
				int wide = kind == 4 ? 3 : kind;

				for (BlockPos pos : BlockPos.betweenClosed(1, 5, 1, 2 + wide, 9, 2 + wide)) {
					boolean inside = pos.getX() > 1 && pos.getX() < 2 + wide && pos.getZ() > 1 && pos.getZ() < 2 + wide;
					helper.setBlock(pos, inside ? Blocks.AIR : Blocks.STONE_BRICKS);
				}
			}

			BlockPos middle = helper.absolutePos(new BlockPos(2, 3, 2));
			shade[kind] = dev.yearwheel.heat.ClosedAir.shade(level, middle);
			cows[kind] = dev.yearwheel.heat.ClosedAir.warmth(level, middle);
			HeatGameTest.log("house with %s: %.2f of a storm stays out, three cows warm it by %.1f", names[kind], shade[kind], cows[kind]);
		}

		herd.forEach(net.minecraft.world.entity.Entity::discard);
		HeatGameTest.room(helper, 7, 3, Blocks.AIR, Blocks.AIR);
		HeatGameTest.check(helper, shade[0] == 1 && shade[1] > 0.3 && shade[2] > 0.3 && shade[3] < 1 && shade[4] == 0, "a storm comes down the chimney");
		helper.succeed();
	}

	/** What a winter leaves of a field somebody has sown: measured, the rule itself is one of the game. */
	@GameTest(skyAccess = true, padding = 16)
	public void aFieldAfterAWinter(GameTestHelper helper) {
		var level = helper.getLevel();
		HeatGameTest.room(helper, 5, 3, Blocks.AIR, Blocks.AIR);
		helper.setBlock(new BlockPos(3, 1, 3), Blocks.ICE);
		BlockPos[] fields = {new BlockPos(2, 1, 3), new BlockPos(4, 1, 3), new BlockPos(3, 1, 2)};

		for (BlockPos field : fields) {
			helper.setBlock(field, Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmlandBlock.MOISTURE, 7));
		}

		helper.setBlock(fields[0].above(), Blocks.WHEAT);
		helper.setBlock(fields[1].above(), Blocks.WHEAT);
		dev.yearwheel.nature.Growth.die(level, helper.absolutePos(fields[1].above()), helper.getBlockState(fields[1].above()));

		for (int i = 0; i < 200; i++) {
			for (BlockPos field : fields) {
				BlockPos pos = helper.absolutePos(field);
				level.getBlockState(pos).randomTick(level, pos, level.getRandom());
			}
		}

		HeatGameTest.log("field with frozen water: under wheat %s, under a dead crop %s, empty %s", helper.getBlockState(fields[0]).getBlock(), helper.getBlockState(fields[1]).getBlock(), helper.getBlockState(fields[2]).getBlock());
		HeatGameTest.room(helper, 5, 3, Blocks.AIR, Blocks.AIR);
		helper.succeed();
	}
}
