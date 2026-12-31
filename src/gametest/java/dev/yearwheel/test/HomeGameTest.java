package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.body.BodyModel;
import dev.yearwheel.body.Breath;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.weather.FallHistory;
import dev.yearwheel.heat.ClosedAir;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.heat.HeatLevel;
import dev.yearwheel.heat.Temperatures;
import dev.yearwheel.nature.CatchUp;
import dev.yearwheel.nature.LooseSnow;
import dev.yearwheel.nature.SeasonIce;
import dev.yearwheel.nature.SeasonSnow;
import dev.yearwheel.nature.SnowPaths;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Huts in a blizzard, stoves that smoke a little, warm floors, drifts of loose snow and ice that melts wherever it is warm. */
public final class HomeGameTest {
	/** Snow falls all the time. */
	private static final FallHistory SNOWY = FallHistory.of(new FallHistory.Fall(Long.MIN_VALUE / 2, Long.MAX_VALUE / 2, false));
	private static final int MINUTE = 240;
	private static final BlockState FURNACE = Blocks.FURNACE.defaultBlockState().setValue(BlockStateProperties.LIT, true);

	/** Runs in one tick with the weather and the date of a midwinter blizzard, and puts both back. */
	static void inABlizzard(GameTestHelper helper, Runnable test) {
		ServerLevel level = helper.getLevel();
		long ticks = SeasonService.ticks(level.getServer());
		long storm = SeasonService.lastStorm(level.getServer());
		float rain = level.getRainLevel(1);
		float thunder = level.getThunderLevel(1);
		long winter = CalendarMath.ticksOf(Season.WINTER, 6, Yearwheel.config().calendar);

		try {
			SeasonService.setTicks(level.getServer(), winter);
			SeasonService.setLastStorm(level.getServer(), winter);
			level.setRainLevel(1);
			level.setThunderLevel(1);
			test.run();
		} finally {
			level.setRainLevel(rain);
			level.setThunderLevel(thunder);
			SeasonService.setTicks(level.getServer(), ticks);
			SeasonService.setLastStorm(level.getServer(), storm);
		}
	}

	@GameTest(skyAccess = true, padding = 8)
	public void aHutKeepsTheBlizzardOut(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);
		ServerLevel level = helper.getLevel();
		BlockPos feet = new BlockPos(4, 2, 4);
		BlockPos head = helper.absolutePos(feet.above());
		ServerPlayer player = BodyGameTest.join(helper);
		player.snapTo(head.getX() + 0.5, head.getY() - 1, head.getZ() + 0.5);

