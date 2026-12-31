package dev.yearwheel.heat;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.climate.NetherClimate;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.network.GlowPayload;
import dev.yearwheel.network.HeatRequestPayload;
import dev.yearwheel.network.HeatViewPayload;
import dev.yearwheel.network.SmokePayload;
import dev.yearwheel.network.SurfacesPayload;
import dev.yearwheel.network.WarmGroundPayload;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** Tells every player what they can see of the heat: numbers on request, glowing blocks, ground that stays green. */
public final class HeatViews {
	private static final int VIEW_TICKS = 10;
	private static final int GROUND_TICKS = 200;
	private static final int GLOW_DISTANCE = 48;
	private static final int MAX_GLOWING = 128;
	private static final int SURFACE_TICKS = 20;
	private static final int SURFACE_DISTANCE = 40;
	private static final int SMOKE_DISTANCE = 20;
	/** Thinner smoke is not worth a puff. */
	private static final float SMOKE_SEEN = 0.15F;

	private static final Map<UUID, View> VIEWS = new HashMap<>();

	private static final class View {
		@Nullable ServerLevel level;
		boolean numbers;
		@Nullable HeatViewPayload sent;
		GlowPayload glow = new GlowPayload(new long[0], new byte[0]);
		SurfacesPayload surfaces = SurfacesPayload.none();
		SmokePayload smoke = SmokePayload.none();
		final Long2ObjectOpenHashMap<byte[]> ground = new Long2ObjectOpenHashMap<>();
	}

	private HeatViews() {
	}

