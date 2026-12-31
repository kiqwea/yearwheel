package dev.yearwheel.client.body;

import dev.yearwheel.client.ClientSeason;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.weather.WindModel;
import dev.yearwheel.weather.WindModel.Wind;
import dev.yearwheel.weather.Winds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.levelgen.Heightmap;

/** The wind pushes gliders and boats. The game moves both on the client of their player, so it happens here. */
public final class WindPush {
	private WindPush() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(WindPush::tick);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;

		if (player == null || minecraft.isPaused() || ClientSeason.calendarTicks() < 0) {
			return;
		}

		YearwheelConfig.Wind config = ClientSeason.config().wind;

		if (player.isFallFlying()) {
			push(player, config.elytra);
		} else if (player.getControlledVehicle() instanceof AbstractBoat boat && boat.isInWater() && !boat.isUnderWater()) {
			push(boat, config.boat * WindModel.onBoat(boat.getDeltaMovement().horizontalDistance()));
		}
	}

	private static void push(Entity entity, double most) {
		BlockPos pos = entity.blockPosition().above();

		// No wind in caves and under roofs.
		if (most <= 0 || entity.level().getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) > pos.getY()) {
			return;
		}

		Wind wind = Winds.at(entity.level(), pos);
		double push = most * wind.strength() * Winds.reaches(entity.level(), pos, wind, true);
		entity.setDeltaMovement(entity.getDeltaMovement().add(wind.x() * push, 0, wind.z() * push));
	}
}
