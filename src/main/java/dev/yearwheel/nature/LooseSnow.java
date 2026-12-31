package dev.yearwheel.nature;

import dev.yearwheel.SidedSeason;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.body.Clothes;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.config.YearwheelConfig;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Snow a blizzard has just brought is loose for about a day: players sink into it and walk slower, less so in leather
 * boots. It is ordinary snow, only its shape for players is lower, and both sides work that out from the date of the
 * blizzard. Never deeper than a few layers, so nobody gets stuck in it as in powder snow.
 */
public final class LooseSnow {
	private static final Identifier SLOW = Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "loose_snow");
	private static final int CHECK_TICKS = 5;
	private static final VoxelShape[] SHAPES = Block.boxes(8, height -> Block.column(16.0, 0.0, height * 2));

	private LooseSnow() {
	}

	public static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			for (ServerPlayer player : level.players()) {
				if ((level.getGameTime() + player.getId()) % CHECK_TICKS == 0) {
					slow(player);
				}
			}
		});
	}

	/** Whether the snow in a cell is fresh: out in the open, in freezing weather, not long after a blizzard. */
	public static boolean at(Level level, BlockPos pos) {
		long since = SidedSeason.sinceStorm(level);

		if (since < 0 || since >= SidedSeason.config(level).snow.looseDays * CalendarMath.DAY_TICKS
			|| level.dimension() == Level.NETHER || level.dimension() == Level.END) {
			return false;
		}

		// Snow does not count as cover, so the lowest layer of a drift is under the open sky as well.
		return level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) <= pos.getY()
			&& WorldClimate.dailyMean(level, pos, SidedSeason.ticks(level), SidedSeason.config(level)) < SidedSeason.config(level).snow.snowBelow;
	}

	/** What a cell of snow is to the feet of a player; null for the usual shape. */
	public static @Nullable VoxelShape shape(Level level, BlockPos pos, BlockState state, Player player) {
		if (player.isSpectator() || !at(level, pos)) {
			return null;
		}

		int here = state.getValue(SnowLayerBlock.LAYERS);
		BlockState above = here == 8 ? level.getBlockState(pos.above()) : state;
		int top = here == 8 && above.is(Blocks.SNOW) ? 8 + above.getValue(SnowLayerBlock.LAYERS) : here;
		// One layer is always given away: that is how vanilla snow works.
		return SHAPES[Math.clamp(top - 1 - sinks(player, SidedSeason.config(level)), 0, here - 1)];
	}

	private static int sinks(Player player, YearwheelConfig config) {
		return boots(player, config) ? config.snow.looseSinkBoots : config.snow.looseSink;
	}

	private static boolean boots(Player player, YearwheelConfig config) {
		return Clothes.leather(player.getItemBySlot(EquipmentSlot.FEET), EquipmentSlot.FEET);
	}

	private static void slow(ServerPlayer player) {
		AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);

		if (speed == null) {
			return;
		}

		YearwheelConfig config = Yearwheel.config();
		BlockPos feet = player.blockPosition();
		BlockState state = player.level().getBlockState(feet);
		boolean deep = !player.isSpectator() && !player.getAbilities().flying && !player.isPassenger() && state.is(Blocks.SNOW)
			&& state.getValue(SnowLayerBlock.LAYERS) > 2 && at(player.level(), feet);
		double slow = deep ? boots(player, config) ? config.snow.looseSlowBoots : config.snow.looseSlow : 0;
		AttributeModifier current = speed.getModifier(SLOW);

		if (slow == 0) {
			if (current != null) {
				speed.removeModifier(SLOW);
			}
		} else if (current == null || current.amount() != -slow) {
			speed.addOrUpdateTransientModifier(new AttributeModifier(SLOW, -slow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}
}
