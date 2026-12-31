package dev.yearwheel.config;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every tunable number of the mod, stored in {@code config/yearwheel.json}. Curves are lists of {@code [x, y]} points.
 * Field initialisers are the defaults: a key missing from the file keeps them.
 */
public final class YearwheelConfig {
	/** Of this file, so that a newer mod can tell which defaults an older one has written into it. */
	public int version = 2;
	public Calendar calendar = new Calendar();
	public DayLength dayLength = new DayLength();
	public Climate climate = new Climate();
	public Visuals visuals = new Visuals();
	public Weather weather = new Weather();
	public Wind wind = new Wind();
	public Snow snow = new Snow();
	public Sand sand = new Sand();
	public Water water = new Water();
	public Ice ice = new Ice();
	public Plants plants = new Plants();
	public Heat heat = new Heat();
	public Body body = new Body();
	public Hud hud = new Hud();
	public Mobs mobs = new Mobs();
	public Roofs roofs = new Roofs();

	public static final class Calendar {
		public int seasonLengthDays = 12;
		/** A new world starts on a random day of the year. */
		public boolean randomStart = true;
		/**
		 * Season (0 spring, 1 summer, 2 autumn, 3 winter) and day in it for a world the mod is added to later, and for new
		 * worlds without {@code randomStart}.
		 */
		public int startSeason = 0;
		public int startDay = 4;
	}

	public static final class DayLength {
		public boolean enabled = true;
		/** Real minutes of daylight out of the 20 minute day. Spring and autumn equinox fall in the middle. */
		public double midsummerDayMinutes = 13;
		public double midwinterDayMinutes = 7;
	}

	public static final class Climate {
		/** Vanilla biome temperature to the base temperature in degrees Celsius. */
		public List<double[]> biomeBase = List.of(
			point(0.0, -8), point(0.25, 6), point(0.5, 9), point(0.7, 12), point(0.8, 14), point(0.95, 26), point(2.0, 30));

		/** Position in the year, in seasons from the start of spring, to the seasonal offset. Wraps around at 4. */
		public List<double[]> seasonOffset = List.of(
			point(0.0, -15), point(0.25, -5), point(0.5, 0), point(1.0, 8), point(1.5, 14), point(2.0, 9),
			point(2.5, -1), point(3.0, -14), point(3.5, -20));

		public double defaultSeasonality = 1.0;
		public double defaultDailyAmplitude = 4;
		/** Day clock ticks of the warmest and coldest moment: afternoon and just before dawn. */
		public int warmestTick = 8000;
		public int coldestTick = 22000;

		public double seaLevelLimit = 80;
		public double degreesPerBlockUp = 0.08;

		public double rain = -3;
		public double blizzard = -8;

		/** Natural blocks above a point where the season starts and stops to fade. */
		public int undergroundFadeStart = 3;
		public int undergroundFadeEnd = 10;
		public double caveTemperature = 12;
		/** Below {@code deepStartY} caves warm up linearly, reaching {@code deepTemperature} at {@code deepEndY}. */
		public int deepStartY = -40;
		public int deepEndY = -64;
		public double deepTemperature = 20;

		/** Temperatures of the lands of the Nether by biome id, and of those that are not listed. */
		public Map<String, Double> netherBiomes = defaultNether();
		public double netherElsewhere = 38;
		/** Steps through the air to the nearest lava to the degrees it adds in the Nether. */
		public List<double[]> netherLava = List.of(point(1, 30), point(2, 22), point(3, 14), point(4, 7), point(5, 3), point(6, 0));
		public double endTemperature = 5;

		/** Biome id or {@code #tag} to overrides. Entries apply in order, so later ones win; ids after tags. */
		public Map<String, BiomeOverride> biomes = defaultBiomes();
	}

	/**
	 * Look and sound of the seasons. Positions are in seasons from the start of spring: 1.5 is midsummer, 3.5 midwinter.
	 */
	public static final class Visuals {
		/** The picture changes in steps of this many calendar ticks and chunks are redrawn at this pace. */
		public int stepTicks = 12000;
		public int redrawSectionsPerTick = 12;

		/** Base temperature of a biome whose trees follow the calendar exactly; colder ones are ahead in autumn. */
		public double referenceBase = 14;
		public double seasonShiftPerDegree = 0.03;
		public double maxSeasonShift = 0.5;
		/** How far a single tree can be ahead or behind, in seasons. */
		public double treeShift = 0.12;
		/** Base temperature of a biome to how much of an autumn it has: savannas and deserts have none. */
		public List<double[]> autumnByBase = List.of(point(20, 1), point(26, 0));

		/** Position to the share of fallen leaves. */
		public List<double[]> bareness = List.of(point(0.2, 1), point(0.5, 0), point(2.6, 0), point(2.95, 1));
		public List<double[]> leafFall = List.of(point(2.05, 0), point(2.5, 1), point(2.85, 1), point(3.05, 0));
		/** Falling leaf particles at the peak compared with the vanilla amount. */
		public double leafFallParticles = 12;

		public boolean placeLeafLitter = true;
		public int leafLitterRadiusChunks = 6;
		/** Share of the ground under trees that can get litter, and how much of it has litter over the year. */
		public double leafLitterCoverage = 0.6;
		public List<double[]> leafLitter = List.of(point(2.2, 0), point(2.9, 1), point(3.4, 1), point(3.9, 0));

