package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.nature.ChunkRecords;
import dev.yearwheel.nature.WaterCanopy;
import dev.yearwheel.nature.Waters;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;

/** Real villages of the desert and the savanna: roofs over the water of their fields. */
public final class VillageClientTest implements FabricClientGameTest {
	private static final int REACH = 80;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Screens.scene("village")) {
			return;
		}

		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed("yearwheel");
			settings.setAllowCommands(true);
		}).create()) {
			TestServerContext server = world.getServer();

			for (String rule : new String[]{"advance_time", "advance_weather", "spawn_mobs", "send_command_feedback"}) {
				server.runCommand("gamerule " + rule + " false");
			}

			server.runCommand("gamemode spectator @a");
			server.runCommand("time set 8000");
			server.runCommand("weather clear");
			server.runCommand("season set summer 6");
			village(context, server, "desert", BuiltinStructures.VILLAGE_DESERT);
			village(context, server, "savanna", BuiltinStructures.VILLAGE_SAVANNA);
		}

		System.out.println("[yearwheel-test] village passed");
	}

	/** Visits villages in several directions until one has fields with water that could dry. */
	private static void village(ClientGameTestContext context, TestServerContext server, String name, ResourceKey<Structure> key) {
		BlockPos last = null;

		for (BlockPos from : new BlockPos[]{BlockPos.ZERO, new BlockPos(2500, 0, 0), new BlockPos(-2500, 0, 0), new BlockPos(0, 0, -2500), new BlockPos(0, 0, 2500)}) {
			BlockPos found = server.computeOnServer(minecraft -> {
				var level = minecraft.overworld();
				var village = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(key);
				var nearest = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(village), from, 60, false);
				return nearest == null ? null : nearest.getFirst();
			});

			if (found == null || found.equals(last)) {
				continue;
			}

			last = found;

			if (look(context, server, name, found)) {
				return;
			}
		}

		Screens.check(false, "no village of the " + name + " with water in its fields");
	}

	/** @return whether there was water that needs a roof */
	private static boolean look(ClientGameTestContext context, TestServerContext server, String name, BlockPos found) {
		server.runCommand("tp @a %d 110 %d 0 60".formatted(found.getX(), found.getZ()));
		context.waitTicks(400);
		// Open water that could dry before and after, flowing water, water of other lands, of the sea, outside of the buildings; a roof.
		int[] result = server.computeOnServer(minecraft -> {
			var level = minecraft.overworld();
			int[] counts = new int[10];

			for (int round = 0; round < 2; round++) {
				for (BlockPos column : BlockPos.betweenClosed(found.getX() - REACH, 0, found.getZ() - REACH, found.getX() + REACH, 0, found.getZ() + REACH)) {
					BlockPos pos = column.atY(level.getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ()) - 1);

					if (!level.getBlockState(pos).is(Blocks.WATER) || Direction.Plane.HORIZONTAL.stream().noneMatch(side -> level.getBlockState(pos.relative(side)).is(Blocks.FARMLAND))) {
						continue;
					}

					int kind = !level.getFluidState(pos).isSource() ? 2 : !level.getBiome(pos).is(WaterCanopy.DRY_LANDS) ? 3
						: Waters.endless(level, Waters.body(level, pos)) ? 4
						: !WaterCanopy.inVillage(level, pos) ? 5 : 0;
					counts[kind == 0 ? round : kind] += kind == 0 || round == 0 ? 1 : 0;

					if (kind == 0 && round == 0) {
						counts[6] = pos.getX();
						counts[7] = pos.getY();
						counts[8] = pos.getZ();
					}
				}

				for (int x = found.getX() - REACH >> 4; round == 0 && x <= found.getX() + REACH >> 4; x++) {
					for (int z = found.getZ() - REACH >> 4; z <= found.getZ() + REACH >> 4; z++) {
						WaterCanopy.build(level, level.getChunk(x, z), Yearwheel.config());
					}
				}
			}

			// Roofs that were there before anybody looked: in summer they have to be, or the water would be gone.
			for (int x = found.getX() - REACH >> 4; x <= found.getX() + REACH >> 4; x++) {
				for (int z = found.getZ() - REACH >> 4; z <= found.getZ() + REACH >> 4; z++) {
					var chunk = level.getChunk(x, z);

					for (int packed : ChunkRecords.waters(chunk, ChunkRecords.CANOPIES)) {
						BlockPos roof = ChunkRecords.unpack(packed, chunk.getPos());
						BlockPos water = level.getBlockState(roof.below()).is(Blocks.WATER) ? roof.below() : roof.below(3);

						if (level.getBlockState(water).is(Blocks.WATER)) {
							counts[9]++;
							counts[6] = water.getX();
							counts[7] = water.getY();
							counts[8] = water.getZ();
						}
					}
				}
			}

			return counts;
		});
		System.out.printf("[yearwheel-test] village of the %s at %s: open water in fields %d before, %d after; besides %d flowing, %d in other lands, %d of the sea, %d outside; %d under roofs%n",
			name, found.toShortString(), result[0], result[1], result[2], result[3], result[4], result[5], result[9]);

		if (result[9] == 0) {
			return false;
		}

		server.runCommand("tp @a %d %d %d 180 55".formatted(result[6], result[7] + 8, result[8] + 6));
		context.waitTicks(150);
		Screens.shot(context, "village-" + name);
		// Something may grow right on the water.
		Screens.check(result[1] <= result[9] / 10, "open water in the fields of the " + name);
		return true;
	}
}
