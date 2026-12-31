package dev.yearwheel.client.heat;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.yearwheel.ModItems;
import dev.yearwheel.client.YearwheelClient;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.client.ClientSeason;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.network.HeatRequestPayload;
import dev.yearwheel.network.HeatViewPayload;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Numbers in the world: a key shows the temperature of every block of air around the player, a thermometer in the hand
 * shows it on the surfaces of the blocks and for the block in sight.
 */
public final class TemperatureOverlay {
	/** Farther numbers would only cover the nearer ones. */
	private static final double AIR_DISTANCE = 5.5;
	private static final double SURFACE_DISTANCE = 5.5;
	private static final double FULL_DISTANCE = 2.5;
	/** Numbers right in front of the eyes hide the view. */
	private static final double NEAREST = 0.9;
	private static final float SCALE = 0.0145F;
	private static final int UPDATE_TICKS = 5;

	private static final KeyMapping KEY = new KeyMapping("key.yearwheel.air_temperatures", InputConstants.KEY_H,
		YearwheelClient.KEYS);
	private static final RenderStateDataKey<List<Label>> LABELS = RenderStateDataKey.create(() -> "yearwheel temperatures");

	private static boolean air;
	private static boolean thermometer;
	private static boolean requested;
	private static @Nullable HeatViewPayload view;
	private static List<Label> labels = List.of();

	private record Label(Vec3 pos, FormattedCharSequence text, int width, int color) {
	}

	private TemperatureOverlay() {
	}

