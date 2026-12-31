package dev.yearwheel.client.heat;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.client.BoxFaces;
import dev.yearwheel.client.glow.GlowRenderer;
import dev.yearwheel.network.SurfacesPayload;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.EntityRenderPipelineVariant;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** What heat does to surfaces: frost on windows, steam over warm water, rain that hisses on glowing stone. */
public final class HeatSurfaces {
	private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "textures/effect/frost.png");
	/**
	 * Drawn before the glass, so it must not write depth: the frame of the window would disappear behind it. The pipelines
	 * that do not are all emissive, so the light of the place goes into the color.
	 */
	private static final RenderType FROST = RenderType.create(
		"yearwheel_frost",
		RenderSetup.builder(stage -> RenderPipelines.entity(new RenderPipelines.EntityParameters(EntityRenderPipelineVariant.EYES, stage)))
			.withTexture("Sampler0", TEXTURE)
			.setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING)
			.sortOnUpload()
			.createRenderSetup()
	);
	private static final RenderStateDataKey<List<Pane>> PANES = RenderStateDataKey.create(() -> "yearwheel frost");

	private static final double STEAM_PER_BLOCK = 0.03;
	private static final double HISS_PER_BLOCK = 0.06;
	private static final int MOST_PARTICLES = 6;

	private static SurfacesPayload surfaces = SurfacesPayload.none();
	private static int hisses;

	private record Pane(BlockPos pos, Direction side, AABB box, int color) {
	}

	private HeatSurfaces() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(SurfacesPayload.TYPE, (payload, context) -> surfaces = payload);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> surfaces = SurfacesPayload.none());
		ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((client, level) -> surfaces = SurfacesPayload.none());
		ClientTickEvents.END_LEVEL_TICK.register(HeatSurfaces::tick);
		LevelExtractionEvents.END_EXTRACTION.register(HeatSurfaces::extract);
		LevelRenderEvents.COLLECT_SUBMITS.register(HeatSurfaces::submit);
	}

	/** For tests. */
	public static int frosted() {
		return surfaces.frost().length;
	}

	public static int steaming() {
		return surfaces.steam().length;
	}

	/** Puffs over glowing blocks in the rain since the start of the game. */
	public static int hisses() {
		return hisses;
	}

	private static void tick(ClientLevel level) {
		if (Minecraft.getInstance().isPaused()) {
			return;
		}

		RandomSource random = level.getRandom();
		long[] steam = surfaces.steam();

		for (int i = count(steam.length * STEAM_PER_BLOCK, random); i > 0; i--) {
			BlockPos pos = BlockPos.of(steam[random.nextInt(steam.length)]);
			level.addParticle(ParticleTypes.CLOUD, pos.getX() + random.nextDouble(), pos.getY() + 1.05, pos.getZ() + random.nextDouble(),
				(random.nextDouble() - 0.5) * 0.02, 0.03 + random.nextDouble() * 0.03, (random.nextDouble() - 0.5) * 0.02);
		}

		List<BlockPos> hot = GlowRenderer.hot();

		if (hot.isEmpty() || !level.isRaining()) {
			return;
		}

		for (int i = count(hot.size() * HISS_PER_BLOCK, random); i > 0; i--) {
			BlockPos above = hot.get(random.nextInt(hot.size())).above();

			if (!level.getBlockState(above).isAir() || level.precipitationAt(above) == Biome.Precipitation.NONE) {
				continue;
			}

			hisses++;

			for (int puff = 0; puff < 3; puff++) {
				level.addParticle(ParticleTypes.CLOUD, above.getX() + random.nextDouble(), above.getY() + 0.05, above.getZ() + random.nextDouble(),
					0, 0.05 + random.nextDouble() * 0.05, 0);
			}

			if (random.nextInt(4) == 0) {
				level.playLocalSound(above, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.12F, 1.8F + random.nextFloat() * 0.6F, false);
			}
		}
	}

	private static int count(double expected, RandomSource random) {
		return Math.min(MOST_PARTICLES, (int) expected + (random.nextDouble() < expected % 1 ? 1 : 0));
	}

	private static void extract(LevelExtractionContext context) {
		List<Pane> panes = new ArrayList<>();
		SurfacesPayload current = surfaces;

		for (int i = 0; i < current.frost().length; i++) {
			BlockPos pos = BlockPos.of(current.frost()[i]);
			BlockState state = context.level().getBlockState(pos);
			Direction.Axis axis = Direction.Axis.VALUES[current.looks()[i] & 3];
			float strength = 0.6F + 0.4F * (current.looks()[i] >> 2) / SurfacesPayload.THICKEST;
			// Light shines through: frost is bright from a dark room by day and from outside by night.
			Direction front = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE);
			int brightest = Math.max(context.level().getMaxLocalRawBrightness(pos.relative(front)), context.level().getMaxLocalRawBrightness(pos.relative(front, -1)));
			float light = 0.15F + 0.85F * brightest / 15;

			// The shape gives a thin pane and a whole block of glass the same treatment.
			for (AABB box : state.getShape(context.level(), pos).toAabbs()) {
				for (Direction.AxisDirection towards : Direction.AxisDirection.values()) {
					Direction side = Direction.fromAxisAndDirection(axis, towards);
					panes.add(new Pane(pos, side, box, ARGB.colorFromFloat(strength, light, light, light)));
				}
			}
		}

		context.levelState().setData(PANES, panes);
	}

	private static void submit(LevelSubmitContext context) {
		List<Pane> panes = context.levelState().getDataOrDefault(PANES, List.of());

		if (panes.isEmpty()) {
			return;
		}

		Vec3 camera = context.levelState().cameraRenderState.pos;
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), FROST, (pose, buffer) -> {
			for (Pane pane : panes) {
				BoxFaces.draw(pose, buffer, pane.side, pane.color, pane.box, pane.box.move(pane.pos.getX() - camera.x, pane.pos.getY() - camera.y, pane.pos.getZ() - camera.z));
			}
		});
	}
}