		/** Leaf colors by position in the year. Species without an entry use {@code oak}. */
		public Map<String, List<ColorPoint>> leafColors = defaultLeafColors();
		/** Grass colors by average temperature of the place. */
		public List<ColorPoint> grassColors = List.of(
			color(-8, "#bfa97f", 0.9), color(0, "#b59457", 0.88), color(4, "#bd9c50", 0.75), color(9, "#c4a94e", 0.5),
			color(14.5, "#c4a94e", 0), color(24.5, "#c9b85a", 0), color(28, "#d9c469", 0.65), color(33, "#f2d27c", 0.95));
		/** Grass near a source of heat is colored as if it were this warm at most. */
		public double greenestGrass = 18;
		/** Grass of the savanna by position: yellow in the dry summer, green after the rains of autumn and winter. */
		public List<ColorPoint> savannaGrassColors = List.of(
			color(0.2, "#8db24a", 0.5), color(0.9, "#c2a550", 0.6), color(1.6, "#c9a552", 0.85), color(2.3, "#c2a550", 0.6), color(3.0, "#8db24a", 0.5));
		/** Plants of biomes colder than this are used to the cold: their grass counts the missing degrees as warmth. */
		public double coldAdaptedBelow = 4;
		/** Biomes warmer than this do not scorch: their grass is dry or evergreen by nature. */
		public double scorchBelowBase = 20;
		/** Average temperature to the share of white on spruce crowns under the open sky. */
		public List<double[]> spruceFrost = List.of(point(-10, 0.6), point(-2, 0.4), point(3, 0));

		/** Breath shows in air colder than this, once in so many seconds. */
		public double breathBelow = 5;
		public double breathSeconds = 3;

		public Atmosphere atmosphere = new Atmosphere();
		public Sounds sounds = new Sounds();
	}

	public static final class Atmosphere {
		public boolean enabled = true;
		/** Average temperature to the strength of the pale winter sky and the clear summer sky. */
		public List<double[]> winterSky = List.of(point(-4, 1), point(8, 0));
		public List<double[]> summerSky = List.of(point(18, 0), point(27, 1));
		/** Position to the strength of the grey autumn sky and of the two mists. */
		public List<double[]> autumnSky = List.of(point(2.1, 0), point(2.5, 1), point(2.9, 1), point(3.1, 0));
		public List<double[]> springMist = List.of(point(0.1, 0), point(0.3, 1), point(0.7, 1), point(1.0, 0));
		public List<double[]> autumnMist = List.of(point(2.1, 0), point(2.4, 1), point(2.85, 1), point(3.1, 0));
		/** Day clock tick to the strength of the morning mist of spring. */
		public List<double[]> morning = List.of(point(0, 1), point(1500, 1), point(4000, 0), point(20000, 0), point(22500, 1));
		/** Autumn mist thins out over the day, but does not disappear before noon. */
		public List<double[]> lowMistByDay = List.of(point(0, 1), point(3000, 1), point(7000, 0.35), point(10000, 0.4), point(13000, 1));
		/** Autumn mist fills valleys: height to its strength. */
		public List<double[]> lowMistByHeight = List.of(point(70, 1), point(95, 0));
		public double springMistDistance = 150;
		public double autumnMistDistance = 130;
		public double winterHazeDistance = 420;
		public double heatHazeDistance = 600;
		public String winterSkyColor = "#b4c4d6";
		public String winterFogColor = "#d5dde6";
		public String summerSkyColor = "#4f93f7";
		public String heatFogColor = "#e6e2cf";
		public String autumnSkyColor = "#9fb0c4";
		public String autumnFogColor = "#c9c6bd";
		public String springFogColor = "#dbe6e8";
		public String sandstormColor = "#d08a45";
		/** Moonlight over frozen ground. */
		public String coldNightLight = "#6a9cff";
		/** Chance for a firefly per checked block on a summer night. */
		public double fireflies = 0.012;
	}

	/** Chances per tick for quiet sounds around a player under the open sky. */
	public static final class Sounds {
		public boolean enabled = true;
		public double springBirds = 0.006;
		public double summerInsects = 0.006;
		public double summerNightInsects = 0.01;
		public double autumnWind = 0.004;
		public double winterWind = 0.0035;
		/** Loudness of animals, blocks and ambience while snow lies around. */
		public double snowVolume = 0.6;
	}

	/** Durations are in game days of 24000 ticks. */
	public static final class Weather {
		public boolean enabled = true;
		public SeasonWeather spring = new SeasonWeather(0.3, 1.5, 0.15, 0.4, 0.15);
		public SeasonWeather summer = new SeasonWeather(2, 4, 0.1, 0.25, 0.5);
		public SeasonWeather autumn = new SeasonWeather(0.5, 2, 0.4, 1, 0.05);
		public SeasonWeather winter = new SeasonWeather(0.5, 2, 0.3, 0.7, 0.3);
		/** Summer storms are this many times likelier when the rain starts in the afternoon or evening. */
		public double summerEveningStorm = 1.4;
		/** Share of the rains of autumn and winter that reach deserts, badlands and savannas; vanilla never rains there. */
		public double dryLandRain = 0.45;
		/** Chance for a summer without rain, the degrees it is hotter, and how eagerly fire runs through grass with the wind then. */
		public double droughtChance = 0.2;
		public double droughtDegrees = 6;
		public double droughtFire = 1;
		/** With this many fires within 8 blocks the wind lights no more. */
		public int droughtFireMost = 16;
		/** How far one sees in a blizzard, in blocks. */
		public double blizzardSight = 55;
		/**
		 * Some storms are far worse than others. Smooth noise over the days, from 0 to 1, tells which: from {@code severeFrom}
		 * on they get worse, at {@code severeFull} they are at their worst.
		 */
		public boolean severeStorms = true;
		public double severeFrom = 0.58;
		public double severeFull = 0.75;
		/** The worst storm: how far one sees in snow, how much faster the snow piles up, and the degrees its wind takes on top. */
		public double severeSight = 25;
		public double severeSnow = 1.7;
		public double severeChill = 3;
		/** A thunderstorm that brings no rain to a desert or badlands raises the sand there. */
		public boolean sandstorms = true;
		public double sandstormSight = 40;
		public double severeSandstormSight = 20;
	}

