package dev.yearwheel.nature;

import dev.yearwheel.Yearwheel;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

public final class ModTags {
	public static final TagKey<Block> WILD_GRASS = tag("wild_grass");
	public static final TagKey<Block> FROST_FLOWERS = tag("frost_flowers");
	/** Crops that die of frost, on top of {@code minecraft:crops}. */
	public static final TagKey<Block> FROST_TENDER = tag("frost_tender");
	public static final TagKey<Block> WINTER_DORMANT = tag("winter_dormant");

	/** Gives way under deep snow where nothing strong is near. */
	public static final TagKey<Block> WEAK_ROOF = tag("weak_roof");

	/** The bottom of a puddle, and what lets water through although it is a whole block. */
	public static final TagKey<Block> HOLDS_WATER = tag("holds_water");
	public static final TagKey<Block> LEAKS = tag("leaks");
	/** Fire runs through these in a drought. */
	public static final TagKey<Block> TINDER = tag("tinder");

	private ModTags() {
	}

	private static TagKey<Block> tag(String name) {
		return TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, name));
	}
}
