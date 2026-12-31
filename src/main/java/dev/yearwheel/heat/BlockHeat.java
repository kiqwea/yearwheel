package dev.yearwheel.heat;

import dev.yearwheel.Yearwheel;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * What a block means to heat, in a few bits. Tags decide first; a block without one, also from another mod, goes by its
 * shape and by the note block sound of its material. A client asks
 * as well, in single player at the same time as the server.
 */
public final class BlockHeat {
	private static final int MATERIAL = 31;
	private static final int TORCH = 32;
	private static final int FLAME = 64;
	private static final int SMELTS = 128;
	private static final int ROOF = 256;
	private static final int MAGMA_COLUMN = 512;
	private static final int SMOKES = 1024;
	/** Burning candles in a block, 0 to 4, in three bits. */
	private static final int CANDLES = 11;
	private static final int KNOWN = 0x4000;

	private static final TagKey<Block> COPPER = tag("copper");
	private static final TagKey<Block> EXPOSED_COPPER = tag("exposed_copper");
	private static final TagKey<Block> WEATHERED_COPPER = tag("weathered_copper");
	private static final TagKey<Block> OXIDIZED_COPPER = tag("oxidized_copper");
	private static final TagKey<Block> METAL = tag("metal");
	private static final TagKey<Block> INSULATOR = tag("insulator");
	private static final TagKey<Block> GLASS = tag("glass");
	/** Blocks with a shape that still let air through. */
	private static final TagKey<Block> AIRY = tag("airy");
	private static final TagKey<Block> TORCHES = tag("torches");
	private static final TagKey<Block> FIRES = tag("fires");
	private static final TagKey<Block> CAMPFIRES = tag("campfires");
	private static final TagKey<Block> HEATERS = tag("heaters");
	private static final TagKey<Block> SMOKING = tag("smoking");
	private static final TagKey<Block> SMELTS_TO_GLASS = TagKey.create(Registries.BLOCK, Identifier.withDefaultNamespace("smelts_to_glass"));

	private static volatile short[] codes = new short[0];

	private BlockHeat() {
	}

	/** Tags have changed. */
	public static void forget() {
		codes = new short[0];
	}

	static int code(BlockState state) {
		int id = Block.BLOCK_STATE_REGISTRY.getId(state);

		if (id < 0) {
			return HeatMaterial.AIR;
		}

		// The other side may put a new array in its place at any moment.
		short[] known = codes;

		if (id >= known.length) {
			known = java.util.Arrays.copyOf(known, Math.max(id + 1, Block.BLOCK_STATE_REGISTRY.size()));
			codes = known;
		}

		short code = known[id];

		if (code == 0) {
			code = (short) (compute(state) | KNOWN);
			known[id] = code;
		}

		return code;
	}

	static byte material(int code) {
		return (byte) (code & MATERIAL);
	}

	static boolean torch(int code) {
		return (code & TORCH) != 0;
	}

	static int candles(int code) {
		return code >> CANDLES & 7;
	}

	/** An open fire that warms what it sees. */
	static boolean flame(int code) {
		return (code & FLAME) != 0;
	}

	static boolean smelts(int code) {
		return (code & SMELTS) != 0;
	}

	/** Takes the sky from the cells below. */
	static boolean roof(int code) {
		return (code & ROOF) != 0;
	}

	/** Water in the bubbles magma makes, which reach the surface from any depth. */
	static boolean magmaColumn(int code) {
		return (code & MAGMA_COLUMN) != 0;
	}

	/** An open fire, as long as it burns. */
	static boolean smokes(int code) {
		return (code & SMOKES) != 0;
	}

	/** Something a section is worth looking at for. Plain ice is not: a frozen ocean would be all sources. */
	static boolean source(int code) {
		byte material = material(code);
		return HeatMaterial.isSource(material) && material != HeatMaterial.ICE || (code & (TORCH | FLAME | SMOKES | 7 << CANDLES)) != 0;
	}

	private static int compute(BlockState state) {
		int code = basic(state);

		if ((state.is(BlockTags.CANDLES) || state.is(BlockTags.CANDLE_CAKES)) && state.getValueOrElse(BlockStateProperties.LIT, false)) {
			code |= Math.min(4, state.getValueOrElse(BlockStateProperties.CANDLES, 1)) << CANDLES;
		}

		if (state.is(SMELTS_TO_GLASS)) {
			code |= SMELTS;
		}

		if (state.is(SMOKING) && state.getValueOrElse(BlockStateProperties.LIT, true)) {
			code |= SMOKES;
		}

		return Heightmap.Types.MOTION_BLOCKING.isOpaque().test(state) ? code | ROOF : code;
	}

