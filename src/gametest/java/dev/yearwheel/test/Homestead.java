package dev.yearwheel.test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The home for the pictures of the page and the short film: a small house as a player builds it, a shed with a flat roof,
 * a field, a pen, a path, all fitted into real land.
 *
 * <p>Places are given as u to the east, w up and v to the north, from the front left corner of the house. The front looks south.
 */
final class Homestead {
	/** The front door, its lower half. The yard before it is free for 14 blocks, 6 wide. */
	static final int[] DOOR = {2, 0, 0};
	/** The campfire in the fireplace, and the trapdoor above it: closed, it keeps the smoke in the room. */
	static final int[] HEARTH = {7, 0, 5};
	static final int[] DAMPER = {7, 2, 5};
	/** The flat roof of the shed, which gives way under deep snow; its walls run along the edge. */
	static final int[] SHED_FROM = {-14, 3, 1};
	static final int[] SHED_TO = {-4, 3, 11};
	/** The barn: its door, and the air inside, which the animals warm by themselves while the door is shut. */
	static final int[] BARN_DOOR = {15, 0, 1};
	static final int[] BARN_FROM = {13, 0, 2};
	static final int[] BARN_TO = {17, 3, 7};
	/** The field between its fences. */
	static final int[] FIELD_FROM = {4, 0, -10};
	static final int[] FIELD_TO = {12, 0, -4};

	private final BlockPos origin;
	private final List<String> commands = new ArrayList<>();

	private Homestead(BlockPos origin) {
		this.origin = origin;
	}

	BlockPos at(int u, int w, int v) {
		return this.origin.offset(u, w, -v);
	}

	BlockPos at(int[] place) {
		return this.at(place[0], place[1], place[2]);
	}

	/** A point, for the camera. */
	Vec3 point(double u, double w, double v) {
		return new Vec3(this.origin.getX() + u + 0.5, this.origin.getY() + w, this.origin.getZ() - v + 0.5);
	}

	/** Level land above the sea near a place, looked up without making the land. */
	static BlockPos site(ServerLevel level, BlockPos near) {
		var generator = level.getChunkSource().getGenerator();
		var random = level.getChunkSource().randomState();
		BlockPos best = null;
		double least = Double.MAX_VALUE;

		for (int x = near.getX() - 240; x <= near.getX() + 240; x += 20) {
			for (int z = near.getZ() - 240; z <= near.getZ() + 240; z += 20) {
				int low = Integer.MAX_VALUE;
				int high = Integer.MIN_VALUE;
				int sum = 0;

				for (int point = 0; point < 25; point++) {
					int height = generator.getFirstFreeHeight(x + (point % 5 - 2) * 9, z + (point / 5 - 2) * 8, Heightmap.Types.WORLD_SURFACE_WG, level, random);
					low = Math.min(low, height);
					high = Math.max(high, height);
					sum += height;
				}

				double cost = high - low + near.distSqr(new BlockPos(x, near.getY(), z)) / 200_000;

				if (low > level.getSeaLevel() && cost < least) {
					least = cost;
					best = new BlockPos(x, Math.round(sum / 25F), z);
				}
			}
		}

		if (best == null) {
			throw new AssertionError("no level land near " + near);
		}

		return best;
	}

	/** @param fire whether the campfire burns and its chimney is open */
	static Homestead build(TestServerContext server, BlockPos origin, boolean fire) {
		Homestead home = new Homestead(origin);
		server.runOnServer(minecraft -> {
			home.land(minecraft.overworld());
			home.fell(minecraft.overworld());
			home.house(fire);
			home.shed();
			home.barn();
			home.field();
			home.garden();
			home.trees();
			home.run(minecraft);
		});
		return home;
	}

	private void run(MinecraftServer server) {
		for (String command : this.commands) {
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
		}

		this.commands.clear();
	}

	private void set(int u, int w, int v, String block) {
		BlockPos pos = this.at(u, w, v);
		this.commands.add("setblock %d %d %d minecraft:%s".formatted(pos.getX(), pos.getY(), pos.getZ(), block));
	}

