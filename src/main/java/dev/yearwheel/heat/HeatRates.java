package dev.yearwheel.heat;

import dev.yearwheel.config.YearwheelConfig;

/** Turns the numbers of the config into the tables of {@link HeatKernel}. */
public final class HeatRates {
	private HeatRates() {
	}

	public static HeatKernel.Rates of(YearwheelConfig.Heat config) {
		float[] exchange = new float[1 << 2 * HeatKernel.SHIFT];
		float[] loss = new float[HeatMaterial.COUNT];
		boolean[] fast = new boolean[HeatMaterial.COUNT];

		for (byte a = 0; a < HeatMaterial.COUNT; a++) {
			for (byte b = 0; b < HeatMaterial.COUNT; b++) {
				exchange[a << HeatKernel.SHIFT | b] = (float) (exchange(a, b, config) / capacity(a, b, config));
			}

			loss[a] = (float) (1 - switch (a) {
				case HeatMaterial.AIR -> config.airLoss;
				case HeatMaterial.OPEN_AIR -> config.openAirLoss;
				case HeatMaterial.WATER -> config.waterLoss;
				case HeatMaterial.POOL -> config.solidLoss / config.poolCapacity;
				default -> config.solidLoss;
			});
			fast[a] = !HeatMaterial.isAir(a) && !HeatMaterial.isSource(a) && conductivity(a, config) * 6 > 0.95;
		}

		return new HeatKernel.Rates(exchange, loss, (float) config.airDown, (float) config.lift, (float) config.liftShare, (float) config.liftLimit, fast);
	}

	/** A pool takes up and gives away much heat for every degree. Inside of it warm water mixes freely. */
	private static double capacity(byte a, byte b, YearwheelConfig.Heat config) {
		return a != HeatMaterial.POOL || HeatMaterial.isWater(b) ? 1 : Math.max(1, config.poolCapacity);
	}

	/** Share of the difference two touching cells even out in a step. */
	private static double exchange(byte a, byte b, YearwheelConfig.Heat config) {
		if (HeatMaterial.isAir(a) && HeatMaterial.isAir(b)) {
			return config.airMixing;
		}

		if (HeatMaterial.isAir(a) || HeatMaterial.isAir(b)) {
			byte solid = HeatMaterial.isAir(a) ? b : a;
			// Sources warm the air in their own way.
			return switch (solid) {
				case HeatMaterial.POOL -> config.poolToAir;
				case HeatMaterial.GLASS -> config.airToGlass;
				default -> HeatMaterial.isSource(solid) ? 0 : mean(config.airToSolid, conductivity(solid, config));
			};
		}

		if (HeatMaterial.isWater(a) && HeatMaterial.isWater(b)) {
			return config.waterMixing;
		}

		double mean = mean(conductivity(a, config), conductivity(b, config));
		return a == b || HeatMaterial.isCopper(a) && HeatMaterial.isCopper(b) || HeatMaterial.isSource(a) || HeatMaterial.isSource(b) ? mean : mean * config.contact;
	}

	private static double mean(double a, double b) {
		return a + b == 0 ? 0 : 2 * a * b / (a + b);
	}

	private static double conductivity(byte material, YearwheelConfig.Heat config) {
		return switch (material) {
			case HeatMaterial.WATER, HeatMaterial.POOL -> config.water;
			case HeatMaterial.COPPER -> config.copper;
			case HeatMaterial.EXPOSED_COPPER -> config.exposedCopper;
			case HeatMaterial.WEATHERED_COPPER -> config.weatheredCopper;
			case HeatMaterial.OXIDIZED_COPPER -> config.oxidizedCopper;
			case HeatMaterial.METAL -> config.metal;
			case HeatMaterial.STONE -> config.stone;
			case HeatMaterial.EARTH -> config.earth;
			case HeatMaterial.WOOD -> config.wood;
			case HeatMaterial.INSULATOR -> config.insulator;
			case HeatMaterial.GLASS -> config.glass;
			default -> source(config, material).toSolid;
		};
	}

	static YearwheelConfig.HeatSource source(YearwheelConfig.Heat config, byte material) {
		return switch (material) {
			case HeatMaterial.LAVA -> config.lava;
			case HeatMaterial.FIRE -> config.fire;
			case HeatMaterial.CAMPFIRE -> config.campfire;
			case HeatMaterial.FURNACE -> config.furnace;
			case HeatMaterial.MAGMA -> config.magma;
			case HeatMaterial.SPRING -> config.spring;
			case HeatMaterial.PORTAL -> config.portal;
			case HeatMaterial.ICE -> config.ice;
			case HeatMaterial.PACKED_ICE -> config.packedIce;
			case HeatMaterial.BLUE_ICE -> config.blueIce;
			default -> throw new IllegalArgumentException("not a source: " + material);
		};
	}
}