		inABlizzard(helper, () -> {
			hut(helper, Blocks.AIR);
			double outside = ClosedAir.warmth(level, head);
			hut(helper, Blocks.OAK_PLANKS);
			double wood = ClosedAir.warmth(level, head);
			double weather = WorldClimate.ambient(level, head, SeasonService.ticks(level.getServer()), Yearwheel.config()).weather();
			hut(helper, Blocks.WOOL.white());
			double wool = ClosedAir.warmth(level, head);
			hut(helper, Blocks.SNOW_BLOCK);
			double snow = ClosedAir.warmth(level, head);
			hut(helper, Blocks.STONE);
			double stone = ClosedAir.warmth(level, head);
			hut(helper, Blocks.OAK_PLANKS);
			helper.setBlock(new BlockPos(5, 3, 4), Blocks.AIR);
			double gap = ClosedAir.warmth(level, head);
			HeatGameTest.log("in a blizzard of %.1f a hut gives: planks %.1f, wool %.1f, snow %.1f, stone %.1f, planks with a gap %.1f",
				weather, wood, wool, snow, stone, gap);
			HeatGameTest.check(helper, weather == Yearwheel.config().climate.blizzard, "no blizzard: " + weather);
			HeatGameTest.check(helper, outside == 0 && gap == 0, "open places are sheltered: " + outside + ", " + gap);
			HeatGameTest.check(helper, wood > 9.5 && wood < 10.5, "planks give " + wood);
			HeatGameTest.check(helper, wool > wood + 0.5 && snow > wood + 0.5 && stone < wood, "materials make no difference");

			// The numbers of a night at -10 with the blizzard on top.
			YearwheelConfig.Body body = Yearwheel.config().body;
			double open = secondsUntilHurt(-18, body);
			double bare = secondsUntilHurt(-18 + wood, body);
			hut(helper, Blocks.OAK_PLANKS);
			HeatLevel heat = HeatGameTest.heat(helper, -18);
			helper.setBlock(feet, Blocks.TORCH);
			heat.lookAgain();
			heat.advance(2 * MINUTE);
			double lit = -18 + wood + heat.offset(head);
			HeatGameTest.log("naked at night: hurt in the open after %.0f s, in a hut after %.0f s, with a torch it is %.1f", open, bare, lit);
			HeatGameTest.check(helper, open < 20 && bare > 28 && bare < 45, "hurt after " + open + " and " + bare);
			HeatGameTest.check(helper, Math.abs(lit) < 1.5 && secondsUntilHurt(lit, body) == Double.POSITIVE_INFINITY, "with a torch it is " + lit);
		});
		BodyGameTest.leave(helper, player);
		helper.succeed();
	}

	private static double secondsUntilHurt(double felt, YearwheelConfig.Body config) {
		double body = 0;

		for (int step = 0; step < 4000; step++) {
			if (body <= -config.freezing) {
				return step / 4.0;
			}

			body = BodyModel.approach(body, BodyModel.goal(felt, config), 0.25, config.coldSeconds);
		}

		return Double.POSITIVE_INFINITY;
	}

	/** One by one, two high, around 4, 2, 4. */
	private static void hut(GameTestHelper helper, Block block) {
		for (BlockPos pos : BlockPos.betweenClosed(2, 0, 2, 6, 6, 6)) {
			boolean wall = pos.getY() == 2 || pos.getY() == 3;
			boolean near = Math.abs(pos.getX() - 4) + Math.abs(pos.getZ() - 4) == 1;
			boolean roof = pos.getY() == 4 && pos.getX() == 4 && pos.getZ() == 4;
			helper.setBlock(pos, pos.getY() < 2 ? Blocks.DIRT : wall && near || roof ? block : Blocks.AIR);
		}
	}

	@GameTest(skyAccess = true, padding = 16)
	public void stovesSmokeALittle(GameTestHelper helper) {
		double[] one = stoves(helper, 3, 3, 1, false);
		double[] large = stoves(helper, 7, 4, 1, false);
		double[] two = stoves(helper, 5, 4, 2, false);
		double[] four = stoves(helper, 5, 4, 4, false);
		double[] chimney = stoves(helper, 5, 4, 4, true);
		double thick = Yearwheel.config().heat.smoke.thickAt;
		double seen = 0.15;
		HeatGameTest.check(helper, one[1] > seen && one[0] < thick - 0.1, "one stove in a small room: " + one[0] + ", ceiling " + one[1]);
		HeatGameTest.check(helper, large[1] > seen && large[0] < thick - 0.1, "one stove in a large room: " + large[0] + ", ceiling " + large[1]);
		HeatGameTest.check(helper, two[1] > one[1] && two[0] < thick, "two stoves: " + two[0] + ", ceiling " + two[1]);
		HeatGameTest.check(helper, four[0] > thick, "four stoves in a closed room: " + four[0]);
		HeatGameTest.check(helper, chimney[0] < 0.2, "four stoves with a chimney: " + chimney[0]);
		helper.succeed();
	}

	/** @return the thickest smoke at the height of a head and under the ceiling */
	private static double[] stoves(GameTestHelper helper, int side, int height, int count, boolean chimney) {
		HeatGameTest.room(helper, side, height, Blocks.STONE_BRICKS, Blocks.STONE_BRICKS);

		for (int i = 0; i < count; i++) {
			helper.setBlock(new BlockPos(1 + i, 2, 1), FURNACE);
		}

		if (chimney) {
			SmokeGameTest.chimney(helper, side - 1, side - 1, height + 2, height + 5);
		}

		HeatLevel heat = HeatGameTest.heat(helper, -7);
		heat.advance(20 * MINUTE);
		double head = 0;
		double ceiling = 0;

		for (BlockPos pos : BlockPos.betweenClosed(1, 3, 1, side, height + 1, side)) {
			double smoke = heat.smoke(helper.absolutePos(pos));
			head = pos.getY() == 3 ? Math.max(head, smoke) : head;
			ceiling = pos.getY() == height + 1 ? Math.max(ceiling, smoke) : ceiling;
		}

		HeatGameTest.log("%d stoves in %dx%dx%d%s for 20 minutes: head %.2f, ceiling %.2f", count, side, side, height, chimney ? " with a chimney" : "", head, ceiling);
		return new double[]{head, ceiling};
	}

	@GameTest(skyAccess = true, padding = 24)
	public void copperUnderTheFloorWarmsAHouse(GameTestHelper helper) {
		double[] air = new double[2];

		for (int copper = 0; copper < 2; copper++) {
			ground(helper);
			HeatGameTest.room(helper, 7, 4, Blocks.STONE_BRICKS, Blocks.OAK_PLANKS);

			for (BlockPos pos : BlockPos.betweenClosed(1, -1, 1, 7, 1, 7)) {
				helper.setBlock(pos, pos.getY() == 1 ? Blocks.OAK_PLANKS : pos.getY() == 0 ? copper == 1 ? Blocks.COPPER_BLOCK.waxed().unaffected() : Blocks.DIRT : Blocks.WOOL.white());
			}

			// The lava lies two blocks outside of the wall, and copper goes in under it.
			helper.setBlock(new BlockPos(-2, 0, 4), Blocks.LAVA);
			helper.setBlock(new BlockPos(-2, 1, 4), Blocks.STONE);

			for (int x = -1; x <= 0; x++) {
				helper.setBlock(new BlockPos(x, 0, 4), copper == 1 ? Blocks.COPPER_BLOCK.waxed().unaffected() : Blocks.DIRT);
			}

			HeatLevel heat = HeatGameTest.heat(helper, -7);
			heat.advance(10 * MINUTE);
			air[copper] = report(helper, heat, copper == 1 ? "copper under the floor" : "lava without copper");
			heat.advance(20 * MINUTE);
			report(helper, heat, "20 minutes later");
			double hottest = -100;

			for (BlockPos pos : BlockPos.betweenClosed(1, 1, 1, 7, 1, 7)) {
				hottest = Math.max(hottest, heat.temperature(helper.absolutePos(pos)));
			}

			HeatGameTest.log("the hottest plank of the floor %.0f", hottest);
			HeatGameTest.check(helper, hottest < Yearwheel.config().heat.glowAbove, "the floor burns the feet: " + hottest);
		}

		HeatGameTest.check(helper, air[1] > 8 && air[1] < 35 && air[1] > air[0] + 5, "air " + air[1] + ", without copper " + air[0]);
		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 24)
	public void aSmokeDuctUnderTheFloorWarmsAHouse(GameTestHelper helper) {
		ground(helper);
		HeatGameTest.room(helper, 7, 4, Blocks.STONE_BRICKS, Blocks.OAK_PLANKS);

		for (BlockPos pos : BlockPos.betweenClosed(0, -1, 0, 9, 1, 8)) {
			helper.setBlock(pos, Blocks.STONE_BRICKS);
		}

		// The fire lies in a pit under one end of the room, the duct goes to a chimney behind the other wall.
		helper.setBlock(new BlockPos(1, -1, 4), Blocks.CAMPFIRE);

		for (int x = 1; x <= 9; x++) {
			helper.setBlock(new BlockPos(x, 0, 4), Blocks.AIR);
		}

		for (int y = 0; y <= 8; y++) {
			for (Direction side : Direction.Plane.HORIZONTAL) {
				BlockPos wall = new BlockPos(9, y, 4).relative(side);

				if (y > 0 || side != Direction.WEST) {
					helper.setBlock(wall, Blocks.STONE_BRICKS);
				}
			}

			helper.setBlock(new BlockPos(9, y, 4), Blocks.AIR);
		}

		HeatLevel heat = HeatGameTest.heat(helper, -7);
		heat.advance(10 * MINUTE);
		double air = report(helper, heat, "a smoke duct under the floor");
		HeatGameTest.log("duct from the fire to the chimney: %.1f, %.1f, %.1f; smoke %.2f, %.2f; smoke in the room %.2f", at(helper, heat, 1, 0, 4), at(helper, heat, 4, 0, 4),
			at(helper, heat, 8, 0, 4), heat.smoke(helper.absolutePos(new BlockPos(4, 0, 4))), heat.smoke(helper.absolutePos(new BlockPos(9, 2, 4))),
			heat.smoke(helper.absolutePos(new BlockPos(4, 5, 4))));
		HeatGameTest.check(helper, air > 3, "the duct does not warm: " + air);
		HeatGameTest.check(helper, heat.smoke(helper.absolutePos(new BlockPos(4, 5, 4))) == 0, "smoke comes through the floor");
		helper.succeed();
	}

	/** Earth under and around a house, without the barriers of the test. */
	private static void ground(GameTestHelper helper) {
		for (BlockPos pos : BlockPos.betweenClosed(-4, -4, -3, 12, 9, 11)) {
			helper.setBlock(pos, pos.getY() < 2 ? Blocks.DIRT : Blocks.AIR);
		}
	}

	private static double report(GameTestHelper helper, HeatLevel heat, String what) {
		double[] layers = new double[4];
		double sum = 0;

		for (BlockPos pos : BlockPos.betweenClosed(1, 2, 1, 7, 5, 7)) {
			double temperature = heat.temperature(helper.absolutePos(pos));
			layers[pos.getY() - 2] += temperature / 49;
			sum += temperature / 196;
		}

		HeatGameTest.log("%s at -7: floor %.1f, feet %.1f, head %.1f, above %.1f, ceiling %.1f", what, at(helper, heat, 4, 1, 2), layers[0], layers[1], layers[2], layers[3]);
		return sum;
	}

	private static double at(GameTestHelper helper, HeatLevel heat, int x, int y, int z) {
		return heat.temperature(helper.absolutePos(new BlockPos(x, y, z)));
	}

	@GameTest(skyAccess = true, padding = 8)
	public void aBlizzardLeavesDriftsOfLooseSnow(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);
		ServerLevel level = helper.getLevel();
		YearwheelConfig config = Yearwheel.config();

		for (BlockPos pos : BlockPos.betweenClosed(0, -4, 0, 7, 5, 7)) {
			helper.setBlock(pos, pos.getY() < 2 ? Blocks.STONE : Blocks.AIR);
		}

		BlockPos snow = new BlockPos(3, 2, 3);
		BlockPos at = helper.absolutePos(snow);
		ServerPlayer player = BodyGameTest.join(helper);
		// The barriers around the test would be walls to the wind, WindGameTest looks after that.
		config.wind.enabled = false;

		try {
			inABlizzard(helper, () -> {
				int usual = SeasonSnow.limit(level, at, config);
				int most = SeasonSnow.stormLimit(level, at, config);
				helper.setBlock(new BlockPos(5, 2, 3), Blocks.OAK_DOOR);
				int door = SeasonSnow.stormLimit(level, at, config);
				helper.setBlock(new BlockPos(5, 2, 3), Blocks.AIR);
				HeatGameTest.check(helper, usual == config.snow.maxGroundLayers && door == usual && most > usual, "usual " + usual + ", blizzard " + most + ", by a door " + door);

				for (int i = 0; i < 400; i++) {
					SeasonSnow.fall(level, at, true, level.getRandom(), config);
				}

				HeatGameTest.check(helper, SeasonSnow.depth(level, at) == most, "a blizzard left " + SeasonSnow.depth(level, at) + " of " + most);
				SeasonSnow.set(level, at, 12);
				HeatGameTest.check(helper, layers(helper, snow) == 8 && layers(helper, snow.above()) == 4 && SeasonSnow.depth(level, at) == 12, "no drift of 12 layers");

				// Feet of a player sink in, those of a cow do not.
				HeatGameTest.check(helper, LooseSnow.at(level, at), "fresh snow is not loose");
				HeatGameTest.check(helper, surface(helper, snow, player) == 7, "bare feet stand at " + surface(helper, snow, player));
				player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
				HeatGameTest.check(helper, surface(helper, snow, player) == 10, "leather boots stand at " + surface(helper, snow, player));
				HeatGameTest.check(helper, surface(helper, snow, null) == 11, "a mob stands at " + surface(helper, snow, null));
				player.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
				SeasonSnow.set(level, at, 9);
				HeatGameTest.check(helper, surface(helper, snow, player) == 4, "9 layers: bare feet stand at " + surface(helper, snow, player));
				SeasonService.setTicks(level.getServer(), SeasonService.ticks(level.getServer()) + CalendarMath.DAY_TICKS);
				HeatGameTest.check(helper, !LooseSnow.at(level, at) && surface(helper, snow, player) == 7, "snow of yesterday is still loose");

				// Thaws as one column from the top, without leaving anything in the air.
				for (int i = 0; i < 2000 && SeasonSnow.depth(level, at) > 0; i++) {
					SeasonSnow.melt(level, at.above(), 10, level.getRandom(), config);
					SeasonSnow.melt(level, at, 10, level.getRandom(), config);
					HeatGameTest.check(helper, layers(helper, snow.above()) == 0 || layers(helper, snow) == 8, "snow hangs in the air");
				}

				HeatGameTest.check(helper, helper.getBlockState(snow).isAir() && helper.getBlockState(snow.above()).isAir(), "a drift did not melt");
			});
		} finally {
			config.wind.enabled = true;
		}

		BodyGameTest.leave(helper, player);
		helper.succeed();
	}

	/** Whoever is heavy enough presses the snow down, layer by layer, but never away. */
	@GameTest(skyAccess = true, padding = 8)
	public void stepsPressTheSnowDown(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);
		ServerLevel level = helper.getLevel();

		for (BlockPos pos : BlockPos.betweenClosed(0, -4, 0, 7, 5, 7)) {
			helper.setBlock(pos, pos.getY() < 2 ? Blocks.STONE : Blocks.AIR);
		}

		BlockPos snow = new BlockPos(3, 2, 3);
		BlockPos at = helper.absolutePos(snow);
		ServerPlayer player = BodyGameTest.join(helper);
		var villager = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, snow);
		var rabbit = helper.spawnWithNoFreeWill(EntityTypes.RABBIT, snow);
		player.setOnGround(true);
		villager.setOnGround(true);
		rabbit.setOnGround(true);

		for (int i = 0; i < 100; i++) {
			SeasonSnow.set(level, at, 5);
			SnowPaths.step(level, rabbit, at);
			HeatGameTest.check(helper, SeasonSnow.depth(level, at) == 5, "a rabbit leaves a path");
		}

		for (var walker : List.of(player, villager)) {
			SeasonSnow.set(level, at, 12);
			SnowPaths.step(level, walker, at.above());
			HeatGameTest.check(helper, SeasonSnow.depth(level, at) >= 11, "one step took more than a layer");

			for (int i = 0; i < 400; i++) {
				SnowPaths.step(level, walker, SeasonSnow.depth(level, at) > 8 ? at.above() : at);
			}

			HeatGameTest.check(helper, SeasonSnow.depth(level, at) == 1 && helper.getBlockState(snow.above()).isAir(), walker + " left " + SeasonSnow.depth(level, at));
		}

		BodyGameTest.leave(helper, player);
		helper.succeed();
	}

	/** Nobody's breath shows in a warm room, whatever the weather outside. */
	@GameTest(skyAccess = true, padding = 8)
	public void breathShowsByTheAirAtTheHead(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);

		for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, 7, 5, 7)) {
			helper.setBlock(pos, pos.getY() < 2 ? Blocks.STONE : Blocks.AIR);
		}

		var villager = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(3, 2, 3));
		inABlizzard(helper, () -> {
			HeatGameTest.check(helper, Breath.thickness(helper.getLevel(), villager) >= 3, "breath in a blizzard: " + Breath.thickness(helper.getLevel(), villager));
			villager.setInvisible(true);
			HeatGameTest.check(helper, Breath.thickness(helper.getLevel(), villager) == 0, "breath gives an invisible villager away");
			villager.setInvisible(false);
			Yearwheel.config().visuals.breathBelow = -40;
			HeatGameTest.check(helper, Breath.thickness(helper.getLevel(), villager) == 0, "breath in warm air");
			Yearwheel.config().visuals.breathBelow = 5;
		});
		helper.succeed();
	}

	/** Height in layers at which somebody stands on the snow that begins in this cell. */
	private static int surface(GameTestHelper helper, BlockPos pos, ServerPlayer player) {
		int top = 0;

		for (int i = 0; i < 2; i++) {
			BlockPos cell = pos.above(i);
			BlockState state = helper.getBlockState(cell);
			var shape = state.getCollisionShape(helper.getLevel(), helper.absolutePos(cell), player == null ? CollisionContext.empty() : CollisionContext.of(player));
			top = shape.isEmpty() ? top : (int) Math.round((i + shape.max(Direction.Axis.Y)) * 8);
		}

		return top;
	}

	private static int layers(GameTestHelper helper, BlockPos pos) {
		return helper.getBlockState(pos).is(Blocks.SNOW) ? helper.getBlockState(pos).getValue(SnowLayerBlock.LAYERS) : 0;
	}

	/** The pond of the snow scene: with magma in it the ice counts as a source of cold and kept itself frozen. */
	@GameTest(skyAccess = true, padding = 8)
	public void iceByMagmaThawsInTheCatchUp(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);
		ServerLevel level = helper.getLevel();
		YearwheelConfig config = Yearwheel.config();

		for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 7, 4, 7)) {
			helper.setBlock(pos, pos.getY() < 3 ? Blocks.STONE : Blocks.AIR);
		}

		BlockPos water = new BlockPos(5, 2, 5);
		BlockPos at = helper.absolutePos(water);
		helper.setBlock(water, Blocks.WATER);
		helper.setBlock(new BlockPos(1, 2, 1), Blocks.MAGMA_BLOCK);
		SeasonIce.freeze(level, level.getChunkAt(at), at, CalendarMath.ticksOf(Season.WINTER, 8, config.calendar), 5, config);
		long now = SeasonService.ticks(level.getServer());
		long spring = CalendarMath.ticksOf(Season.SPRING, 9, config.calendar) + CalendarMath.yearTicks(config.calendar);
		HeatLevel heat = HeatField.of(level);

		try {
			SeasonService.setTicks(level.getServer(), spring);
			heat.hold(at);
			heat.advance(MINUTE);
			HeatGameTest.log("ice by magma in spring: it has %.1f, the air above %.1f", Temperatures.at(level, at), Temperatures.at(level, at.above()));
			CatchUp.run(level, level.getChunkAt(at), spring, spring - 100, SNOWY, config);
		} finally {
			heat.release();
			heat.advance(0);
			SeasonService.setTicks(level.getServer(), now);
		}

		helper.assertBlockPresent(Blocks.WATER, water);
		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 8)
	public void placedIceMeltsByTemperature(GameTestHelper helper) {
		YearwheelConfig config = Yearwheel.config();
		helper.setBiome(Biomes.PLAINS);
		ServerLevel level = helper.getLevel();

		for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 7, 4, 7)) {
			helper.setBlock(pos, pos.getY() < 2 ? Blocks.STONE : Blocks.AIR);
		}

		Block[] kinds = {Blocks.ICE, Blocks.PACKED_ICE, Blocks.BLUE_ICE};
		double[] ticks = new double[kinds.length];
		long now = SeasonService.ticks(level.getServer());

		try {
			for (int kind = 0; kind < kinds.length; kind++) {
				HeatGameTest.check(helper, kinds[kind].defaultBlockState().isRandomlyTicking(), kinds[kind] + " gets no random ticks");
				BlockPos pos = new BlockPos(1 + 2 * kind, 2, 3);
				SeasonService.setTicks(level.getServer(), CalendarMath.ticksOf(Season.WINTER, 6, config.calendar));
				helper.setBlock(pos, kinds[kind]);

				for (int i = 0; i < 300; i++) {
					helper.randomTick(pos);
				}

				helper.assertBlockPresent(kinds[kind], pos);
				SeasonService.setTicks(level.getServer(), CalendarMath.ticksOf(Season.SUMMER, 6, config.calendar));

				// Buried on all sides it keeps.
				for (Direction side : Direction.values()) {
					helper.setBlock(pos.relative(side), Blocks.STONE);
				}

				for (int i = 0; i < 300; i++) {
					helper.randomTick(pos);
				}

				helper.assertBlockPresent(kinds[kind], pos);
				helper.setBlock(pos.above(), Blocks.AIR);

				for (int round = 0; round < 10; round++) {
					helper.setBlock(pos, kinds[kind]);

					for (; helper.getBlockState(pos).is(kinds[kind]) && ticks[kind] < 100000; ticks[kind]++) {
						helper.randomTick(pos);
					}

					helper.assertBlockPresent(Blocks.WATER, pos);
				}
			}
		} finally {
			SeasonService.setTicks(level.getServer(), now);
		}

		HeatGameTest.log("minutes until placed ice melts in summer: ice %.1f, packed %.1f, blue %.1f", ticks[0] / 10 * 68 / 60, ticks[1] / 10 * 68 / 60, ticks[2] / 10 * 68 / 60);
		HeatGameTest.check(helper, ticks[1] > ticks[0] * 2 && ticks[2] > ticks[1] * 2, "denser ice does not last longer");
		helper.succeed();
	}
}
