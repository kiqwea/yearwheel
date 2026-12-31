package dev.yearwheel.client.heat;

import dev.yearwheel.client.season.SeasonalLook;
import dev.yearwheel.network.WarmGroundPayload;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

/** Ground the server has called warm. Chunk builder threads read it, so the arrays are never changed. */
public final class WarmGround {
	private static final Map<Long, byte[]> CHUNKS = new ConcurrentHashMap<>();

	private WarmGround() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(WarmGroundPayload.TYPE, (payload, context) -> {
			ChunkPos pos = new ChunkPos(payload.x(), payload.z());
			CHUNKS.put(pos.pack(), payload.warmth());
			SeasonalLook.redraw(pos);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> CHUNKS.clear());
		ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((client, level) -> CHUNKS.clear());
	}

	/** Degrees above the background at the ground of a column. */
	public static int at(BlockPos pos) {
		byte[] warmth = CHUNKS.isEmpty() ? null : CHUNKS.get(ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4));
		return warmth == null ? 0 : warmth[(pos.getZ() & 15) << 4 | pos.getX() & 15];
	}
}
