package dev.yearwheel.network;

import dev.yearwheel.Yearwheel;
import io.netty.buffer.ByteBuf;
import java.util.Arrays;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Smoke near a player: blocks where it can be seen and how thick it is there, and how thick at the player's head. */
public record SmokePayload(long[] points, byte[] thickness, byte head) implements CustomPacketPayload {
	public static final int MOST = 64;
	/** The thickness that stands for 1. */
	public static final int FULL = 100;
	public static final Type<SmokePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "smoke"));
	public static final StreamCodec<ByteBuf, SmokePayload> CODEC = StreamCodec.of((buffer, payload) -> {
		buffer.writeByte(payload.points.length);

		for (long pos : payload.points) {
			buffer.writeLong(pos);
		}

		buffer.writeBytes(payload.thickness);
		buffer.writeByte(payload.head);
	}, buffer -> {
		long[] points = new long[buffer.readUnsignedByte()];
		byte[] thickness = new byte[points.length];

		for (int i = 0; i < points.length; i++) {
			points[i] = buffer.readLong();
		}

		buffer.readBytes(thickness);
		return new SmokePayload(points, thickness, buffer.readByte());
	});

	public static SmokePayload none() {
		return new SmokePayload(new long[0], new byte[0], (byte) 0);
	}

	public boolean same(SmokePayload other) {
		return this.head == other.head && Arrays.equals(this.points, other.points) && Arrays.equals(this.thickness, other.thickness);
	}

	@Override
	public Type<SmokePayload> type() {
		return TYPE;
	}
}
