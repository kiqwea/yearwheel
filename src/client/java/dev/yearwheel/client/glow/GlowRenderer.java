package dev.yearwheel.client.glow;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.client.BoxFaces;
import dev.yearwheel.network.GlowPayload;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.EntityRenderPipelineVariant;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Draws an emissive layer over hot blocks. It goes through the vanilla submit queue, so it works the same on Vulkan and
 * OpenGL and does not depend on who draws the terrain.
 */
public final class GlowRenderer {
	private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "textures/effect/glow.png");
	/** Same pipeline as glowing mob eyes, plus a depth offset so the layer never fights with the block face under it. */
	private static final RenderType GLOW = RenderType.create(
		"yearwheel_glow",
		RenderSetup.builder(stage -> RenderPipelines.entity(new RenderPipelines.EntityParameters(EntityRenderPipelineVariant.EYES, stage)))
			.withTexture("Sampler0", TEXTURE)
			.setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING)
			.sortOnUpload()
			.createRenderSetup()
	);
	private static final RenderStateDataKey<List<Face>> FACES = RenderStateDataKey.create(() -> "yearwheel glow faces");
	/** Hot blocks near the player and how strongly they glow, 0 to 1. */
	private static Map<BlockPos, Float> hotBlocks = Map.of();
	private static List<BlockPos> hotList = List.of();

	private GlowRenderer() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(GlowPayload.TYPE, (payload, context) -> {
			Map<BlockPos, Float> blocks = new HashMap<>();

			for (int i = 0; i < payload.positions().length; i++) {
				blocks.put(BlockPos.of(payload.positions()[i]), (float) payload.strengths()[i] / GlowPayload.FULL);
			}

			set(blocks);
		});
		ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((minecraft, level) -> set(Map.of()));
		LevelExtractionEvents.END_EXTRACTION.register(GlowRenderer::extract);
		LevelRenderEvents.COLLECT_SUBMITS.register(GlowRenderer::submit);
		ClientPlayConnectionEvents.DISCONNECT.register((listener, minecraft) -> set(Map.of()));
	}

	private static void set(Map<BlockPos, Float> blocks) {
		hotBlocks = blocks;
		hotList = List.copyOf(blocks.keySet());
	}

	/** Blocks that glow at the moment, for tests. */
	public static int count() {
		return hotBlocks.size();
	}

	/** Blocks that glow at the moment. */
	public static List<BlockPos> hot() {
		return hotList;
	}

	private static void extract(LevelExtractionContext context) {
		List<Face> faces = new ArrayList<>();

		for (var hot : hotBlocks.entrySet()) {
			BlockPos pos = hot.getKey();
			var state = context.level().getBlockState(pos);

			// Dull red at first, brighter with the heat.
			float strength = 0.25F + 0.75F * hot.getValue();
			int color = ARGB.colorFromFloat(1, strength, strength, strength);

			// The layer has the shape of the block under it: stairs and slabs are a few boxes, most blocks a single one.
			for (AABB box : state.getShape(context.level(), pos).toAabbs()) {
				for (Direction side : Direction.values()) {
					if (!BoxFaces.atEdge(box, side) || Block.shouldRenderFace(state, context.level().getBlockState(pos.relative(side)), side)) {
						faces.add(new Face(pos, side, box, color));
					}
				}
			}
		}

		context.levelState().setData(FACES, faces);
	}

	private static void submit(LevelSubmitContext context) {
		List<Face> faces = context.levelState().getDataOrDefault(FACES, List.of());

		if (faces.isEmpty()) {
			return;
		}

		Vec3 camera = context.levelState().cameraRenderState.pos;
		PoseStack poseStack = context.poseStack();
		context.submitNodeCollector().submitCustomGeometry(poseStack, GLOW, (pose, buffer) -> {
			for (Face face : faces) {
				BoxFaces.draw(pose, buffer, face.side, face.color, face.box,
					face.box.move(face.pos.getX() - camera.x, face.pos.getY() - camera.y, face.pos.getZ() - camera.z));
			}
		});
	}

	private record Face(BlockPos pos, Direction side, AABB box, int color) {
	}
}