	public static void register() {
		WarmGround.register();
		KeyMappingHelper.registerKeyMapping(KEY);
		HeatField.setClient(TemperatureOverlay::offset);
		ClientPlayNetworking.registerGlobalReceiver(HeatViewPayload.TYPE, (payload, context) -> view = payload);
		ClientTickEvents.END_CLIENT_TICK.register(TemperatureOverlay::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			requested = false;
			view = null;
			labels = List.of();
		});
		// The numbers of the world before mean nothing here, the server sends new ones.
		ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((minecraft, level) -> {
			view = null;
			labels = List.of();
		});
		LevelExtractionEvents.END_EXTRACTION.register(TemperatureOverlay::extract);
		LevelRenderEvents.COLLECT_SUBMITS.register(TemperatureOverlay::submit);
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "thermometer"),
			TemperatureOverlay::aim);
	}

	/** Numbers of the last update, for tests. */
	public static int count() {
		return labels.size();
	}

	private static double offset(BlockPos pos) {
		HeatViewPayload current = view;
		int index = current == null ? -1 : current.index(pos);
		return index >= 0 ? current.tenths()[index] / 10.0 : WarmGround.at(pos);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		ClientLevel level = minecraft.level;

		if (player == null || level == null) {
			return;
		}

		boolean server = ClientPlayNetworking.canSend(HeatRequestPayload.TYPE);

		while (KEY.consumeClick()) {
			if (!server) {
				player.sendOverlayMessage(Component.translatable("yearwheel.numbers.no_server"));
				continue;
			}

			air = !air;
			player.sendOverlayMessage(Component.translatable(air ? "yearwheel.numbers.on" : "yearwheel.numbers.off"));
		}

		thermometer = server && (player.getMainHandItem().is(ModItems.THERMOMETER) || player.getOffhandItem().is(ModItems.THERMOMETER));
		boolean wanted = server && (air || thermometer);

		if (wanted != requested) {
			requested = wanted;

			if (server) {
				ClientPlayNetworking.send(new HeatRequestPayload(wanted));
			}

			view = null;
		}

		if (!wanted || view == null || ClientSeason.calendarTicks() < 0) {
			labels = List.of();
		} else if (level.getGameTime() % UPDATE_TICKS == 0 || labels.isEmpty()) {
			labels = collect(minecraft, level, player.getEyePosition());
		}
	}

	private static List<Label> collect(Minecraft minecraft, ClientLevel level, Vec3 eye) {
		List<Label> result = new ArrayList<>();
		int reach = (int) Math.ceil(Math.max(AIR_DISTANCE, SURFACE_DISTANCE));
		BlockPos center = BlockPos.containing(eye);

		for (BlockPos pos : BlockPos.betweenClosed(center.offset(-reach, -reach, -reach), center.offset(reach, reach, reach))) {
			double distance = Vec3.atCenterOf(pos).distanceTo(eye);

			if (distance > reach) {
				continue;
			}

			BlockState state = level.getBlockState(pos);
			// Grass, torches and the like stand in the air of their cell.
			boolean open = state.getFluidState().isEmpty() && state.getCollisionShape(level, pos).isEmpty();

			if (open) {
				if (air && distance <= AIR_DISTANCE) {
					result.add(label(minecraft.font, Vec3.atCenterOf(pos), temperature(level, pos)));
				}
			} else if (thermometer && distance <= SURFACE_DISTANCE) {
				Direction side = visibleSide(level, pos, eye);

				if (side != null) {
					Vec3 at = Vec3.atCenterOf(pos).add(side.getUnitVec3().scale(0.56));
					result.add(label(minecraft.font, at, temperature(level, pos)));
				}
			}
		}

		return result;
	}

	/** The open side of a block that faces the player most. */
	private static @Nullable Direction visibleSide(ClientLevel level, BlockPos pos, Vec3 eye) {
		Vec3 towards = eye.subtract(Vec3.atCenterOf(pos));
		Direction best = null;
		double most = 0.5;

		for (Direction side : Direction.values()) {
			double facing = towards.dot(side.getUnitVec3());

			if (facing > most && !level.getBlockState(pos.relative(side)).canOcclude()) {
				most = facing;
				best = side;
			}
		}

		return best;
	}

	private static double temperature(ClientLevel level, BlockPos pos) {
		return WorldClimate.ambient(level, pos, ClientSeason.calendarTicks(), ClientSeason.config()).total() + offset(pos);
	}

	private static Label label(Font font, Vec3 pos, double temperature) {
		FormattedCharSequence text = FormattedCharSequence.forward(Yearwheel.config().hud.number(temperature), net.minecraft.network.chat.Style.EMPTY);
		return new Label(pos, text, font.width(text), HeatColors.of(temperature));
	}

	private static void extract(LevelExtractionContext context) {
		context.levelState().setData(LABELS, Minecraft.getInstance().gui.hud.isHidden() ? List.of() : labels);
	}

	private static void submit(LevelSubmitContext context) {
		CameraRenderState camera = context.levelState().cameraRenderState;
		PoseStack poseStack = context.poseStack();

		for (Label label : context.levelState().getDataOrDefault(LABELS, List.of())) {
			double distance = label.pos.distanceTo(camera.pos);

			if (distance < NEAREST) {
				continue;
			}

			// Nearer numbers stand out, farther ones fade into the background.
			double fade = Math.clamp(1 - (distance - FULL_DISTANCE) / (AIR_DISTANCE + 1 - FULL_DISTANCE), 0.12, 1);
			int color = ARGB.color((float) fade, label.color);
			poseStack.pushPose();
			poseStack.translate(label.pos.x - camera.pos.x, label.pos.y - camera.pos.y, label.pos.z - camera.pos.z);
			poseStack.rotate(camera.orientation);
			poseStack.scale(SCALE, -SCALE, SCALE);
			context.submitNodeCollector().submitText(poseStack, -label.width / 2.0F, -4, label.text, true, Font.DisplayMode.NORMAL,
				LightCoordsUtil.FULL_BRIGHT, color, 0, 0);
			poseStack.popPose();
		}
	}

	/** The block in sight, under the crosshair. */
	private static void aim(GuiGraphicsExtractor graphics) {
		Minecraft minecraft = Minecraft.getInstance();

		if (!thermometer || view == null || minecraft.level == null || ClientSeason.calendarTicks() < 0
			|| !(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
			return;
		}

		double temperature = temperature(minecraft.level, hit.getBlockPos());
		String text = Yearwheel.config().hud.degrees(temperature);
		int x = graphics.guiWidth() / 2;
		int y = graphics.guiHeight() / 2 + 12;
		int half = minecraft.font.width(text) / 2;
		graphics.fill(x - half - 4, y - 3, x + half + 4, y + 10, 0x90000000);
		graphics.centeredText(minecraft.font, text, x, y, HeatColors.of(temperature));
	}
}