	/** Without the neighbours looking at it: for halves that need each other. */
	private void half(int u, int w, int v, String block) {
		this.set(u, w, v, block + " strict");
	}

	private void box(int u, int w, int v, int u2, int w2, int v2, String block) {
		BlockPos a = this.at(u, w, v);
		BlockPos b = this.at(u2, w2, v2);
		this.commands.add("fill %d %d %d %d %d %d minecraft:%s".formatted(a.getX(), a.getY(), a.getZ(), b.getX(), b.getY(), b.getZ(), block));
	}

	private void walls(int u, int v, int u2, int v2, int w, int w2, String block) {
		this.box(u, w, v, u2, w2, v, block);
		this.box(u, w, v2, u2, w2, v2, block);
		this.box(u, w, v, u, w2, v2, block);
		this.box(u2, w, v, u2, w2, v2, block);
	}

	/** Levels the ground with soft edges and takes the trees away that stand in it. */
	private void land(ServerLevel level) {
		int base = this.origin.getY();

		for (int u = -30; u <= 34; u++) {
			for (int v = -24; v <= 24; v++) {
				double wave = 0.09 * Math.sin(u * 0.55 + v * 0.3) + 0.07 * Math.sin(v * 0.7 - u * 0.2);
				double away = Math.hypot((u - 2) / 22.0, v / 16.5) + wave;

				if (away > 1.35) {
					continue;
				}

				BlockPos column = this.at(u, 0, v);
				int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());

				while (level.getBlockState(column.atY(top - 1)).is(BlockTags.LOGS) || level.getBlockState(column.atY(top - 1)).isAir()) {
					top--;
				}

				double part = Math.clamp((away - 0.9) / 0.45, 0, 1);
				int goal = (int) Math.round(base + (top - base) * part * part * (3 - 2 * part));

				if (away < 1) {
					for (int y = Math.min(goal, top); y < base + 24; y++) {
						if (!level.getBlockState(column.atY(y)).isAir()) {
							level.setBlock(column.atY(y), Blocks.AIR.defaultBlockState(), 2);
						}
					}
				}

				for (int y = goal; y < top; y++) {
					level.setBlock(column.atY(y), Blocks.AIR.defaultBlockState(), 2);
				}

				for (int y = Math.min(goal, top) - 3; y < goal - 1; y++) {
					level.setBlock(column.atY(y), Blocks.DIRT.defaultBlockState(), 2);
				}

				if (goal != top || away < 1) {
					level.setBlock(column.atY(goal - 1), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				}
			}
		}
	}