	public static final class SeasonWeather {
		public double minDry;
		public double maxDry;
		public double minRain;
		public double maxRain;
		public double stormChance;

		public SeasonWeather() {
		}

		public SeasonWeather(double minDry, double maxDry, double minRain, double maxRain, double stormChance) {
			this.minDry = minDry;
			this.maxDry = maxDry;
			this.minRain = minRain;
			this.maxRain = maxRain;
			this.stormChance = stormChance;
		}
	}

	/** Strengths go from 0 for still air to 1 for a storm, directions are compass degrees the wind comes from. */
	public static final class Wind {
		public boolean enabled = true;
		/** 0 for north, 90 for east and so on keeps the wind from there for good; negative lets it turn. */
		public double from = -1;
		/** How far it swings to both sides of the prevailing direction of the world, and in how many days. */
		public double swing = 150;
		public double turnDays = 3;
		/** Position in the year to the usual strength in fair weather, and in how many days it freshens and drops. */
		public List<double[]> bySeason = List.of(
			point(0.0, 0.38), point(0.5, 0.35), point(1.5, 0.2), point(2.5, 0.42), point(3.5, 0.35), point(4.0, 0.38));
		public double gustDays = 0.25;
		public double rainAdds = 0.15;
		/** Share by which it is stronger per block above {@code climate.seaLevelLimit}. */
		public double perBlockUp = 0.005;
		/** How far away something can shade a place, how far a wall does per block of its height, and what trees do. */
		public int shadeReach = 12;
		public double shadePerBlock = 5;
		public double shadePerCrown = 0.12;
		public double forestShade = 0.8;
		/** Share of the smoke in the open that a storm carries on to the next block in a step of the heat field. */
		public double smoke = 0.6;
		/** Speed a storm adds per tick to a player with elytra and to a boat somebody steers over water, 0 to switch it off. */
		public double elytra = 0.004;
		public double boat = 0.012;
	}

	public static final class Snow {
		/** Precipitation is snow below this temperature. */
		public double snowBelow = 0;
		public double secondsPerLayer = 300;
		public double blizzardSpeed = 3;
		public int maxGroundLayers = 5;
		/** What a blizzard piles up to on the ground, and in the middle of a drift, 8 layers to a block. */
		public int stormLayers = 6;
		public int driftLayers = 12;
		/** Size of a drift in blocks, and the strength of the noise from 0 to 1 where drifts begin and are deepest. */
		public double driftSize = 7;
		public double driftFrom = 0.74;
		public double driftFull = 0.9;
		/**
		 * Snow the wind of a blizzard heaps up right at a wall it blows against, in a usual storm and in the worst, how many
		 * layers higher than a low obstacle it gets, how many less it is with every block away, what is left right behind a
		 * wall, and the layers the wind brings to a heap in a minute.
		 */
		public int bankLayers = 14;
		public int severeBankLayers = 16;
		public int bankOver = 3;
		public double bankSpeed = 3;
		public int bankSlope = 3;
		public int leeLayers = 2;
		/** How long the snow of a blizzard stays loose, 0 to switch it off. */
		public double looseDays = 1;
		/** Layers a player sinks into loose snow, and the speed that takes, without and with leather boots. */
		public int looseSink = 4;
		public int looseSinkBoots = 1;
		public double looseSlow = 0.3;
		public double looseSlowBoots = 0.05;
		/**
		 * Chance that a step of somebody as heavy as a player presses the snow down by a layer, in settled and in loose snow,
		 * and the layers a path keeps. A chance of 0 for settled snow switches paths off.
		 */
		public double treadChance = 0.25;
		public double treadLooseChance = 0.5;
		public int treadLeast = 1;
		public int maxRoofLayers = 8;
		/** Crowns keep only a thin cover, so bare branches stay visible. */
		public int maxLeafLayers = 1;
		/** A block is a roof when there is air within this many blocks under it. */
		public int roofAirWithin = 4;
		/** Seconds to lose a layer just above zero; warmer places are faster by one more time per this many degrees. */
		public double secondsPerMelt = 120;
		public double meltDoublesAt = 10;
		/** Estimate for chunks nobody visited: layers lost per degree and day. What they gain comes from the snowfalls they missed. */
		public double catchUpMeltPerDegree = 0.6;
	}

