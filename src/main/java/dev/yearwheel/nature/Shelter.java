package dev.yearwheel.nature;

import com.mojang.serialization.Codec;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.heat.HeatLevel;
import it.unimi.dsi.fastutil.ints.Int2ByteOpenHashMap;
import java.util.stream.LongStream;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Remembers which crops stand in the warmth. Heat exists only near players and is not saved, so without this a
 * greenhouse would freeze as soon as its owner walks away.
 */
public final class Shelter {
	/** Planted near a player before the heat has settled: nobody knows yet, so it does not die for now. */
	private static final byte UNKNOWN = 0;
	private static final byte NONE = -1;
	/** The marks are rounded: small changes of the heat are not worth saving the chunk again. */
	private static final double WORTH_SAVING = 3;

	private static final Codec<Int2ByteOpenHashMap> CODEC = Codec.LONG_STREAM.xmap(Shelter::unpack, Shelter::pack);
	/** Position in the chunk to the degrees sources give there. */
	private static final AttachmentType<Int2ByteOpenHashMap> MARKS = AttachmentRegistry.createPersistent(
		Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "sheltered"), CODEC);

	private Shelter() {
	}

	/** Loads the class, so the data of chunks is known before the first one is read. */
	public static void register() {
	}

	/** What a crop can count on: the degrees sources give it, and whether it may die of what it feels. */
	public record Warmth(double offset, boolean mayDie) {
	}

	/** A regular look at a crop: trusts the heat field where it has settled, and the mark where it has not. */
	public static Warmth check(ServerLevel level, BlockPos pos, YearwheelConfig config) {
		LevelChunk chunk = level.getChunkAt(pos);
		double offset = HeatField.offset(level, pos);

		if (HeatField.settled(level, pos)) {
			mark(chunk, pos, offset >= config.heat.shelterAbove ? round(offset) : NONE);
			return new Warmth(offset, true);
		}

		byte mark = get(chunk, pos);
		return mark == NONE ? new Warmth(offset, true) : new Warmth(Math.max(offset, mark), false);
	}

	/** Whether a crop is known to stand in the warmth. A plant nobody has checked yet does not count. */
	public static boolean sheltered(LevelChunk chunk, BlockPos pos) {
		return get(chunk, pos) > UNKNOWN;
	}

	/** Called before any block of a server chunk changes. */
	static void beforeChange(ServerLevel level, LevelChunk chunk, BlockPos pos, BlockState old, BlockState next) {
		boolean planted = CropRules.isCrop(next);

		if (!planted) {
			if (chunk.hasAttached(MARKS)) {
				mark(chunk, pos, NONE);
			}

			return;
		}

		if (CropRules.isCrop(old)) {
			return;
		}

		YearwheelConfig config = Yearwheel.config();
		HeatLevel heat = HeatField.of(level);
		double offset = HeatField.offset(level, pos);

		// Right away: the player may harvest, sow and leave before the plant gets its first look.
		if (offset >= config.heat.shelterAbove) {
			mark(chunk, pos, round(offset));
		} else {
			mark(chunk, pos, heat != null && heat.covered(SectionPos.asLong(pos)) && !heat.settled(pos) ? UNKNOWN : NONE);
		}
	}

	private static byte get(LevelChunk chunk, BlockPos pos) {
		Int2ByteOpenHashMap marks = chunk.getAttached(MARKS);
		return marks == null ? NONE : marks.getOrDefault(ChunkRecords.pack(pos), NONE);
	}

	private static void mark(LevelChunk chunk, BlockPos pos, byte value) {
		byte old = get(chunk, pos);

		if (old == value || old > UNKNOWN && value > UNKNOWN && Math.abs(old - value) < WORTH_SAVING) {
			return;
		}

		Int2ByteOpenHashMap marks = chunk.hasAttached(MARKS) ? new Int2ByteOpenHashMap(chunk.getAttached(MARKS)) : new Int2ByteOpenHashMap();

		if (value == NONE) {
			marks.remove(ChunkRecords.pack(pos));
		} else {
			marks.put(ChunkRecords.pack(pos), value);
		}

		if (marks.isEmpty()) {
			chunk.removeAttached(MARKS);
		} else {
			chunk.setAttached(MARKS, marks);
		}
	}

	private static byte round(double offset) {
		return (byte) Math.clamp(Math.round(offset), 1, Byte.MAX_VALUE);
	}

	private static LongStream pack(Int2ByteOpenHashMap marks) {
		return marks.int2ByteEntrySet().stream().mapToLong(entry -> (long) entry.getIntKey() << 8 | entry.getByteValue() & 255);
	}

	private static Int2ByteOpenHashMap unpack(LongStream stream) {
		Int2ByteOpenHashMap marks = new Int2ByteOpenHashMap();
		stream.forEach(packed -> marks.put((int) (packed >> 8), (byte) packed));
		return marks;
	}
}
