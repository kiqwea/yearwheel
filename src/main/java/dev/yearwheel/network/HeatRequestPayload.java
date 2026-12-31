package dev.yearwheel.network;

import dev.yearwheel.Yearwheel;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** A player starts or stops looking at temperatures. */
public record HeatRequestPayload(boolean on) implements CustomPacketPayload {
	public static final Type<HeatRequestPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "heat_request"));
	public static final StreamCodec<ByteBuf, HeatRequestPayload> CODEC = ByteBufCodecs.BOOL.map(HeatRequestPayload::new, HeatRequestPayload::on);

	@Override
	public Type<HeatRequestPayload> type() {
		return TYPE;
	}
}
