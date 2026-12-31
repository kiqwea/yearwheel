package dev.yearwheel.heat;

/** What a cell is made of, as far as heat cares. The order matters: air first, sources last. */
public final class HeatMaterial {
	public static final byte AIR = 0;
	/** Air under the open sky. */
	public static final byte OPEN_AIR = 1;
	public static final byte WATER = 2;
	/** A pool small enough to be warmed up, which then stays warm for long. */
	public static final byte POOL = 3;
	public static final byte COPPER = 4;
	public static final byte EXPOSED_COPPER = 5;
	public static final byte WEATHERED_COPPER = 6;
	public static final byte OXIDIZED_COPPER = 7;
	public static final byte METAL = 8;
	public static final byte STONE = 9;
	public static final byte EARTH = 10;
	public static final byte WOOD = 11;
	public static final byte INSULATOR = 12;
	public static final byte GLASS = 13;

	public static final byte FIRST_SOURCE = 14;
	public static final byte LAVA = 14;
	public static final byte FIRE = 15;
	public static final byte CAMPFIRE = 16;
	public static final byte FURNACE = 17;
	public static final byte MAGMA = 18;
	/** Water of a hot spring: right above magma or next to it. */
	public static final byte SPRING = 19;
	public static final byte ICE = 20;
	public static final byte PACKED_ICE = 21;
	public static final byte BLUE_ICE = 22;
	/** The open door to another, hotter world. */
	public static final byte PORTAL = 23;
	public static final int COUNT = 24;

	private HeatMaterial() {
	}

	public static boolean isAir(byte material) {
		return material <= OPEN_AIR;
	}

	public static boolean isCopper(byte material) {
		return material >= COPPER && material <= OXIDIZED_COPPER;
	}

	public static boolean isWater(byte material) {
		return material == WATER || material == POOL || material == SPRING;
	}

	public static boolean isSource(byte material) {
		return material >= FIRST_SOURCE;
	}
}
