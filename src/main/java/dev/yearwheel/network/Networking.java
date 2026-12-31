package dev.yearwheel.network;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.config.ConfigIO;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

public final class Networking {
	private Networking() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(ConfigPayload.TYPE, ConfigPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(CalendarPayload.TYPE, CalendarPayload.CODEC);

		PayloadTypeRegistry.clientboundPlay().register(HeatViewPayload.TYPE, HeatViewPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(GlowPayload.TYPE, GlowPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(SurfacesPayload.TYPE, SurfacesPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(SmokePayload.TYPE, SmokePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(BodyPayload.TYPE, BodyPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(BreathPayload.TYPE, BreathPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(WarmGroundPayload.TYPE, WarmGroundPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(HeatRequestPayload.TYPE, HeatRequestPayload.CODEC);

		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			if (ServerPlayNetworking.canSend(handler.player, ConfigPayload.TYPE)) {
				ServerPlayNetworking.send(handler.player, new ConfigPayload(ConfigIO.toJson(Yearwheel.config())));
				SeasonService.sendTo(handler.player);
			}
		});
	}
}
