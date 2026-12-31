package dev.yearwheel.nature;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.yearwheel.Yearwheel;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerBedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * What the mod has changed in a chunk, saved with the chunk. Without the mod the data is ignored and the world stays a
 * normal world.
 */
public final class ChunkRecords {
	public enum Kind {
		/** A wild plant that grows back in the warmth. */
		WILD,
		/** A village field: grows back as a young crop. */
		FIELD,
		/** A crop lost to the weather: the dry grass in its place may give one seed. */
		DEAD_CROP,
		/** Petals or a mushroom of one season. */
		TEMPORARY,
		/** A temporary plant somebody took: not placed again and not removed. */
		TAKEN
	}

	public record Plant(int pos, BlockState state, Kind kind) {
		static final Codec<Plant> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("pos").forGetter(Plant::pos),
			BlockState.CODEC.fieldOf("state").forGetter(Plant::state),
			Codec.STRING.xmap(name -> Kind.valueOf(name.toUpperCase(Locale.ROOT)), kind -> kind.name().toLowerCase(Locale.ROOT))
				.fieldOf("kind").forGetter(Plant::kind)
		).apply(i, Plant::new));
	}

	/** Ice the seasons made. {@code day} is the calendar day it froze. */
	public record Ice(int pos, int day) {
		static final Codec<Ice> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("pos").forGetter(Ice::pos),
			Codec.INT.fieldOf("day").forGetter(Ice::day)
		).apply(i, Ice::new));
	}

	public static final AttachmentType<List<Plant>> PLANTS = AttachmentRegistry.createPersistent(id("plants"), Plant.CODEC.listOf());
	public static final AttachmentType<List<Ice>> ICE = AttachmentRegistry.createPersistent(id("seasonal_ice"), Ice.CODEC.listOf());
	/** Calendar ticks when the chunk was last brought up to date. */
	public static final AttachmentType<Long> LAST_SEEN = AttachmentRegistry.createPersistent(id("last_seen"), Codec.LONG);

	/** Calendar ticks until which the chunk has had its snow from the sky. It may get it while no walk around a player comes by. */
	public static final AttachmentType<Long> SNOWED = AttachmentRegistry.createPersistent(id("snowed"), Codec.LONG);

	/** Blocks of water the heat has dried, and those that rain has put into hollows. */
	public static final AttachmentType<List<Integer>> DRIED = AttachmentRegistry.createPersistent(id("dried_water"), Codec.INT.listOf());
	public static final AttachmentType<List<Integer>> PUDDLES = AttachmentRegistry.createPersistent(id("puddles"), Codec.INT.listOf());
	/** Blocks of the roofs over the water of village fields. */
	public static final AttachmentType<List<Integer>> CANOPIES = AttachmentRegistry.createPersistent(id("water_canopies"), Codec.INT.listOf());

	private static int editing;

	private ChunkRecords() {
	}

	/** Has to be called before a world opens: what the game does not know yet when a chunk is read gets lost. */
	public static void register() {
	}

	/**
	 * Changes a plant as the mod: the records of the position stay, and no neighbour hears of it, so halves of tall
	 * plants do not break each other.
	 */
	public static void set(ServerLevel level, BlockPos pos, BlockState state) {
		set(level, pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
	}

	/** For snow and ice: the neighbours react, grass turns white under snow and water flows. */
	public static void setWeather(ServerLevel level, BlockPos pos, BlockState state) {
		set(level, pos, state, Block.UPDATE_ALL);
	}

	private static void set(ServerLevel level, BlockPos pos, BlockState state, int flags) {
		editing++;

		try {
			level.setBlock(pos, state, flags);
		} finally {
			editing--;
		}
	}

	/** Called before any block of a server chunk changes: forgets what somebody else has replaced. */
	static void beforeChange(LevelChunk chunk, BlockPos pos, BlockState old, BlockState next) {
		if (editing > 0) {
			return;
		}

		waterChanged(chunk, pos, old, next);

		if (!chunk.hasAttached(PLANTS) && !chunk.hasAttached(ICE)) {
			return;
		}

		int packed = pack(pos);

		if (old.getBlock() == next.getBlock()) {
			// Somebody has added petals of their own: the bed is theirs from now on.
			if (old.getBlock() instanceof FlowerBedBlock && old != next && plant(chunk, packed) instanceof Plant bed && bed.kind() == Kind.TEMPORARY) {
				putPlant(chunk, new Plant(packed, bed.state(), Kind.TAKEN));
			}

			return;
		}

		Ice ice = ice(chunk, packed);

		if (ice != null && SeasonIce.isIce(old) && !SeasonIce.isIce(next)) {
			removeIce(chunk, packed);
		}

		Plant plant = plant(chunk, packed);

		if (plant == null) {
			return;
		}

		if (plant.kind() == Kind.TEMPORARY) {
			if (old.getBlock() == plant.state().getBlock()) {
				putPlant(chunk, new Plant(packed, plant.state(), Kind.TAKEN));
			}
		} else if (plant.kind() != Kind.TAKEN && !next.isAir() && !next.is(Blocks.SNOW)) {
			// Something is built or planted on the spot: the old plant must not come back over it later.
			removePlant(chunk, packed);
		} else if (WildPlants.isDryGrass(old) && next.isAir()) {
			removePlant(chunk, packed);
		}
	}

	/** Somebody has scooped up a puddle, or used the place of dried water for something else. */
	private static void waterChanged(LevelChunk chunk, BlockPos pos, BlockState old, BlockState next) {
		if (chunk.hasAttached(PUDDLES) && old.is(Blocks.WATER) && old.getFluidState().isSource() && !SeasonIce.isIce(next)) {
			forget(chunk, PUDDLES, pos);
		}

		boolean flows = next.is(Blocks.WATER) && !next.getFluidState().isSource();

		if (chunk.hasAttached(DRIED) && !next.isAir() && !flows) {
			forget(chunk, DRIED, pos);
		}
	}

	public static List<Integer> waters(LevelChunk chunk, AttachmentType<List<Integer>> type) {
		return chunk.getAttachedOrElse(type, List.of());
	}

	public static boolean has(LevelChunk chunk, AttachmentType<List<Integer>> type, BlockPos pos) {
		return chunk.hasAttached(type) && waters(chunk, type).contains(pack(pos));
	}

	static void note(LevelChunk chunk, AttachmentType<List<Integer>> type, BlockPos pos) {
		if (!has(chunk, type, pos)) {
			List<Integer> list = new ArrayList<>(waters(chunk, type));
			list.add(pack(pos));
			store(chunk, type, list);
		}
	}

	/** @return whether it was there */
	static boolean forget(LevelChunk chunk, AttachmentType<List<Integer>> type, BlockPos pos) {
		if (!has(chunk, type, pos)) {
			return false;
		}

		List<Integer> list = new ArrayList<>(waters(chunk, type));
		list.remove((Integer) pack(pos));
		store(chunk, type, list);
		return true;
	}

	public static List<Plant> plants(LevelChunk chunk) {
		return chunk.getAttachedOrElse(PLANTS, List.of());
	}

	public static Plant plant(LevelChunk chunk, int packed) {
		for (Plant plant : plants(chunk)) {
			if (plant.pos() == packed) {
				return plant;
			}
		}

		return null;
	}

	/** Adds a record or replaces the one of the same position. */
	public static void putPlant(LevelChunk chunk, Plant plant) {
		List<Plant> list = new ArrayList<>(plants(chunk));
		list.removeIf(other -> other.pos() == plant.pos());
		list.add(plant);
		chunk.setAttached(PLANTS, List.copyOf(list));
	}

	public static void removePlant(LevelChunk chunk, int packed) {
		List<Plant> list = new ArrayList<>(plants(chunk));

		if (list.removeIf(plant -> plant.pos() == packed)) {
			store(chunk, PLANTS, list);
		}
	}

	public static List<Ice> ices(LevelChunk chunk) {
		return chunk.getAttachedOrElse(ICE, List.of());
	}

	public static Ice ice(LevelChunk chunk, int packed) {
		for (Ice ice : ices(chunk)) {
			if (ice.pos() == packed) {
				return ice;
			}
		}

		return null;
	}

	public static void putIce(LevelChunk chunk, Ice ice) {
		List<Ice> list = new ArrayList<>(ices(chunk));
		list.removeIf(other -> other.pos() == ice.pos());
		list.add(ice);
		chunk.setAttached(ICE, List.copyOf(list));
	}

	public static void removeIce(LevelChunk chunk, int packed) {
		List<Ice> list = new ArrayList<>(ices(chunk));

		if (list.removeIf(ice -> ice.pos() == packed)) {
			store(chunk, ICE, list);
		}
	}

	/** Position inside a chunk in one int. */
	public static int pack(BlockPos pos) {
		return pos.getY() << 8 | (pos.getZ() & 15) << 4 | pos.getX() & 15;
	}

	public static BlockPos unpack(int packed, ChunkPos chunk) {
		return new BlockPos(chunk.getMinBlockX() + (packed & 15), packed >> 8, chunk.getMinBlockZ() + (packed >> 4 & 15));
	}

	private static <T> void store(LevelChunk chunk, AttachmentType<List<T>> type, List<T> list) {
		if (list.isEmpty()) {
			chunk.removeAttached(type);
		} else {
			chunk.setAttached(type, List.copyOf(list));
		}
	}

	private static Identifier id(String name) {
		return Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, name);
	}
}