	/** Sand on the move, in layers of an eighth of a block like snow. */
	public static final class Sand {
		public boolean enabled = true;
		public boolean dunes = true;
		/** Height of the biggest dunes, from one crest to the next in blocks, and where between them the crest is. */
		public int duneLayers = 24;
		public double duneLength = 40;
		public double duneCrest = 0.72;
		public double duneBlocksPerDay = 1;
		/** Strength of the noise from 0 to 1 where dunes begin and where they are highest: less means more dunes. */
		public double duneFrom = 0.4;
		public double duneFull = 0.7;
		/**
		 * What a sandstorm heaps up in front of a wall, a usual one and the worst, how many layers less with every block away,
		 * the streaks it leaves on open sand, and the layers heaps gain in a minute of storm and lose in a minute without.
		 */
		public int heapLayers = 12;
		public int severeHeapLayers = 18;
		public int heapSlope = 3;
		public int streakLayers = 3;
		public double heapSpeed = 5;
		public double heapFade = 0.1;
	}

	/** Water that dries in the heat and comes back with the rain. */
	public static final class Water {
		public boolean enabled = true;
		/** Degrees the sun adds to a surface it shines on. */
		public double sun = 15;
		/**
		 * Share of a block that evaporates in a minute at {@code lossTemperature}, the degrees that make it 2.7 times as much,
		 * and what damp ground and dew give back in a minute. Together: a block on its own dries from about 50 degrees on.
		 */
		public double lossAt = 0.26;
		public double lossTemperature = 63;
		public double lossGrowsWithin = 8;
		public double damp = 0.052;
		public double windDries = 0.3;
		/** A puddle dries like a block of water of an eighth of the depth. */
		public double puddleShallow = 8;
		/** Water of this many blocks loses half as fast as a single one; more than {@code lakeBlocks} never dry. */
		public double inertiaBlocks = 20;
		public int lakeBlocks = 400;
		/** The biggest puddle, 0 for none, and the minutes of rain it takes to fill one and to give back a dried block. */
		public int puddleBlocks = 12;
		public double puddleMinutes = 5;
		public double refillMinutes = 5;
		/** Layers a wet day gives back to a chunk nobody was near. */
		public double catchUpPerDay = 0.3;
		/** Time in which water next to a glowing block boils away, 0 to switch it off. */
		public double boilSeconds = 20;
		/** Villages of dry lands roof the water of their fields. */
		public boolean villageRoofs = true;
	}

	public static final class Ice {
		public double freezeBelow = -2;
		public double meltAbove = 0;
		/** Magma this far below, and this far to the side, keeps the water open. */
		public int magmaDepth = 48;
		public int magmaSpread = 2;
		/** Ice farther than this from the shore is thin for the first days and during a thaw. */
		public int thinFromShore = 3;
		public double thinDays = 2;
		/** Chance per random tick that thin ice turns to water in a thaw. */
		public double thawChance = 0.5;
		/**
		 * Seconds until ice somebody has placed melts just above zero, like snow faster by one more time per
		 * {@code meltDoublesAt} degrees. Packed ice is made of nine blocks of ice and blue ice of nine of those, so they
		 * last that much longer.
		 */
		public double secondsPerMelt = 240;
		public double meltDoublesAt = 10;
		public double packedLasts = 9;
		public double blueLasts = 81;
		/** In lands with a base temperature below this ice is part of the country: only sources of heat melt it. */
		public double everlastingBelowBase = 2;
	}

	public static final class Plants {
		/** Block id to what the crop likes. Blocks of the tags that are missing here count as wheat. */
		public Map<String, Crop> crops = defaultCrops();
		public double halfGrowthWithin = 3;
		public double bestGrowthFactor = 1.5;
		public double hotAbove = 38;
		public double scorchAbove = 42;
		public double scorchChance = 0.1;
		/** Chance per random tick to die: up to 2 degrees too cold, up to 6, and more. */
		public double[] frostChance = {0.05, 0.1, 0.25};
		/** Frost crystals show on a plant this many degrees before it can die. */
		public double frostWarning = 3;
		public double deadCropSeedChance = 0.5;
		/** Grass dries and flowers fade below these daily means; both are complete a few degrees lower. */
		public double grassDriesBelow = 1;
		public double flowersFadeBelow = 0;
		public double grassVanishBelow = -3;
		public double regrowAbove = 8;
		/** Biomes with a base temperature below this have wild plants that are used to the cold. */
		public double hardyBelowBase = 4;
		public double noSpreadBelow = 5;
		/** Saplings, bushes, cane, cactus, bamboo and mushrooms sleep below this. */
		public double dormantBelow = 5;
		public double springSaplingBoost = 1.5;
		public double appleBoost = 4;
		/** Share of grass with petals in spring, and chance per tree column to get a mushroom in an autumn rain. */
		public double petalCoverage = 0.012;
		public double mushroomCoverage = 0.006;
		public double springBiteSpeed = 1.2;
		public double iceHoleBiteSpeed = 0.7;
	}

	public static final class Crop {
		public double minGrow;
		public double bestFrom;
		public double bestTo;
		public double diesBelow;

		public Crop() {
		}

		public Crop(double minGrow, double bestFrom, double bestTo, double diesBelow) {
			this.minGrow = minGrow;
			this.bestFrom = bestFrom;
			this.bestTo = bestTo;
			this.diesBelow = diesBelow;
		}
	}

