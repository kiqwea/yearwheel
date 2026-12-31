package dev.yearwheel.nature;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.heat.Temperatures;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;

/**
 * A flat roof of a weak material gives way under deep snow where nothing strong is near enough. It cracks and sheds
 * dust for a while first, and any change that takes the danger away calls it off: less snow, warmth, a beam. What falls
 * takes the cracked blocks beside it along, so a piece of the roof comes down and not a block here and there.
 */
public final class RoofSnow {
	/** Warnings are looked at this often. */
	private static final int STEP = 10;
	private static final int CREAK_EVERY = 40;
	/** Breaks this close to each other count as one building. */
	private static final int SAME_BUILDING = 16;
	private static final int MINUTE = 1200;

	private static final Map<ServerLevel, Map<BlockPos, Warning>> WARNINGS = new HashMap<>();
	private static final Map<ServerLevel, List<Break>> BROKEN = new HashMap<>();

	private static GameRule<Boolean> rule;

	/** @param snow the layers that weigh on the block below */
	private record Warning(BlockPos snow, long since, long until) {
	}

	private record Break(BlockPos pos, long time) {
	}

	private RoofSnow() {
	}

	public static void register() {
		rule = GameRuleBuilder.forBoolean(true).category(GameRuleCategory.UPDATES)
			.buildAndRegister(Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "roof_collapse"));
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (level.getGameTime() % STEP == 0) {
				tick(level);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WARNINGS.clear();
			BROKEN.clear();
		});
	}

	/** A random tick of a snow layer near a player. */
	public static void look(ServerLevel level, BlockPos snow, RandomSource random) {
		// Heat is not saved: a heated house needs the time to warm up again before anyone judges its roof.
		if (HeatField.settled(level, snow.below())) {
			warn(level, snow, random);
		}
	}

	/** Starts the warning if the block under this snow is about to give way. */
	public static boolean warn(ServerLevel level, BlockPos snow, RandomSource random) {
		YearwheelConfig.Roofs config = Yearwheel.config().roofs;

		if (!endangered(level, snow)) {
			return false;
		}

		BlockPos block = snow.below().immutable();
		long now = level.getGameTime();
		WARNINGS.computeIfAbsent(level, key -> new LinkedHashMap<>()).putIfAbsent(block, new Warning(snow.immutable(), now, now + length(random, config)));
		return true;
	}

	private static long length(RandomSource random, YearwheelConfig.Roofs config) {
		return Math.round((config.warningMinSeconds + random.nextDouble() * (config.warningMaxSeconds - config.warningMinSeconds)) * 20);
	}

	/** Whether the block under this snow cannot carry it. */
	public static boolean endangered(ServerLevel level, BlockPos snow) {
		YearwheelConfig config = Yearwheel.config();
		BlockState state = level.getBlockState(snow);
		BlockPos block = snow.below();

		return level.getGameRules().get(rule) && state.is(Blocks.SNOW) && state.getValue(SnowLayerBlock.LAYERS) >= config.roofs.layers
			&& weak(level.getBlockState(block)) && hollow(level, block, config.snow.roofAirWithin)
			// Snow on a warm roof is melting away, not piling up.
			&& Temperatures.underSnow(level, snow) <= 0
			&& !supported(level, block, config)
			&& level.structureManager().getStructureWithPieceAt(block, StructureTags.VILLAGE) == null;
	}

	private static boolean weak(BlockState state) {
		return state.is(ModTags.WEAK_ROOF);
	}

	private static boolean solid(ServerLevel level, BlockPos pos, BlockState state) {
		return !state.is(Blocks.SNOW) && !state.getCollisionShape(level, pos).isEmpty();
	}

	/** Whether there is a room under a block. Without one it rests on a wall or on the ground. */
	private static boolean hollow(ServerLevel level, BlockPos pos, int within) {
		for (int down = 1; down <= within; down++) {
			BlockPos inside = pos.below(down);

			if (!level.isOutsideBuildHeight(inside) && !solid(level, inside, level.getBlockState(inside))) {
				return true;
			}
		}

		return false;
	}

	/** Looks along the roof for something that carries it: a strong block in it, a beam under it, or a wall. */
	private static boolean supported(ServerLevel level, BlockPos start, YearwheelConfig config) {
		ArrayDeque<BlockPos> near = new ArrayDeque<>(List.of(start));
		ArrayDeque<BlockPos> next = new ArrayDeque<>();
		Set<BlockPos> seen = new HashSet<>(near);

		for (int distance = 0; distance <= config.roofs.supportReach; distance++) {
			for (BlockPos pos : near) {
				BlockPos under = pos.below();
				BlockState below = level.getBlockState(under);

				if (!weak(below) && solid(level, under, below) && below.isFaceSturdy(level, under, Direction.UP)
					|| !hollow(level, pos, config.snow.roofAirWithin)) {
					return true;
				}

				if (distance == config.roofs.supportReach) {
					continue;
				}

				for (Direction side : Direction.Plane.HORIZONTAL) {
					BlockPos beside = pos.relative(side);

					// What is not loaded is not known: better a roof too many than one that fell for nothing.
					if (!level.isLoaded(beside)) {
						return true;
					}

					BlockState state = level.getBlockState(beside);

					if (seen.add(beside) && solid(level, beside, state)) {
						if (!weak(state)) {
							return true;
						}

						next.add(beside);
					}
				}
			}

			near = next;
			next = new ArrayDeque<>();
		}

		return false;
	}

	private static void tick(ServerLevel level) {
		Map<BlockPos, Warning> warnings = WARNINGS.get(level);

		if (warnings == null || warnings.isEmpty() || !NatureService.active(level)) {
			return;
		}

		long now = level.getGameTime();

		for (BlockPos block : List.copyOf(warnings.keySet())) {
			// What fell a moment ago may have changed it.
			Warning warning = warnings.get(block);

			if (!level.isLoaded(block) || !endangered(level, warning.snow())) {
				warnings.remove(block);
				level.destroyBlockProgress(breaker(block), block, -1);
			} else if (now < warning.until()) {
				show(level, block, warning, now);
			} else if (roomToBreak(level, block, now)) {
				warnings.remove(block);
				collapse(level, warning.snow(), block);
				takeAlong(level, warnings, block, now);
			} else {
				holdOn(level, warnings, block, now);
			}
		}
	}

	/** The load of a block that fell hangs on those beside it: the cracked ones follow at once. */
	private static void takeAlong(ServerLevel level, Map<BlockPos, Warning> warnings, BlockPos fallen, long now) {
		for (Direction side : Direction.Plane.HORIZONTAL) {
			long soon = now + STEP * (1 + level.getRandom().nextInt(2));
			warnings.computeIfPresent(fallen.relative(side), (pos, warning) -> new Warning(warning.snow(), warning.since(), Math.min(warning.until(), soon)));
		}
	}

	/**
	 * Enough of this building has come down for now. The rest gets a warning of its own from the beginning: a block that
	 * is cracked through falls, it does not hang there.
	 */
	private static void holdOn(ServerLevel level, Map<BlockPos, Warning> warnings, BlockPos block, long now) {
		long room = BROKEN.get(level).stream().filter(old -> old.pos().closerThan(block, SAME_BUILDING)).mapToLong(Break::time).min().orElse(now) + MINUTE;
		YearwheelConfig.Roofs config = Yearwheel.config().roofs;
		warnings.replaceAll((pos, warning) -> pos.closerThan(block, SAME_BUILDING)
			? new Warning(warning.snow(), now, Math.max(room, now + length(level.getRandom(), config))) : warning);
	}

	/** An id of its own for the cracks of each block: no entity has a negative one. */
	private static int breaker(BlockPos pos) {
		return pos.hashCode() | Integer.MIN_VALUE;
	}

	private static void show(ServerLevel level, BlockPos block, Warning warning, long now) {
		double share = Math.min(1, (double) (now - warning.since()) / Math.max(1, warning.until() - warning.since()));
		level.destroyBlockProgress(breaker(block), block, (int) (share * 9));
		BlockState state = level.getBlockState(block);
		// Dust falls into the room, where whoever is at home sees it.
		level.sendParticles(new BlockParticleOption(ParticleTypes.FALLING_DUST, state),
			block.getX() + 0.5, block.getY() - 0.05, block.getZ() + 0.5, 1 + (int) (share * 3), 0.3, 0, 0.3, 0);

		if (Math.floorMod(now + block.hashCode() / STEP * STEP, CREAK_EVERY) == 0) {
			state.getSounds(level).hitSound().ifPresent(sound ->
				level.playSound(null, block, sound.value(), SoundSource.BLOCKS, (float) (0.6 + share), 0.5F));
		}
	}

	private static boolean roomToBreak(ServerLevel level, BlockPos block, long now) {
		List<Break> broken = BROKEN.computeIfAbsent(level, key -> new ArrayList<>());
		broken.removeIf(old -> now - old.time() >= MINUTE || old.time() > now);
		return broken.stream().filter(old -> old.pos().closerThan(block, SAME_BUILDING)).count() < Yearwheel.config().roofs.breaksPerMinute;
	}

	/** The block falls out as an item, and its snow pours into the room below. */
	private static void collapse(ServerLevel level, BlockPos snow, BlockPos block) {
		BlockState state = level.getBlockState(block);
		int depth = SeasonSnow.depth(level, snow);
		int count = state.getBlock() instanceof SlabBlock && state.getValue(SlabBlock.TYPE) == SlabType.DOUBLE ? 2 : 1;
		level.destroyBlockProgress(breaker(block), block, -1);
		SeasonSnow.set(level, snow, 0);
		level.destroyBlock(block, false);
		Block.popResource(level, block, new ItemStack(state.getBlock(), count));
		SeasonSnow.drop(level, block, depth);
		BROKEN.get(level).add(new Break(block, level.getGameTime()));
	}
}