	public static void register() {
		ServerPlayNetworking.registerGlobalReceiver(HeatRequestPayload.TYPE, (payload, context) -> {
			View view = view(context.player());
			view.numbers = payload.on();
			view.sent = null;
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> VIEWS.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> VIEWS.clear());
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			HeatLevel heat = HeatField.of(level);

			for (ServerPlayer player : level.players()) {
				if (ServerPlayNetworking.canSend(player, HeatViewPayload.TYPE)) {
					update(level, heat, player);
				}
			}
		});
	}

	private static View view(ServerPlayer player) {
		return VIEWS.computeIfAbsent(player.getUUID(), key -> new View());
	}

	private static void update(ServerLevel level, @Nullable HeatLevel heat, ServerPlayer player) {
		View view = view(player);
		long turn = level.getGameTime() + player.getId();

		// The client forgets everything when it changes the world.
		if (view.level != level) {
			view.level = level;
			view.sent = null;
			view.glow = new GlowPayload(new long[0], new byte[0]);
			view.surfaces = SurfacesPayload.none();
			view.smoke = SmokePayload.none();
			view.ground.clear();
		}

		if (view.numbers && turn % VIEW_TICKS == 0) {
			HeatViewPayload payload = numbers(level, heat, player.blockPosition());

			if (!payload.same(view.sent)) {
				view.sent = payload;
				ServerPlayNetworking.send(player, payload);
			}
		}

		if (heat == null) {
			return;
		}

		if (turn % VIEW_TICKS == 5) {
			GlowPayload glow = glow(heat, player.blockPosition());

			if (!glow.same(view.glow)) {
				view.glow = glow;
				ServerPlayNetworking.send(player, glow);
			}
		}

		if (turn % SURFACE_TICKS == 3) {
			SurfacesPayload surfaces = surfaces(heat, player.blockPosition());

			if (!surfaces.same(view.surfaces)) {
				view.surfaces = surfaces;
				ServerPlayNetworking.send(player, surfaces);
			}
		}

		if (turn % VIEW_TICKS == 2) {
			SmokePayload smoke = smoke(heat, player);

			if (!smoke.same(view.smoke)) {
				view.smoke = smoke;
				ServerPlayNetworking.send(player, smoke);
			}
		}

		if (turn % GROUND_TICKS == 7) {
			ground(level, heat, player, view);
		}
	}

	/** Up to {@link SmokePayload#MOST} points, taken evenly from all the smoke around. */
	private static SmokePayload smoke(HeatLevel heat, ServerPlayer player) {
		record Point(long pos, byte thickness) {
		}

		List<Point> points = new ArrayList<>();
		heat.smoky(player.blockPosition(), SMOKE_DISTANCE, SMOKE_SEEN, (pos, thickness) -> {
			if (pos.closerThan(player.blockPosition(), SMOKE_DISTANCE)) {
				points.add(new Point(pos.asLong(), (byte) Math.round(thickness * SmokePayload.FULL)));
			}
		});
		points.sort(Comparator.comparingLong(Point::pos));
		int count = Math.min(SmokePayload.MOST, points.size());
		long[] positions = new long[count];
		byte[] thickness = new byte[count];

		for (int i = 0; i < count; i++) {
			Point point = points.get((int) ((long) i * points.size() / count));
			positions[i] = point.pos;
			thickness[i] = point.thickness;
		}

		// In steps, so a slow change is not sent all the time.
		double head = heat.smoke(BlockPos.containing(player.getEyePosition()));
		return new SmokePayload(positions, thickness, (byte) (Math.round(head * 20) * (SmokePayload.FULL / 20)));
	}

	private static HeatViewPayload numbers(ServerLevel level, @Nullable HeatLevel heat, BlockPos center) {
		BlockPos corner = center.offset(-HeatViewPayload.RADIUS, -HeatViewPayload.HEIGHT, -HeatViewPayload.RADIUS);
		short[] tenths = new short[HeatViewPayload.SIZE];

		if (level.dimension() == Level.NETHER) {
			int width = 2 * HeatViewPayload.RADIUS + 1;
			double[] lava = NetherClimate.lava(level, corner, width, 2 * HeatViewPayload.HEIGHT + 1, Yearwheel.config().climate);
			BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

			for (int i = 0; i < tenths.length; i++) {
				HeatViewPayload.position(corner, i, cursor);
				int cell = cursor.getX() - corner.getX() + (cursor.getZ() - corner.getZ()) * width + (cursor.getY() - corner.getY()) * width * width;
				tenths[i] = (short) Math.round(lava[cell] * 10);
			}
		} else if (heat != null) {
			// Cells go x, then z, then y, the same here as in the payload.
			double[] closed = ClosedAir.warmth(level, corner, 2 * HeatViewPayload.RADIUS + 1, 2 * HeatViewPayload.HEIGHT + 1);
			BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

			for (int i = 0; i < tenths.length; i++) {
				HeatViewPayload.position(corner, i, cursor);
				tenths[i] = (short) Math.clamp(Math.round((heat.offset(cursor) + closed[i]) * 10), Short.MIN_VALUE, Short.MAX_VALUE);
			}
		}

		return new HeatViewPayload(corner, tenths);
	}

	private static GlowPayload glow(HeatLevel heat, BlockPos center) {
		record Hot(BlockPos pos, double temperature) {
		}

		YearwheelConfig.Heat config = Yearwheel.config().heat;
		List<Hot> hot = new ArrayList<>();
		heat.glowing(center, GLOW_DISTANCE, (pos, temperature) -> hot.add(new Hot(pos, temperature)));
		hot.sort(Comparator.comparingDouble(block -> block.pos.distSqr(center)));
		int count = Math.min(MAX_GLOWING, hot.size());
		long[] positions = new long[count];
		byte[] strengths = new byte[count];

		for (int i = 0; i < count; i++) {
			positions[i] = hot.get(i).pos.asLong();
			// In steps, so a slow change is not sent all the time.
			double share = Math.clamp((hot.get(i).temperature - config.glowAbove) / (config.glowFull - config.glowAbove), 0, 1);
			strengths[i] = (byte) (1 + Math.round(share * 7));
		}

		return new GlowPayload(positions, strengths);
	}

	private static SurfacesPayload surfaces(HeatLevel heat, BlockPos center) {
		record Window(BlockPos pos, byte look) {
		}

		List<BlockPos> water = new ArrayList<>();
		heat.steaming(center, SURFACE_DISTANCE, water::add);
		List<Window> windows = new ArrayList<>();
		double full = Math.max(1, Yearwheel.config().heat.frostFull);
		heat.frosted(center, SURFACE_DISTANCE, (pos, axis, cold) -> {
			// In steps, so a slow change is not sent all the time.
			int thickness = Math.clamp(Math.round(-cold / full * SurfacesPayload.THICKEST), 1, SurfacesPayload.THICKEST);
			windows.add(new Window(pos, (byte) (axis.ordinal() | thickness << 2)));
		});
		water.sort(Comparator.<BlockPos>comparingDouble(pos -> pos.distSqr(center)).thenComparing(BlockPos::asLong));
		windows.sort(Comparator.<Window>comparingDouble(window -> window.pos.distSqr(center)).thenComparing(window -> window.pos.asLong()));
		long[] frost = new long[Math.min(SurfacesPayload.MOST, windows.size())];
		byte[] looks = new byte[frost.length];

		for (int i = 0; i < frost.length; i++) {
			frost[i] = windows.get(i).pos.asLong();
			looks[i] = windows.get(i).look;
		}

		return new SurfacesPayload(water.stream().limit(SurfacesPayload.MOST).mapToLong(BlockPos::asLong).toArray(), frost, looks);
	}

	private static void ground(ServerLevel level, HeatLevel heat, ServerPlayer player, View view) {
		int radius = Yearwheel.config().heat.radiusChunks;
		int centerX = player.chunkPosition().x();
		int centerZ = player.chunkPosition().z();

		for (int x = centerX - radius; x <= centerX + radius; x++) {
			for (int z = centerZ - radius; z <= centerZ + radius; z++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);

				if (chunk == null) {
					continue;
				}

				// Heat that has just begun to form again would wipe a spot the player remembers as green.
				byte[] warmth = warmGround(level, heat, chunk, SectionPos.blockToSectionCoord(player.getBlockY()));
				long key = chunk.getPos().pack();

				if (warmth != null && !Arrays.equals(warmth, view.ground.getOrDefault(key, WarmGroundPayload.COLD))) {
					view.ground.put(key, warmth);
					ServerPlayNetworking.send(player, new WarmGroundPayload(x, z, warmth));
				}
			}
		}
	}

	/** Degrees above the background per column over grass and fields; null while the heat is not known well enough. */
	private static byte @Nullable [] warmGround(ServerLevel level, HeatLevel heat, LevelChunk chunk, int centerY) {
		byte[] warmth = WarmGroundPayload.COLD;
		int radius = Yearwheel.config().heat.radiusSections;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

		for (int y = Math.max(level.getMinSectionY(), centerY - radius); y <= Math.min(level.getMaxSectionY(), centerY + radius); y++) {
			long key = SectionPos.asLong(chunk.getPos().x(), y, chunk.getPos().z());

			if (heat.coveredSteps(key) < heat.stepsPerMinute()) {
				return null;
			}

			LevelChunkSection section = chunk.getSection(level.getSectionIndexFromSectionY(y));

			if (!heat.active(key) || !section.maybeHas(HeatViews::green)) {
				continue;
			}

			for (int cell = 0; cell < 4096; cell++) {
				int inX = cell & 15;
				int inZ = cell >> 4 & 15;

				if (!green(section.getBlockState(inX, cell >> 8, inZ))) {
					continue;
				}

				cursor.set(chunk.getPos().getMinBlockX() + inX, (y << 4) + (cell >> 8), chunk.getPos().getMinBlockZ() + inZ);
				// Warm from above by a fire, or from below by a cellar.
				double offset = Math.max(heat.offset(cursor), heat.offset(cursor.above()));

				if (offset >= 1) {
					if (warmth == WarmGroundPayload.COLD) {
						warmth = new byte[256];
					}

					int column = inZ << 4 | inX;
					warmth[column] = (byte) Math.max(warmth[column], Math.min(60, Math.round(offset / 2) * 2));
				}
			}
		}

		return warmth;
	}

	private static boolean green(BlockState state) {
		return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.FARMLAND);
	}
}