	/**
	 * Heat of blocks and air, in degrees above the background. Rates are shares of a difference that two touching cells
	 * even out in one step. The tests of the heat model hold these numbers to the scenes of the specification.
	 */
	public static final class Heat {
		public boolean enabled = true;
		public int stepTicks = 5;
		/** Heat is computed this far from players: chunks to the sides, sections of 16 blocks up and down. */
		public int radiusChunks = 3;
		public int radiusSections = 2;
		public int maxSections = 700;
		/** Milliseconds per tick on average, and the most in one tick. */
		public double budgetMs = 2;
		public double hardLimitMs = 5;
		/** How long a player has to be near before the field is trusted to kill plants. */
		public int settleSeconds = 300;
		/** Heat passes into the next section when it is this strong at the border. */
		public double spreadAbove = 0.5;

		public double copper = 0.47;
		/** Copper that turns green carries less and less. Wax stops that. */
		public double exposedCopper = 0.36;
		public double weatheredCopper = 0.25;
		public double oxidizedCopper = 0.16;
		public double metal = 0.15;
		public double stone = 0.1;
		public double water = 0.05;
		public double earth = 0.03;
		public double glass = 0.005;
		public double wood = 0.012;
		public double insulator = 0.004;
		/** Different materials that touch pass on less than one solid piece. */
		public double contact = 0.2;
		public double airToSolid = 0.004;
		/** Glass is thin: a single pane lets much more through than a wall. */
		public double airToGlass = 0.01;
		public double airMixing = 0.1;
		/** Share of the warmth a draught takes per step right at an opening. It fades out within {@code draughtReach} blocks. */
		public double draught = 0.04;
		public int draughtReach = 5;
		public double airDown = 0.003;
		/** Air above is warmer by {@code lift} degrees, or by a share of the warmth if that is less, up to {@code liftLimit}. */
		public double lift = 5;
		public double liftShare = 0.35;
		public double liftLimit = 40;
		/** Share of the warmth lost in a step. */
		public double airLoss = 0.0005;
		public double openAirLoss = 0.12;
		public double waterLoss = 0.02;
		public double solidLoss = 0.0002;

		/** How far air has to go from the open sky, in blocks, until rain and the wind of a blizzard no longer cool it. */
		public int windReach = 8;
		/**
		 * Warmth of a player in a closed place, shared among its walls: about 2 degrees in a hut of planks just big enough
		 * to stand in, more behind wool or snow, nothing to speak of in a room.
		 */
		public double bodyHeat = 0.12;
		public double bodyHeatMost = 6;

		/** Connected water of up to this many blocks is a pool: it holds {@code poolCapacity} times the heat of a stone. */
		public int poolBlocks = 64;
		public double poolCapacity = 60;
		public double poolToAir = 0.03;
		public double waterMixing = 0.12;
		/** Water never gets hotter than this. */
		public double boiling = 95;
		/** Water in the bubbles of magma is a hot spring up to this many blocks above it. */
		public int springDepth = 8;

		public HeatSource lava = new HeatSource(1100, 200, 0.15, 0.09);
		public HeatSource fire = new HeatSource(600, 50, 0.2, 0.09);
		public HeatSource campfire = new HeatSource(400, 45, 0.2, 0.09);
		public HeatSource furnace = new HeatSource(250, 48, 0.2, 0.09);
		public HeatSource magma = new HeatSource(200, 45, 0.1, 0.09);
		/** The water of a hot spring itself. */
		public HeatSource spring = new HeatSource(40, 20, 0.05, 0.05);
		/** A portal to the Nether lets some of its heat through. */
		public HeatSource portal = new HeatSource(60, 32, 0.2, 0.02);
		public HeatSource ice = new HeatSource(-5, -5, 0.05, 0.02);
		public HeatSource packedIce = new HeatSource(-10, -10, 0.05, 0.02);
		public HeatSource blueIce = new HeatSource(-20, -20, 0.05, 0.02);

		/** Distance in blocks to the degrees a torch or an open fire adds to the air it shines on. */
		public List<double[]> torchlight = List.of(point(0, 8), point(1, 8), point(2, 3), point(3, 0));
		/** The same for a single burning candle. Every other candle in the block adds half as much again. */
		public List<double[]> candlelight = List.of(point(0, 1), point(1, 1), point(2, 0));
		public List<double[]> firelight = List.of(point(0, 45), point(1, 36), point(2, 24), point(3, 14), point(4, 7), point(5, 3), point(6, 0));
		/** They never make air warmer than this. */
		public double torchLimit = 15;
		public double fireLimit = 45;

		/** Solid blocks hotter than this glow; at {@code glowFull} they glow with full strength. */
		public double glowAbove = 400;
		public double glowFull = 700;
		/** Damage per second to a player who walks on a glowing block, as much as magma does, 0 to switch it off. */
		public double burnDamage = 2;
		/** Water at least this warm steams in air at most this warm. */
		public double steamAbove = 28;
		public double steamBelow = 14;
		/** A single pane of glass freezes over with air this cold on one side and this warm on the other. */
		public double frostBelow = -1;
		public double frostInside = 3;
		/** Degrees below zero outside for the thickest frost. */
		public double frostFull = 12;
		/** Average time for sand next to lava to become glass, 0 to switch it off. */
		public double sandToGlassSeconds = 120;
		/** A crop that gets at least this many degrees from sources is safe while nobody is near. */
		public double shelterAbove = 5;
		public Smoke smoke = new Smoke();
	}

