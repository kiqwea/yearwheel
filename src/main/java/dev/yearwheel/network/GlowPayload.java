package dev.yearwheel.network;

import dev.yearwheel.Yearwheel;
import io.netty.buffer.ByteBuf;
import java.util.Arrays;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** All glowing blocks near a player, with a strength from 1 to 8. */
public record GlowPayload(long[] positions, byte[] strengths) implements CustomPacketPayload {
	public static final int FULL = 8;
	public static final Type<GlowPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "glow"));
	public static final StreamCodec<ByteBuf, GlowPayload> CODEC = StreamCodec.of((buffer, payload) -> {
		buffer.writeByte(payload.positions.length);

		for (int i = 0; i < payload.positions.length; i++) {
			buffer.writeLong(payload.positions[i]);
			buffer.writeByte(payload.strengths[i]);
		}
	}, buffer -> {
		int count = buffer.readUnsignedByte();
		long[] positions = new long[count];
		byte[] strengths = new byte[count];

		for (int i = 0; i < count; i++) {
			positions[i] = buffer.readLong();
			strengths[i] = buffer.readByte();
		}

		return new GlowPayload(positions, strengths);
	});

	public boolean same(GlowPayload other) {
		return Arrays.equals(this.positions, other.positions) && Arrays.equals(this.strengths, other.strengths);
	}

	@Override
	public Type<GlowPayload> type() {
		return TYPE;
	}
}
