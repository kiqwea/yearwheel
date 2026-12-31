package dev.yearwheel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.AABB;

/** Sides of the boxes a block is made of, for layers over its surface. */
public final class BoxFaces {
	private BoxFaces() {
	}

	/** Whether a side of a box lies on the edge of its block, where a neighbour may hide it. */
	public static boolean atEdge(AABB box, Direction side) {
		return side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? box.max(side.getAxis()) >= 1 : box.min(side.getAxis()) <= 0;
	}

	/**
	 * One side of a box, counterclockwise from outside. The texture lies still in the block, so boxes show their part of it.
	 *
	 * @param box inside of its block
	 * @param at  the same box as seen from the camera
	 */
	public static void draw(PoseStack.Pose pose, VertexConsumer buffer, Direction side, int color, AABB box, AABB at) {
		switch (side) {
			case NORTH -> {
				vertex(pose, buffer, side, color, at.maxX, at.minY, at.minZ, box.maxX, 1 - box.minY);
				vertex(pose, buffer, side, color, at.minX, at.minY, at.minZ, box.minX, 1 - box.minY);
				vertex(pose, buffer, side, color, at.minX, at.maxY, at.minZ, box.minX, 1 - box.maxY);
				vertex(pose, buffer, side, color, at.maxX, at.maxY, at.minZ, box.maxX, 1 - box.maxY);
			}
			case SOUTH -> {
				vertex(pose, buffer, side, color, at.minX, at.minY, at.maxZ, box.minX, 1 - box.minY);
				vertex(pose, buffer, side, color, at.maxX, at.minY, at.maxZ, box.maxX, 1 - box.minY);
				vertex(pose, buffer, side, color, at.maxX, at.maxY, at.maxZ, box.maxX, 1 - box.maxY);
				vertex(pose, buffer, side, color, at.minX, at.maxY, at.maxZ, box.minX, 1 - box.maxY);
			}
			case WEST -> {
				vertex(pose, buffer, side, color, at.minX, at.minY, at.minZ, box.minZ, 1 - box.minY);
				vertex(pose, buffer, side, color, at.minX, at.minY, at.maxZ, box.maxZ, 1 - box.minY);
				vertex(pose, buffer, side, color, at.minX, at.maxY, at.maxZ, box.maxZ, 1 - box.maxY);
				vertex(pose, buffer, side, color, at.minX, at.maxY, at.minZ, box.minZ, 1 - box.maxY);
			}
			case EAST -> {
				vertex(pose, buffer, side, color, at.maxX, at.minY, at.maxZ, box.maxZ, 1 - box.minY);
				vertex(pose, buffer, side, color, at.maxX, at.minY, at.minZ, box.minZ, 1 - box.minY);
				vertex(pose, buffer, side, color, at.maxX, at.maxY, at.minZ, box.minZ, 1 - box.maxY);
				vertex(pose, buffer, side, color, at.maxX, at.maxY, at.maxZ, box.maxZ, 1 - box.maxY);
			}
			case DOWN -> {
				vertex(pose, buffer, side, color, at.minX, at.minY, at.minZ, box.minX, box.minZ);
				vertex(pose, buffer, side, color, at.maxX, at.minY, at.minZ, box.maxX, box.minZ);
				vertex(pose, buffer, side, color, at.maxX, at.minY, at.maxZ, box.maxX, box.maxZ);
				vertex(pose, buffer, side, color, at.minX, at.minY, at.maxZ, box.minX, box.maxZ);
			}
			case UP -> {
				vertex(pose, buffer, side, color, at.minX, at.maxY, at.maxZ, box.minX, box.maxZ);
				vertex(pose, buffer, side, color, at.maxX, at.maxY, at.maxZ, box.maxX, box.maxZ);
				vertex(pose, buffer, side, color, at.maxX, at.maxY, at.minZ, box.maxX, box.minZ);
				vertex(pose, buffer, side, color, at.minX, at.maxY, at.minZ, box.minX, box.minZ);
			}
		}
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, Direction side, int color, double x, double y, double z, double u, double v) {
		buffer.addVertex(pose, (float) x, (float) y, (float) z)
			.setColor(color)
			.setUv((float) u, (float) v)
			.setOverlay(OverlayTexture.NO_OVERLAY)
			.setLight(LightCoordsUtil.FULL_BRIGHT)
			.setNormal(pose, side.getUnitVec3f());
	}
}