	/** Trunks whose foot went with the ground would hang in the air. */
	private void fell(ServerLevel level) {
		Set<BlockPos> hanging = new HashSet<>();
		ArrayDeque<BlockPos> rooted = new ArrayDeque<>();

		for (BlockPos pos : BlockPos.betweenClosed(this.at(-40, -8, 32), this.at(44, 32, -34))) {
			if (level.getBlockState(pos).is(BlockTags.LOGS)) {
				BlockState below = level.getBlockState(pos.below());

				if (below.is(BlockTags.DIRT) || below.is(Blocks.GRASS_BLOCK)) {
					rooted.add(pos.immutable());
				} else {
					hanging.add(pos.immutable());
				}
			}
		}

		while (!rooted.isEmpty()) {
			BlockPos log = rooted.poll();

			for (BlockPos near : BlockPos.betweenClosed(log.offset(-1, -1, -1), log.offset(1, 1, 1))) {
				if (hanging.remove(near)) {
					rooted.add(near.immutable());
				}
			}
		}

		hanging.forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2));
	}

	/** Snow does not lie on a trodden path, on grass or on flowers: for pictures of winter the ground is bare. */
	void bare(TestServerContext server) {
		server.runOnServer(minecraft -> {
			ServerLevel level = minecraft.overworld();

			for (BlockPos pos : BlockPos.betweenClosed(this.at(-24, -4, 20), this.at(26, 6, -22))) {
				BlockState state = level.getBlockState(pos);

				if (state.is(Blocks.DIRT_PATH)) {
					level.setBlock(pos, Blocks.COARSE_DIRT.defaultBlockState(), 2);
				} else if (state.is(BlockTags.FLOWERS) || state.is(BlockTags.CROPS) || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS) || state.is(Blocks.DEAD_BUSH)) {
					level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
				}
			}
		});
	}

	private void house(boolean fire) {
		Random random = new Random(5);
		// Stone below, planks between posts of oak, and a steep roof of spruce.
		this.box(0, -1, 0, 8, -1, 6, "cobblestone");
		this.box(1, -1, 1, 7, -1, 5, "spruce_planks");
		this.walls(0, 0, 8, 6, 0, 0, "cobblestone");
		this.walls(0, 0, 8, 6, 1, 2, "oak_planks");

		for (int u = 0; u <= 8; u++) {
			for (int v = 0; v <= 6; v += 6) {
				if (random.nextInt(3) == 0) {
					this.set(u, 0, v, random.nextBoolean() ? "mossy_cobblestone" : "stone_bricks");
				}
			}
		}

		for (int[] corner : new int[][]{{0, 0}, {8, 0}, {0, 6}, {8, 6}}) {
			this.box(corner[0], 0, corner[1], corner[0], 3, corner[1], "oak_log");
		}

		this.box(1, 3, 0, 7, 3, 0, "oak_log[axis=x]");
		this.box(1, 3, 6, 7, 3, 6, "oak_log[axis=x]");
		this.box(0, 3, 1, 0, 3, 5, "oak_log[axis=z]");
		this.box(8, 3, 1, 8, 3, 5, "oak_log[axis=z]");

		for (int u = 0; u <= 8; u += 8) {
			this.box(u, 4, 1, u, 4, 5, "oak_planks");
			this.box(u, 5, 2, u, 5, 4, "oak_planks");
			this.set(u, 6, 3, "oak_planks");
			this.set(u, 4, 3, "glass_pane");
		}

		// Whole logs in steps: snow lies on them, and goes when the house is warm.
		for (int step = 0; step < 4; step++) {
			this.box(-1, 3 + step, -1 + step, 9, 3 + step, -1 + step, "spruce_log[axis=x]");
			this.box(-1, 3 + step, 7 - step, 9, 3 + step, 7 - step, "spruce_log[axis=x]");
		}

		this.box(-1, 6, 3, 9, 6, 3, "spruce_log[axis=x]");
		this.box(-1, 7, 3, 9, 7, 3, "spruce_slab");

		// Windows with shutters, flowers below them.
		this.box(5, 1, 0, 6, 2, 0, "glass_pane");
		this.box(0, 1, 2, 0, 2, 3, "glass_pane");
		this.box(3, 1, 6, 4, 2, 6, "glass_pane");
		this.box(8, 1, 2, 8, 2, 2, "glass_pane");

		for (int w = 1; w <= 2; w++) {
			this.set(4, w, -1, "spruce_trapdoor[facing=south,open=true]");
			this.set(7, w, -1, "spruce_trapdoor[facing=south,open=true]");
			this.set(-1, w, 1, "spruce_trapdoor[facing=west,open=true]");
			this.set(-1, w, 4, "spruce_trapdoor[facing=west,open=true]");
		}

		this.set(5, 0, -1, "flowering_azalea_leaves[persistent=true]");
		this.set(6, 0, -1, "azalea_leaves[persistent=true]");
		this.half(2, 0, 0, "spruce_door[facing=north,half=lower]");
		this.half(2, 1, 0, "spruce_door[facing=north,half=upper]");
		this.half(1, 2, -1, "lantern[hanging=true]");
		this.half(3, 2, -1, "lantern[hanging=true]");

		// The fireplace in the corner, with hay below for a high column of smoke.
		this.set(7, -1, 5, "hay_block");
		this.box(6, 2, 5, 6, 9, 5, "stone_bricks");
		this.box(8, 0, 5, 8, 9, 5, "stone_bricks");
		this.box(7, 0, 6, 7, 9, 6, "stone_bricks");
		this.box(7, 2, 4, 7, 9, 4, "stone_bricks");
		this.box(7, 1, 5, 7, 9, 5, "air");

		for (int[] old : new int[][]{{6, 8, 5}, {8, 1, 5}, {8, 6, 5}, {7, 3, 6}, {7, 7, 6}, {7, 5, 4}, {7, 8, 4}}) {
			this.set(old[0], old[1], old[2], "cobblestone");
		}

		// Above the roof: slender corners, a rim of steps, a cap with the opening.
		for (int[] corner : new int[][]{{6, 4}, {8, 4}, {6, 6}, {8, 6}}) {
			this.box(corner[0], 7, corner[1], corner[0], 9, corner[1], "stone_brick_wall");
			this.set(corner[0], 10, corner[1], "stone_brick_slab");
		}

		this.set(6, 9, 5, "stone_brick_stairs[facing=east,half=top]");
		this.set(8, 9, 5, "stone_brick_stairs[facing=west,half=top]");
		this.set(7, 9, 4, "stone_brick_stairs[facing=north,half=top]");
		this.set(7, 9, 6, "stone_brick_stairs[facing=south,half=top]");
		this.set(6, 10, 5, "stone_brick_slab");
		this.set(8, 10, 5, "stone_brick_slab");
		this.set(7, 10, 4, "stone_brick_slab");
		this.set(7, 10, 6, "stone_brick_slab");
		this.set(6, 2, 4, "stone_brick_stairs[facing=east,half=top]");
		this.set(DAMPER[0], DAMPER[1], DAMPER[2], "spruce_trapdoor[facing=south,half=bottom,open=" + fire + "]");
		this.box(6, -1, 4, 7, -1, 4, "waxed_cut_copper");

		if (fire) {
			this.set(7, 0, 5, "campfire[signal_fire=true]");
		}

		// Inside.
		this.box(3, -1, 4, 5, -1, 4, "waxed_cut_copper");
		this.box(3, -1, 2, 3, -1, 3, "waxed_cut_copper");
		this.box(4, 3, 1, 4, 3, 5, "oak_log[axis=z]");
		this.half(4, 2, 3, "lantern[hanging=true]");
		this.half(1, 0, 4, "red_bed[facing=north,part=foot]");
		this.half(1, 0, 5, "red_bed[facing=north,part=head]");
		this.set(2, 0, 5, "chest[facing=south]");
		this.set(3, 0, 5, "bookshelf");
		this.set(3, 1, 5, "potted_poppy");
		this.set(4, 0, 5, "furnace[facing=south]");
		this.set(5, 0, 5, "crafting_table");
		this.set(5, 0, 2, "spruce_fence");
		this.set(5, 1, 2, "spruce_pressure_plate");
		this.set(4, 0, 2, "spruce_stairs[facing=west]");
		this.set(6, 0, 2, "spruce_stairs[facing=east]");
		this.box(2, 0, 3, 4, 0, 4, "white_carpet");
		this.set(3, 0, 3, "red_carpet");
		this.set(1, 0, 1, "barrel[facing=up]");
		this.set(1, 1, 1, "lantern");
		this.set(1, 1, 5, "air");
		// Firewood at the wall.
		this.box(-1, 0, 5, -1, 0, 6, "oak_log[axis=x]");
		this.set(9, 0, 1, "barrel[facing=up]");
		this.box(9, 0, 3, 9, 0, 4, "spruce_log[axis=z]");
		this.set(9, 1, 3, "spruce_log[axis=z]");
		this.set(9, 0, -1, "oak_leaves[persistent=true]");
		this.set(-1, 0, -1, "oak_leaves[persistent=true]");
	}

	private void shed() {
		this.box(-14, -1, 1, -4, -1, 11, "coarse_dirt");
		this.walls(-14, 1, -4, 11, 0, 0, "cobblestone");
		this.walls(-14, 1, -4, 11, 1, 2, "spruce_planks");

		for (int[] post : new int[][]{{-14, 1}, {-11, 1}, {-7, 1}, {-4, 1}, {-14, 5}, {-4, 5}, {-14, 8}, {-4, 8}, {-14, 11}, {-9, 11}, {-4, 11}}) {
			this.box(post[0], 0, post[1], post[0], 2, post[1], "spruce_log");
		}

		this.box(-14, 3, 1, -4, 3, 11, "oak_planks");
		this.box(-10, 0, 1, -8, 1, 1, "air");
		this.box(-10, 0, 1, -8, 0, 1, "spruce_fence_gate[facing=north,open=true]");
		this.set(-13, 1, 1, "glass_pane");
		this.set(-12, 1, 1, "glass_pane");
		this.box(-6, 1, 1, -5, 1, 1, "glass_pane");
		this.box(-4, 1, 3, -4, 1, 3, "glass_pane");
		this.half(-9, 2, 3, "lantern[hanging=true]");
		this.box(-13, 0, 8, -11, 0, 10, "hay_block");
		this.box(-13, 1, 9, -12, 1, 10, "hay_block[axis=x]");
		// A cart.
		this.box(-13, 0, 4, -12, 0, 4, "spruce_slab[type=top]");
		this.set(-13, 1, 4, "barrel[facing=up]");
		this.set(-12, 1, 4, "hay_block");
		this.set(-13, 0, 3, "spruce_trapdoor[facing=south,open=true]");
		this.set(-12, 0, 3, "spruce_trapdoor[facing=south,open=true]");
		this.set(-11, 0, 4, "spruce_fence");
		this.set(-5, 0, 10, "barrel[facing=up]");
		this.set(-6, 0, 10, "barrel[facing=south]");
		this.set(-5, 1, 10, "barrel[facing=south]");
		this.set(-5, 0, 7, "composter[level=5]");
		this.half(-7, 2, 0, "lantern[hanging=true]");
		this.set(-7, 3, 0, "spruce_trapdoor[facing=south,half=bottom]");
	}

	/** A small red barn with its gable to the yard: beams, a loft, hay, a trough, and light in the windows. */
	private void barn() {
		this.box(12, -1, 1, 18, -1, 8, "cobblestone");
		this.box(13, -1, 2, 17, -1, 7, "podzol");
		this.box(15, -1, 2, 15, -1, 5, "dirt_path");
		this.walls(12, 1, 18, 8, 0, 0, "stone_bricks");
		this.walls(12, 1, 18, 8, 1, 3, "mangrove_planks");

		for (int[] post : new int[][]{{12, 1}, {18, 1}, {12, 8}, {18, 8}}) {
			this.box(post[0], 0, post[1], post[0], 3, post[1], "stripped_birch_log");
		}

		for (int v = 1; v <= 8; v += 7) {
			this.box(13, 3, v, 17, 3, v, "stripped_birch_log[axis=x]");
			this.box(13, 4, v, 17, 4, v, "mangrove_planks");
			this.box(14, 5, v, 16, 5, v, "mangrove_planks");
			this.set(15, 6, v, "mangrove_planks");
			this.set(15, 4, v, "glass_pane");
		}

		for (int step = 0; step < 4; step++) {
			this.box(11 + step, 3 + step, 0, 11 + step, 3 + step, 9, "dark_oak_log[axis=z]");
			this.box(19 - step, 3 + step, 0, 19 - step, 3 + step, 9, "dark_oak_log[axis=z]");
		}

		this.box(15, 6, 0, 15, 6, 9, "dark_oak_log[axis=z]");
		this.box(15, 7, 0, 15, 7, 9, "dark_oak_slab");
		this.half(15, 0, 1, "spruce_door[facing=north,half=lower]");
		this.half(15, 1, 1, "spruce_door[facing=north,half=upper]");
		this.half(14, 2, 0, "lantern[hanging=true]");
		this.set(14, 3, 0, "spruce_trapdoor[facing=south,half=bottom]");
		this.set(13, 1, 1, "glass_pane");
		this.set(17, 1, 1, "glass_pane");
		this.box(12, 1, 4, 12, 1, 5, "glass_pane");
		this.box(18, 1, 4, 18, 1, 5, "glass_pane");
		// Inside: a loft with hay over the back, a rail, a trough.
		this.box(13, 3, 4, 17, 3, 4, "stripped_spruce_log[axis=x]");
		this.box(13, 3, 5, 17, 3, 7, "spruce_planks");
		this.box(13, 4, 6, 14, 4, 7, "hay_block");
		this.set(16, 4, 7, "hay_block[axis=x]");
		this.half(15, 2, 4, "lantern[hanging=true]");
		this.half(14, 2, 7, "lantern[hanging=true]");
		this.box(13, 0, 7, 14, 0, 7, "hay_block[axis=x]");
		this.set(13, 1, 7, "hay_block");
		this.set(17, 0, 7, "water_cauldron[level=3]");
		this.set(17, 0, 2, "barrel[facing=up]");
		this.set(13, 0, 2, "composter[level=6]");
		this.box(3, -1, -2, 15, -1, -2, "dirt_path");
		this.box(15, -1, -1, 15, -1, 0, "dirt_path");
	}

	private void field() {
		this.box(4, -1, -10, 12, -1, -4, "farmland[moisture=7]");
		this.set(8, -1, -7, "water");
		String[] rows = {"wheat[age=7]", "wheat[age=7]", "carrots[age=7]", "potatoes[age=7]", "carrots[age=7]", "wheat[age=7]", "wheat[age=7]"};

		for (int row = 0; row < rows.length; row++) {
			this.box(4, 0, -10 + row, 12, 0, -10 + row, rows[row]);
		}

		this.set(8, 0, -7, "lily_pad");
		this.walls(3, -11, 13, -3, 0, 0, "oak_fence");
		this.set(3, 0, -7, "oak_fence_gate[facing=west]");
		this.set(13, 1, -11, "lantern");
		this.set(3, 1, -3, "lantern");
		// A scarecrow.
		this.set(11, 0, -5, "oak_fence");
		this.set(11, 1, -5, "hay_block");
		this.set(10, 1, -5, "oak_fence");
		this.set(12, 1, -5, "oak_fence");
		this.set(11, 2, -5, "carved_pumpkin[facing=south]");
	}

	/** Trees of the game around the place, thicker behind it: they turn, fall and grow back like all others. */
	private void trees() {
		String[] kinds = {"oak", "birch", "fancy_oak", "oak", "birch"};
		int[][] places = {{-19, 3}, {-20, 9}, {-17, 14}, {-11, 15}, {-5, 15}, {0, 11}, {4, 12}, {9, 11}, {14, 12}, {21, 9}, {19, 13}, {-1, 17}, {7, 17}, {13, 17},
			{22, -2}, {-20, -5}, {-19, -12}, {19, -11}, {24, 5}, {-24, 1}, {-25, 13}, {23, -7}, {-12, 20}, {3, 22}, {20, 19}, {-20, 20}};

		for (int i = 0; i < places.length; i++) {
			BlockPos pos = this.at(places[i][0], 0, places[i][1]);
			this.commands.add("execute positioned %d 0 %d positioned over world_surface run place feature minecraft:%s ~ ~ ~".formatted(pos.getX(), pos.getZ(), kinds[i % kinds.length]));
		}
	}

	private void garden() {
		Random random = new Random(11);
		// The pen in front of the shed.
		this.walls(-15, -8, -4, 0, 0, 0, "spruce_fence");
		this.box(-14, 0, 0, -5, 0, 0, "air");
		this.set(-15, 0, 0, "spruce_fence");
		this.set(-4, 0, 0, "spruce_fence");
		this.set(-4, 0, -4, "spruce_fence_gate[facing=east]");
		this.set(-13, -1, -6, "water");
		this.set(-12, -1, -6, "water");
		this.set(-15, 1, -8, "lantern");
		// A path that bends on its way to the door.
		int[] bends = {2, 2, 2, 1, 1, 0, 0, 0, -1, -1, -1, 0, 0, 1, 1, 2};

		for (int i = 0; i < bends.length; i++) {
			for (int side = 0; side < 2; side++) {
				this.set(bends[i] + side, -1, -1 - i, random.nextInt(8) == 0 ? "coarse_dirt" : "dirt_path");
			}
		}

		this.box(-3, -1, -4, 0, -1, -4, "dirt_path");

		for (int[] post : new int[][]{{-2, -7}, {3, -13}}) {
			this.set(post[0], 0, post[1], "spruce_fence");
			this.set(post[0], 1, post[1], "spruce_fence");
			this.set(post[0], 2, post[1], "lantern");
		}

		String[] plants = {"short_grass", "short_grass", "short_grass", "short_grass", "poppy", "dandelion", "cornflower", "oxeye_daisy", "azure_bluet"};

		for (int i = 0; i < 260; i++) {
			int u = random.nextInt(40) - 21;
			int v = random.nextInt(34) - 18;
			BlockPos pos = this.at(u, 0, v);
			this.commands.add(String.format(Locale.ROOT, "execute if block %d %d %d minecraft:grass_block run setblock %d %d %d minecraft:%s keep",
				pos.getX(), pos.getY() - 1, pos.getZ(), pos.getX(), pos.getY(), pos.getZ(), plants[random.nextInt(plants.length)]));
		}
	}

	/**
	 * Takes the front of the house away for a look inside. Barriers stand in its place: they cannot be seen, and the warmth stays.
	 */
	void cut(TestServerContext server) {
		server.runOnServer(minecraft -> {
			this.box(1, 0, 0, 7, 3, 0, "barrier strict");
			this.box(-1, 0, -1, 9, 3, -1, "air strict");

			for (int step = 0; step < 4; step++) {
				this.box(1, 4 + step, step, 7, 4 + step, step, "air strict");
				this.box(-1, 3 + step, -1 + step, 9, 3 + step, -1 + step, "barrier strict");
			}

			this.box(4, 3, 1, 4, 3, 1, "oak_log[axis=z]");
			this.run(minecraft);
		});
	}

	/** Builds the house again after {@link #cut}. */
	void close(TestServerContext server, boolean fire) {
		server.runOnServer(minecraft -> {
			this.box(-1, 3, -1, 9, 7, 7, "air strict");
			this.house(fire);
			this.run(minecraft);
		});
	}

	/** Two cows, a calf and two sheep in the barn: enough to keep it warm. */
	void herd(TestServerContext server) {
		String[] kinds = {"cow", "cow", "cow", "sheep", "sheep"};
		int[][] places = {{13, 4}, {17, 4}, {16, 6}, {14, 5}, {17, 5}};

		for (int i = 0; i < kinds.length; i++) {
			BlockPos pos = this.at(places[i][0], 0, places[i][1]);
			server.runCommand("summon minecraft:%s %d %d %d {PersistenceRequired:1b%s}".formatted(kinds[i], pos.getX(), pos.getY(), pos.getZ(), i == 2 ? ",Age:-24000" : ""));
		}
	}

	/** Sheep and cows in the pen, chickens in the yard. */
	void animals(TestServerContext server) {
		String[] kinds = {"sheep", "sheep", "sheep", "cow", "cow", "chicken", "chicken"};
		int[][] places = {{-12, -3}, {-8, -5}, {-6, -2}, {-10, -6}, {-13, -2}, {-7, -7}, {-9, -4}};

		for (int i = 0; i < kinds.length; i++) {
			BlockPos pos = this.at(places[i][0], 0, places[i][1]);
			server.runCommand("summon minecraft:%s %d %d %d {PersistenceRequired:1b}".formatted(kinds[i], pos.getX(), pos.getY(), pos.getZ()));
		}
	}
}
