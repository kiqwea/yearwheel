package dev.yearwheel.network;

import dev.yearwheel.Yearwheel;
import io.netty.buffer.ByteBuf;
import java.util.Arrays;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Warm water that steams and windows with frost near a player. A look holds the axis from warm to cold air in its two
 * lowest bits (0 x, 1 y, 2 z) and the thickness of the frost from 1 to {@link #THICKEST} above them.
 */
public record SurfacesPayload(long[] steam, long[] frost, byte[] looks) implements CustomPacketPayload {
	public static final int THICKEST = 4;
	public static final int MOST = 255;
	public static final Type<SurfacesPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "surfaces"));
	public static final StreamCodec<ByteBuf, SurfacesPayload> CODEC = StreamCodec.of((buffer, payload) -> {
		buffer.writeByte(payload.steam.length);
		buffer.writeByte(payload.frost.length);

		for (long pos : payload.steam) {
			buffer.writeLong(pos);
		}

		for (long pos : payload.frost) {
			buffer.writeLong(pos);
		}

		buffer.writeBytes(payload.looks);
	}, buffer -> {
		long[] steam = new long[buffer.readUnsignedByte()];
		long[] frost = new long[buffer.readUnsignedByte()];
		byte[] looks = new byte[frost.length];

		for (int i = 0; i < steam.length; i++) {
			steam[i] = buffer.readLong();
		}

		for (int i = 0; i < frost.length; i++) {
			frost[i] = buffer.readLong();
		}

		buffer.readBytes(looks);
		return new SurfacesPayload(steam, frost, looks);
	});

	public static SurfacesPayload none() {
		return new SurfacesPayload(new long[0], new long[0], new byte[0]);
	}

	public boolean same(SurfacesPayload other) {
		return Arrays.equals(this.steam, other.steam) && Arrays.equals(this.frost, other.frost) && Arrays.equals(this.looks, other.looks);
	}

	@Override
	public Type<SurfacesPayload> type() {
		return TYPE;
	}
}
