package dev.yearwheel.mobs;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.yearwheel.Yearwheel;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** The wild herds of a world, by region of 4x4 chunks and species, and the village fires by the position of the bell. */
public final class HerdData extends SavedData {
	/**
	 * @param year   calendar year index of the winter these numbers are about
	 * @param size   adults before the winter took any
	 * @param deaths how many the cold has taken
	 * @param born   calendar ticks of the last litter in spring
	 */
	public record Herd(long year, int size, int deaths, long born) {
		static final Codec<Herd> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("year").forGetter(Herd::year),
			Codec.INT.fieldOf("size").forGetter(Herd::size),
			Codec.INT.fieldOf("deaths").forGetter(Herd::deaths),
			Codec.LONG.fieldOf("born").forGetter(Herd::born)
		).apply(i, Herd::new));
	}

	/**
	 * @param fire  packed position of the campfire, 0 while there is none
	 * @param given calendar year index in which a player took it away
	 */
	public record Village(long fire, long given) {
		static final Codec<Village> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("fire").forGetter(Village::fire),
			Codec.LONG.fieldOf("given").forGetter(Village::given)
		).apply(i, Village::new));
	}

	private static final Codec<HerdData> CODEC = RecordCodecBuilder.create(i -> i.group(
		Codec.unboundedMap(Codec.STRING, Herd.CODEC).fieldOf("herds").forGetter(data -> data.herds),
		Codec.unboundedMap(Codec.STRING, Village.CODEC).fieldOf("villages").forGetter(data -> data.villages)
	).apply(i, HerdData::new));

	public static final SavedDataType<HerdData> TYPE = new SavedDataType<>(
		Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "herds"), HerdData::new, CODEC, null);

	public final Map<String, Herd> herds;
	public final Map<String, Village> villages;

	private HerdData() {
		this(Map.of(), Map.of());
	}

	private HerdData(Map<String, Herd> herds, Map<String, Village> villages) {
		this.herds = new HashMap<>(herds);
		this.villages = new HashMap<>(villages);
	}
}
