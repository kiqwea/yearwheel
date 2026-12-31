package dev.yearwheel.network;

import dev.yearwheel.Yearwheel;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Where the server's calendar stands, when the last storm was, see {@code SeasonService.lastStorm}, and what tells its wind from that of other worlds. */
public record CalendarPayload(long calendarTicks, long lastStorm, int windSalt) implements CustomPacketPayload {
	public static final Type<CalendarPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "calendar"));
	public static final StreamCodec<ByteBuf, CalendarPayload> CODEC = StreamCodec.composite(
		ByteBufCodecs.VAR_LONG, CalendarPayload::calendarTicks, ByteBufCodecs.VAR_LONG, CalendarPayload::lastStorm,
		ByteBufCodecs.VAR_INT, CalendarPayload::windSalt, CalendarPayload::new);

	@Override
	public Type<CalendarPayload> type() {
		return TYPE;
	}
}