	/**
	 * Smoke of open fires, computed in the same sections as heat. A cell holds from 0 to 1; rates are shares per step of
	 * the heat field.
	 */
	public static final class Smoke {
		public boolean enabled = true;
		/** Share of the smoke that goes into the cell above, as far as there is room. */
		public double rise = 0.5;
		/**
		 * The same in a chimney of up to 2x2 blocks that is open at the top, and this many blocks below its mouth: there the
		 * smoke does not get out to the sides.
		 */
		public double draught = 1;
		public int draughtReach = 4;
		/** Share of a difference that two cells side by side, or one above the other, even out. */
		public double mixing = 0.22;
		public double down = 0.02;
		/** Share of the smoke that is gone after a step, under a roof and under the open sky. */
		public double loss = 0.0008;
		public double openLoss = 0.3;
		/** Smoke a campfire and a block of fire add in a step. */
		public double campfire = 0.3;
		public double fire = 0.12;
		/**
		 * A furnace, blast furnace or smoker at work. On its own it stops at {@code haze}; as many as there are in the same
		 * air, within {@code hazeReach} blocks, get that many times thicker.
		 */
		public double furnace = 0.05;
		public double haze = 0.35;
		public int hazeReach = 10;
		/** Smoke at the head at least this thick takes the breath: damage after {@code harmSeconds}, then every {@code hurtSeconds}. */
		public double thickAt = 0.5;
		public double harmSeconds = 10;
		public double hurtSeconds = 3;
		public double damage = 1;
		/**
		 * A chimney with smoke in it warms the room behind its wall up to this temperature, this much in a step. Smoke
		 * thinner than {@code pipeFrom} is too little to tell.
		 */
		public double pipeTemperature = 35;
		public double pipeRate = 0.05;
		public double pipeFrom = 0.1;
	}

	/** The player of section 6: body warmth from -100 to 100, clothes and elytra lift. Temperatures are degrees Celsius. */
	public static final class Body {
		public boolean enabled = true;
		/** Between these felt temperatures the body keeps itself at 0. */
		public double comfortFrom = 10;
		public double comfortTo = 30;
		/** Points of body warmth per degree below and above comfort. */
		public double coldSlope = 6;
		public double hotSlope = 4;
		/**
		 * Seconds in which about two thirds of the way to the goal are covered, on the cold and on the hot side of comfort;
		 * {@code sourceSpeed} times faster next to a source.
		 */
		public double coldSeconds = 30;
		public double hotSeconds = 60;
		public double sourceSpeed = 3;
		/** A source counts as near when it adds this many degrees. */
		public double sourceAbove = 5;
		public double sun = 5;
		/** What the sun adds to a covered head when it is hot; a leather helmet does not warm then. */
		public double sunHat = 2;
		public double torch = 3;
		/**
		 * What a storm takes from somebody it reaches, in air of {@code windFullAt} degrees and colder; less in warmer air and
		 * nothing where comfort ends. A blizzard already has as much of it in its own cold.
		 */
		public double windChill = 5;
		public double windFullAt = -10;
		public double helmet = 4;
		public double chestplate = 7;
		public double leggings = 5;
		public double boots = 4;
		public double wet = 8;
		/** A cold metal floor takes this many degrees from bare feet, stone and ice a share of it; boots keep most of it out. */
		public double coldFloor = 3;
		public double coldStoneShare = 0.7;
		public double bootsShare = 0.25;
		/** What a floor warmed by sources gives. */
		public double warmFloor = 2;
		/** Seconds for soaked clothes to dry, and how much faster that is next to a source. */
		public double drySeconds = 90;
		public double fireDries = 5;
		/** Seconds in rain to get soaked. */
		public double soakSeconds = 10;
		/** Water that a source has made at least this warm does not leave anybody cold and wet. */
		public double warmWater = 25;
		/** What a bottle of water takes off a body that is too warm. */
		public double waterCools = 20;
		/** What a hot meal adds to a body that is too cold, and the degrees it keeps adding for a while. */
		public double hotFood = 25;
		public double hotFoodDegrees = 6;
		public double hotFoodSeconds = 120;
		/** Sleeping in a cold place wakes up cold, never colder than {@code sleepFloor}, which does no harm yet. */
		public boolean coldSleep = true;
		public double sleepFloor = -60;
		/**
		 * Whether the heat of the Nether hurts at all. It does so slower than anywhere else and stops at {@code netherLeast}
		 * points of health. Fire resistance keeps it off, and clothes do not make it worse.
		 */
		public boolean netherDamage = true;
		public double netherHurtSeconds = 10;
		public double netherLeast = 6;

		public double chilled = 40;
		public double freezing = 70;
		public double chilledSlow = 0.08;
		public double freezingSlow = 0.18;
		public double freezingHurtSeconds = 4;
		public double overheated = 40;
		public double scorching = 70;
		public double hotExhaustion = 1.5;
		public double scorchingHurtSeconds = 5;
		public double damage = 1;
		/** A player who has played for less than this takes no damage from cold or heat: a new world may start in winter. */
		public double graceMinutes = 10;

		/** Elytra: how far below the player hot air and ice are looked for. */
		public int liftReach = 24;
		/** Degrees from sources where lift starts and where it is full, and the upward speed it adds per tick. */
		public double liftFrom = 5;
		public double liftFull = 40;
		public double lift = 0.07;
		public double iceSink = 0.01;
	}

