package dev.yearwheel.network;

import dev.yearwheel.Yearwheel;
import io.netty.buffer.ByteBuf;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/** Heat of the sources in a box around a player, in tenths of a degree. The client adds the background itself. */
public record HeatViewPayload(BlockPos corner, short[] tenths) implements CustomPacketPayload {
	public static final int RADIUS = 7;
	public static final int HEIGHT = 6;
	private static final int SIDE = RADIUS * 2 + 1;
	public static final int SIZE = SIDE * SIDE * (HEIGHT * 2 + 1);

	public static final Type<HeatViewPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "heat_view"));
	public static final StreamCodec<ByteBuf, HeatViewPayload> CODEC = StreamCodec.of((buffer, payload) -> {
		buffer.writeLong(payload.corner.asLong());

		for (short value : payload.tenths) {
			buffer.writeShort(value);
		}
	}, buffer -> {
		BlockPos corner = BlockPos.of(buffer.readLong());
		short[] tenths = new short[SIZE];

		for (int i = 0; i < SIZE; i++) {
			tenths[i] = buffer.readShort();
		}

		return new HeatViewPayload(corner, tenths);
	});

	public static void position(BlockPos corner, int index, BlockPos.MutableBlockPos result) {
		result.set(corner.getX() + index % SIDE, corner.getY() + index / (SIDE * SIDE), corner.getZ() + index / SIDE % SIDE);
	}

	/** Index of a block, negative outside of the box. */
	public int index(BlockPos pos) {
		int x = pos.getX() - this.corner.getX();
		int y = pos.getY() - this.corner.getY();
		int z = pos.getZ() - this.corner.getZ();
		return x < 0 || y < 0 || z < 0 || x >= SIDE || z >= SIDE || y > HEIGHT * 2 ? -1 : (y * SIDE + z) * SIDE + x;
	}

	public boolean same(@Nullable HeatViewPayload other) {
		return other != null && this.corner.equals(other.corner) && Arrays.equals(this.tenths, other.tenths);
	}

	@Override
	public Type<HeatViewPayload> type() {
		return TYPE;
	}
}
