package dev.yearwheel.heat;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.climate.WorldClimate;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.ToDoubleFunction;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

/** Warmth of nearby sources on top of the background temperature: the way in for everybody else. */
public final class HeatField {
	private static final Map<ServerLevel, HeatLevel> LEVELS = new IdentityHashMap<>();
	private static final int BURN_TICKS = 10;
	private static volatile ToDoubleFunction<BlockPos> client = pos -> 0;

	private HeatField() {
	}

	public static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			HeatLevel heat = of(level);

			if (heat != null) {
				heat.tick();
				burn(level, heat);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LEVELS.clear();
			ClosedAir.forgetAll();
		});
		CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> {
			if (!client) {
				BlockHeat.forget();
			}
		});
	}

	/** Walking on glowing stone hurts like walking on magma. Sneaking and frost walker help the same way. */
	private static void burn(ServerLevel level, HeatLevel heat) {
		double damage = Yearwheel.config().heat.burnDamage;

		if (damage <= 0) {
			return;
		}

		for (ServerPlayer player : level.players()) {
			if ((level.getGameTime() + player.getId()) % BURN_TICKS == 0 && player.onGround() && !player.isSteppingCarefully() && heat.burns(player.getOnPos())) {
				player.hurt(level.damageSources().hotFloor(), (float) (damage * BURN_TICKS / 20));
			}
		}
	}

	/** What the client has been told about the warmth around its player. */
	public static void setClient(ToDoubleFunction<BlockPos> offset) {
		client = offset;
	}

	/** The heat of a world, null where the mod computes none. */
	public static @Nullable HeatLevel of(ServerLevel level) {
		if (!Yearwheel.config().heat.enabled || level.dimension() == Level.NETHER || level.dimension() == Level.END) {
			return null;
		}

		return LEVELS.computeIfAbsent(level, key -> new HeatLevel(level, Yearwheel.config().heat,
			pos -> WorldClimate.ambient(level, pos, SeasonService.ticks(level.getServer()), Yearwheel.config()).total()));
	}

	/** Degrees the sources add at a block. A client only knows the ground near its player. */
	public static double offset(Level level, BlockPos pos) {
		if (level instanceof ServerLevel server) {
			HeatLevel heat = of(server);
			return heat == null ? 0 : heat.offset(pos);
		}

		return client.applyAsDouble(pos);
	}

	/** Whether the heat at a block has had the time to form. Without heat there is nothing to wait for. */
	public static boolean settled(ServerLevel level, BlockPos pos) {
		HeatLevel heat = of(level);
		return heat == null || heat.settled(pos);
	}

	/** What a block is made of, one of {@link HeatMaterial}. */
	public static byte material(BlockState state) {
		return BlockHeat.material(BlockHeat.code(state));
	}

	/** Called before any block of a server chunk changes. */
	public static void beforeChange(ServerLevel level, LevelChunk chunk, BlockPos pos, BlockState old, BlockState state) {
		HeatLevel heat = LEVELS.get(level);

		if (BlockHeat.code(old) != BlockHeat.code(state)) {
			ClosedAir.forget(level);
		}

		if (heat != null) {
			heat.blockChanged(chunk, pos, old, state);
		}
	}
}
