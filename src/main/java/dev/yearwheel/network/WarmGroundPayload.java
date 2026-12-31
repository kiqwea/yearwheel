package dev.yearwheel.network;

import dev.yearwheel.Yearwheel;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** How much warmer than the background the ground of a chunk is, 16x16 columns in degrees. */
public record WarmGroundPayload(int x, int z, byte[] warmth) implements CustomPacketPayload {
	/** A chunk without any warm ground. Compare with {@code ==} or by content, never change it. */
	public static final byte[] COLD = new byte[256];
	public static final Type<WarmGroundPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "warm_ground"));
	public static final StreamCodec<ByteBuf, WarmGroundPayload> CODEC = StreamCodec.of((buffer, payload) -> {
		buffer.writeInt(payload.x);
		buffer.writeInt(payload.z);
		buffer.writeBytes(payload.warmth);
	}, buffer -> {
		int x = buffer.readInt();
		int z = buffer.readInt();
		byte[] warmth = new byte[256];
		buffer.readBytes(warmth);
		return new WarmGroundPayload(x, z, warmth);
	});

	@Override
	public Type<WarmGroundPayload> type() {
		return TYPE;
	}
}