	/** Animals, villages and monsters of section 7. Temperatures are degrees Celsius. */
	public static final class Mobs {
		public boolean enabled = true;
		/** Animals below this freeze; hardy ones (cold variants, llamas) below {@code hardyColdBelow}. */
		public double coldBelow = -5;
		public double hardyColdBelow = -15;
		/** Degrees an unsheared sheep and an animal fed three times in autumn stand on top of that. */
		public double woolDegrees = 10;
		public double fattenedDegrees = 5;
		public int fatteningMeals = 3;
		public double hotAbove = 42;
		/** Seconds of cold before it starts to hurt, and between two losses of health after that. */
		public double graceSeconds = 180;
		public double hurtSeconds = 120;
		public double hurtShare = 0.1;
		/** Above this the harm of cold heals, this share of the health per minute. */
		public double healAbove = 5;
		public double healPerMinute = 0.1;
		/** Pets and horses get weak down to this share of health, and only die with {@code petsCanFreeze}. */
		public double petFloor = 0.2;
		public boolean petsCanFreeze = false;
		/** Animals standing together are warmer by this many degrees. */
		public double huddle = 3;
		/** Every animal warms a closed place, up to {@code animalHeatMost}. */
		public double animalHeat = 2;
		public double animalHeatMost = 8;
		/** Below {@code idleBelow} no breeding, babies grow half as fast and hens lay four times less often. */
		public double idleBelow = 5;
		public double eggSlow = 4;
		/** Animals look for shade and water above this, and for warmth below {@code idleBelow}. */
		public double seekShadeAbove = 30;
		public double springTwins = 0.15;
		/** Share of the breeding pause that is left in spring. */
		public double springPause = 0.5;
		/** Winter takes at most this share of a wild herd of a region, and never leaves fewer than {@code herdFewest}. */
		public double herdLosses = 0.5;
		public int herdFewest = 2;
		/** A herd that lost members is born again from this day of spring, up to this share more than it was. */
		public int herdBirthDay = 9;
		public double herdSurplus = 0.1;
		public double herdBirthDays = 0.5;
		/** Daily mean at the bell below which a village lights a campfire, and above which it takes it away. */
		public boolean villageFires = true;
		public double fireBelow = 0;
		public double fireAwayAbove = 3;
		/** Villagers go home when it is hotter than this under the open sky. */
		public double villagersHideAbove = 33;
		/** Seconds in a blizzard until a skeleton or zombie changes, and the heat that makes a husk of a zombie. */
		public double freezeConversionSeconds = 30;
		public double huskAbove = 40;
	}

	/** Flat weak roofs under deep snow. Switched off by the game rule {@code yearwheel:roof_collapse}. */
	public static final class Roofs {
		/** Layers of snow that are too much. */
		public int layers = 8;
		/** A block this far from a strong one, along the roof, still holds. */
		public int supportReach = 3;
		public double warningMinSeconds = 60;
		public double warningMaxSeconds = 90;
		/** For one building. Those beside each other come down together, the rest waits for the next time. */
		public int breaksPerMinute = 12;
	}

	/** Read by each player from their own file, not from the server. */
	public static final class Hud {
		public boolean enabled = true;
		/** An arrow that shows where the wind blows, also without the thermometer. */
		public boolean wind = true;
		/** {@code top_left}, {@code top_right}, {@code bottom_left} or {@code bottom_right}. */
		public String position = "top_left";
		public boolean fahrenheit = false;
		/** Seconds the season and day stay on screen when the day changes. */
		public double dateSeconds = 5;

		/** A temperature in the unit of the player, without the unit. */
		public String number(double celsius) {
			return Long.toString(Math.round(this.fahrenheit ? celsius * 9 / 5 + 32 : celsius));
		}

		public String degrees(double celsius) {
			return this.number(celsius) + (this.fahrenheit ? "°F" : "°C");
		}
	}

	public static final class HeatSource {
		/** Temperature of the block itself. */
		public double temperature;
		/** The warmest, or for ice the coldest, it makes the air next to it, and how fast. */
		public double air;
		public double toAir;
		/** Conductivity towards solid blocks. */
		public double toSolid;

		public HeatSource() {
		}

		public HeatSource(double temperature, double air, double toAir, double toSolid) {
			this.temperature = temperature;
			this.air = air;
			this.toAir = toAir;
			this.toSolid = toSolid;
		}
	}

	private static Map<String, Crop> defaultCrops() {
		Map<String, Crop> crops = new LinkedHashMap<>();
		crops.put("minecraft:wheat", new Crop(5, 12, 24, 0));

		for (String root : new String[]{"carrots", "potatoes", "beetroots"}) {
			crops.put("minecraft:" + root, new Crop(3, 8, 20, -3));
		}

		for (String vine : new String[]{"pumpkin_stem", "melon_stem", "attached_pumpkin_stem", "attached_melon_stem"}) {
			crops.put("minecraft:" + vine, new Crop(12, 22, 34, 2));
		}

		crops.put("minecraft:torchflower_crop", new Crop(10, 18, 30, 2));
		crops.put("minecraft:pitcher_crop", new Crop(10, 18, 30, 2));
		return crops;
	}

	/** A color that covers the natural one by {@code strength}. */
	public static final class ColorPoint {
		public double at;
		public String color;
		public double strength;
		private transient int rgb = -1;