	private static int basic(BlockState state) {
		if (state.isAir()) {
			return HeatMaterial.AIR;
		}

		if (state.getFluidState().is(FluidTags.LAVA)) {
			return HeatMaterial.LAVA;
		}

		if (state.is(Blocks.BUBBLE_COLUMN)) {
			return state.getValue(BubbleColumnBlock.DRAG_DOWN) ? HeatMaterial.WATER | MAGMA_COLUMN : HeatMaterial.WATER;
		}

		boolean lit = state.getValueOrElse(BlockStateProperties.LIT, true);

		if (state.is(FIRES)) {
			return HeatMaterial.FIRE | FLAME;
		}

		if (state.is(CAMPFIRES) && lit) {
			return HeatMaterial.CAMPFIRE | FLAME;
		}

		if (state.is(HEATERS) && lit) {
			return HeatMaterial.FURNACE;
		}

		if (state.is(TORCHES) && lit) {
			return HeatMaterial.AIR | TORCH;
		}

		if (state.is(Blocks.MAGMA_BLOCK)) {
			return HeatMaterial.MAGMA;
		}

		if (state.is(Blocks.NETHER_PORTAL)) {
			return HeatMaterial.PORTAL;
		}

		if (state.is(Blocks.BLUE_ICE)) {
			return HeatMaterial.BLUE_ICE;
		}

		if (state.is(Blocks.PACKED_ICE)) {
			return HeatMaterial.PACKED_ICE;
		}

		if (state.is(Blocks.ICE) || state.is(Blocks.BRITTLE_ICE) || state.is(Blocks.FROSTED_ICE)) {
			return HeatMaterial.ICE;
		}

		boolean open = (state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS)) && state.getValueOrElse(BlockStateProperties.OPEN, false);

		if (open || state.is(AIRY) || state.getBlock() instanceof SnowLayerBlock || !blocksAir(state)) {
			return state.getFluidState().is(FluidTags.WATER) ? HeatMaterial.WATER : HeatMaterial.AIR;
		}

		return solid(state);
	}

	private static byte solid(BlockState state) {
		if (state.is(COPPER)) {
			return HeatMaterial.COPPER;
		}

		if (state.is(EXPOSED_COPPER)) {
			return HeatMaterial.EXPOSED_COPPER;
		}

		if (state.is(WEATHERED_COPPER)) {
			return HeatMaterial.WEATHERED_COPPER;
		}

		if (state.is(OXIDIZED_COPPER)) {
			return HeatMaterial.OXIDIZED_COPPER;
		}

		if (state.is(METAL)) {
			return HeatMaterial.METAL;
		}

		if (state.is(INSULATOR)) {
			return HeatMaterial.INSULATOR;
		}

		if (state.is(GLASS)) {
			return HeatMaterial.GLASS;
		}

		return switch (state.instrument()) {
			case BASEDRUM -> HeatMaterial.STONE;
			case BASS -> HeatMaterial.WOOD;
			case HAT -> HeatMaterial.GLASS;
			case GUITAR, BANJO -> HeatMaterial.INSULATOR;
			case IRON_XYLOPHONE, BELL -> HeatMaterial.METAL;
			case TRUMPET -> HeatMaterial.COPPER;
			case TRUMPET_EXPOSED -> HeatMaterial.EXPOSED_COPPER;
			case TRUMPET_WEATHERED -> HeatMaterial.WEATHERED_COPPER;
			case TRUMPET_OXIDIZED -> HeatMaterial.OXIDIZED_COPPER;
			default -> HeatMaterial.EARTH;
		};
	}

	/** Whether the block closes its cell in at least one direction, like a slab, a pane between walls or a shut door. */
	private static boolean blocksAir(BlockState state) {
		List<AABB> boxes;

		try {
			boxes = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs();
		} catch (RuntimeException e) {
			// A block that needs its real place to know its shape.
			return state.canOcclude();
		}

		return !boxes.isEmpty() && (covered(boxes, 0) || covered(boxes, 1) || covered(boxes, 2));
	}

	private static boolean covered(List<AABB> boxes, int axis) {
		for (int point = 0; point < 16; point++) {
			double a = (point & 3) / 4.0 + 0.125;
			double b = (point >> 2) / 4.0 + 0.125;
			boolean hit = false;

			for (AABB box : boxes) {
				hit |= switch (axis) {
					case 0 -> within(a, box.minY, box.maxY) && within(b, box.minZ, box.maxZ);
					case 1 -> within(a, box.minX, box.maxX) && within(b, box.minZ, box.maxZ);
					default -> within(a, box.minX, box.maxX) && within(b, box.minY, box.maxY);
				};
			}

			if (!hit) {
				return false;
			}
		}

		return true;
	}

	private static boolean within(double value, double from, double to) {
		return value >= from && value <= to;
	}

	private static TagKey<Block> tag(String name) {
		return TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "heat/" + name));
	}
}
