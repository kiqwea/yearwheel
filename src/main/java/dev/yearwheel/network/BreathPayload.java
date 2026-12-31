package dev.yearwheel.network;

import dev.yearwheel.Yearwheel;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Entities near a player that breathe out into cold air at this moment, and how thick that is, from 1 to {@link #THICKEST}. */
public record BreathPayload(int[] entities, byte[] thickness) implements CustomPacketPayload {
	public static final int THICKEST = 4;
	public static final int MOST = 32;
	public static final Type<BreathPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "breath"));
	public static final StreamCodec<FriendlyByteBuf, BreathPayload> CODEC = StreamCodec.of((buffer, payload) -> {
		buffer.writeByte(payload.entities.length);

		for (int i = 0; i < payload.entities.length; i++) {
			buffer.writeVarInt(payload.entities[i]);
			buffer.writeByte(payload.thickness[i]);
		}
	}, buffer -> {
		int count = buffer.readUnsignedByte();
		int[] entities = new int[count];
		byte[] thickness = new byte[count];

		for (int i = 0; i < count; i++) {
			entities[i] = buffer.readVarInt();
			thickness[i] = buffer.readByte();
		}

		return new BreathPayload(entities, thickness);
	});

	@Override
	public Type<BreathPayload> type() {
		return TYPE;
	}
}
