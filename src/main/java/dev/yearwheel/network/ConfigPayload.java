package dev.yearwheel.network;

import dev.yearwheel.Yearwheel;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** The server's config as JSON, so both sides compute the same temperatures. */
public record ConfigPayload(String json) implements CustomPacketPayload {
	public static final Type<ConfigPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "config"));
	private static final int MAX_LENGTH = 262144;
	public static final StreamCodec<ByteBuf, ConfigPayload> CODEC = ByteBufCodecs.stringUtf8(MAX_LENGTH).map(ConfigPayload::new, ConfigPayload::json);

	@Override
	public Type<ConfigPayload> type() {
		return TYPE;
	}
}
