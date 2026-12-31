package dev.yearwheel.network;

import dev.yearwheel.Yearwheel;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * What the player's own screen and movement need.
 *
 * @param air    temperature of the air around the body
 * @param warmth body warmth from -100 to 100
 * @param lift   upward speed per tick the air below gives elytra, negative over ice
 */
public record BodyPayload(float air, long warmth, boolean wet, float lift) implements CustomPacketPayload {
	public static final Type<BodyPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "body"));
	public static final StreamCodec<FriendlyByteBuf, BodyPayload> CODEC = StreamCodec.of(
		(buf, payload) -> {
			buf.writeFloat(payload.air);
			buf.writeVarLong(payload.warmth);
			buf.writeBoolean(payload.wet);
			buf.writeFloat(payload.lift);
		},
		buf -> new BodyPayload(buf.readFloat(), buf.readVarLong(), buf.readBoolean(), buf.readFloat()));

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