		public ColorPoint() {
		}

		public ColorPoint(double at, String color, double strength) {
			this.at = at;
			this.color = color;
			this.strength = strength;
		}

		public int rgb() {
			if (rgb == -1) {
				rgb = YearwheelConfig.rgb(color);
			}

			return rgb;
		}
	}

	/** Null fields keep the value computed for the biome. */
	public static final class BiomeOverride {
		public Double base;
		public Double seasonality;
		public Double dailyAmplitude;
		/** Temperature that never changes: no season, day, height or weather. */
		public Double fixed;

		public BiomeOverride() {
		}

		public BiomeOverride(Double base, Double seasonality, Double dailyAmplitude, Double fixed) {
			this.base = base;
			this.seasonality = seasonality;
			this.dailyAmplitude = dailyAmplitude;
			this.fixed = fixed;
		}
	}

	private static double[] point(double x, double y) {
		return new double[]{x, y};
	}

	private static ColorPoint color(double at, String color, double strength) {
		return new ColorPoint(at, color, strength);
	}

	/** Reads {@code #rrggbb}. */
	public static int rgb(String color) {
		if (color == null || !color.matches("#[0-9a-fA-F]{6}")) {
			throw new IllegalArgumentException("not a color like #rrggbb: " + color);
		}

		return Integer.parseInt(color.substring(1), 16);
	}

	private static Map<String, List<ColorPoint>> defaultLeafColors() {
		Map<String, List<ColorPoint>> colors = new LinkedHashMap<>();
		colors.put("oak", List.of(
			color(0.3, "#b2e862", 0.8), color(0.8, "#84d44e", 0.45), color(1.3, "#3f7f2a", 0.3), color(2.0, "#3f7f2a", 0.25),
			color(2.35, "#ffb82c", 0.85), color(2.6, "#ff8a26", 0.95), color(2.85, "#c4763c", 0.95)));
		colors.put("dark_oak", List.of(
			color(0.3, "#8fc24e", 0.7), color(0.8, "#5f9e3a", 0.3), color(1.3, "#2f6420", 0.35), color(2.0, "#2f6420", 0.3),
			color(2.35, "#f08434", 0.85), color(2.6, "#dc4c2c", 0.95), color(2.85, "#9a563a", 0.95)));
		colors.put("birch", List.of(
			color(0.3, "#c8f27a", 0.85), color(0.8, "#a4e068", 0.5), color(1.3, "#5f9440", 0.3), color(2.0, "#6f9c40", 0.3),
			color(2.35, "#ffd640", 0.92), color(2.6, "#ffc030", 0.95), color(2.85, "#d6a344", 0.95)));
		// These two have a colored texture, the color here is multiplied with it.
		colors.put("pale_oak", List.of(
			color(0.3, "#f0ffe0", 1), color(1.0, "#ffffff", 1), color(2.1, "#ffffff", 1), color(2.6, "#e8d2b0", 1), color(2.85, "#c8b094", 1)));
		colors.put("cherry", List.of(
			color(0.3, "#ffffff", 1), color(1.0, "#ffffff", 1), color(1.4, "#f4e6e6", 1), color(2.1, "#f4e6e6", 1), color(2.45, "#ffb060", 1), color(2.85, "#c87848", 1)));
		return colors;
	}

	private static Map<String, Double> defaultNether() {
		Map<String, Double> lands = new LinkedHashMap<>();
		lands.put("minecraft:soul_sand_valley", 0.0);
		lands.put("minecraft:warped_forest", 24.0);
		lands.put("minecraft:crimson_forest", 34.0);
		lands.put("minecraft:nether_wastes", 38.0);
		lands.put("minecraft:basalt_deltas", 52.0);
		return lands;
	}

	private static Map<String, BiomeOverride> defaultBiomes() {
		Map<String, BiomeOverride> biomes = new LinkedHashMap<>();
		biomes.put("#minecraft:is_savanna", new BiomeOverride(null, 0.6, null, null));
		biomes.put("#minecraft:is_badlands", new BiomeOverride(null, 0.6, 10.0, null));
		// Warm and damp all year: the nights cool down little.
		biomes.put("#minecraft:is_jungle", new BiomeOverride(28.0, 0.1, 2.0, null));
		biomes.put("minecraft:desert", new BiomeOverride(null, 0.6, 10.0, null));
		biomes.put("minecraft:mangrove_swamp", new BiomeOverride(28.0, 0.1, 2.0, null));

		for (String snowy : new String[]{"snowy_plains", "ice_spikes", "snowy_taiga", "snowy_beach", "snowy_slopes",
			"frozen_peaks", "jagged_peaks", "grove", "frozen_river", "frozen_ocean"}) {
			biomes.put("minecraft:" + snowy, new BiomeOverride(null, 0.6, null, null));
		}

		biomes.put("minecraft:deep_frozen_ocean", new BiomeOverride(-8.0, 0.6, null, null));
		biomes.put("minecraft:warm_ocean", new BiomeOverride(24.0, null, null, null));
		biomes.put("minecraft:lukewarm_ocean", new BiomeOverride(18.0, null, null, null));
		biomes.put("minecraft:deep_lukewarm_ocean", new BiomeOverride(18.0, null, null, null));
		biomes.put("minecraft:ice_caves", new BiomeOverride(null, null, null, -8.0));
		return biomes;
	}
}
