package dev.yearwheel.body;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.heat.ClosedAir;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.heat.HeatMaterial;
import dev.yearwheel.heat.Temperatures;
import dev.yearwheel.network.BodyPayload;
import dev.yearwheel.weather.WindModel.Wind;
import dev.yearwheel.weather.Winds;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Body warmth of the players: what they feel, what that does to them and what elytra get from the air below. */
public final class BodyService {
	public static final AttachmentType<BodyState> STATE = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "body"), builder -> builder.persistent(BodyState.CODEC));
	public static final ResourceKey<DamageType> COLD = damage("cold");
	public static final ResourceKey<DamageType> HEAT = damage("heat");
	public static final TagKey<Item> HOT_FOOD = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "hot_food"));
	private static final TagKey<Block> TORCHES = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "heat/torches"));
	public static final Identifier HAZE = Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "heat_haze");
	private static final Identifier SLOW = Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "cold");
	/** Whoever has been told once that armor does not warm. */
	private static final AttachmentType<Boolean> TOLD = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "told_of_lining"), builder -> builder.persistent(Codec.BOOL).copyOnDeath());
	private static final int STEP_TICKS = 5;

	/** Ticks a player has spent cold or hot enough to be hurt, and what the client knows already. */
	private static final Map<UUID, Integer> HURTING = new HashMap<>();
	private static final Map<UUID, BodyPayload> SENT = new HashMap<>();

	private BodyService() {
	}

	private static ResourceKey<DamageType> damage(String name) {
		return ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, name));
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HURTING.clear();
			SENT.clear();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			HURTING.remove(handler.player.getUUID());
			SENT.remove(handler.player.getUUID());
		});
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			for (ServerPlayer player : level.players()) {
				if ((level.getGameTime() + player.getId()) % STEP_TICKS == 0) {
					step(player, STEP_TICKS);
				}
			}
		});
		EntitySleepEvents.STOP_SLEEPING.register((entity, pos) -> {
			if (entity instanceof ServerPlayer player && player.isSleepingLongEnough()) {
				wake(player);
			}
		});
	}

	public static BodyState state(ServerPlayer player) {
		return player.getAttachedOrElse(STATE, BodyState.RESTED);
	}

	public static void set(ServerPlayer player, BodyState state) {
		player.setAttached(STATE, state);
	}

	private static boolean exempt(ServerPlayer player) {
		return !Yearwheel.config().body.enabled || player.isCreative() || player.isSpectator() || !player.isAlive();
	}

	private static BlockPos torso(ServerPlayer player) {
		return BlockPos.containing(player.getX(), player.getY() + Math.min(1, player.getBbHeight() * 0.6), player.getZ());
	}

	/** Moves one player's body on by some ticks. */
	public static void step(ServerPlayer player, int ticks) {
		YearwheelConfig.Body config = Yearwheel.config().body;
		ServerLevel level = player.level();
		BlockPos pos = torso(player);
		double air = Temperatures.at(level, pos);
		BodyState state = state(player);

		if (exempt(player)) {
			state = BodyState.RESTED;
		} else {
			double seconds = ticks / 20.0;
			boolean source = HeatField.offset(level, pos) >= config.sourceAbove;
			double wet = wetness(player, state.wet(), source, air, seconds);
			double meal = Math.max(0, state.meal() - seconds);
			double goal = goal(player, air, wet, meal);
			boolean coldSide = goal < 0 || goal == 0 && state.warmth() < 0;
			double timeConstant = (coldSide ? config.coldSeconds : config.hotSeconds) / (source ? config.sourceSpeed : 1);
			state = new BodyState(BodyModel.approach(state.warmth(), goal, seconds, timeConstant), wet, meal);
		}

		if (!state.equals(BodyState.RESTED) || player.hasAttached(STATE)) {
			set(player, state);
		}

		if (state.warmth() <= -config.chilled) {
			tellOfLining(player);
		}

		slow(player, state.warmth());
		haze(player, state.warmth());
		hurt(player, level, state.warmth(), ticks);
		send(player, new BodyPayload((float) (Math.round(air * 2) / 2.0), Math.round(state.warmth()), state.wet() > 0, (float) lift(player, level)));
	}

	/** The first time somebody gets cold in armor that does not warm: iron and diamond look as if they did. */
	private static void tellOfLining(ServerPlayer player) {
		if (!player.hasAttached(TOLD) && Clothes.unlined(player)) {
			player.setAttached(TOLD, true);
			player.sendSystemMessage(Component.translatable("yearwheel.unlined.hint").withStyle(ChatFormatting.AQUA));
		}
	}

	/** Where the body of a player is heading right now. */
	private static double goal(ServerPlayer player, double air, double wet, double meal) {
		YearwheelConfig.Body config = Yearwheel.config().body;

		double goal = BodyModel.goal(felt(player, air, wet, meal), config);
		return player.level().dimension() == Level.NETHER && player.hasEffect(MobEffects.FIRE_RESISTANCE) ? Math.min(0, goal) : goal;
	}

	/** Temperature as the player feels it: air, sun, clothes, a torch, wet clothes and a hot meal. */
	public static double felt(ServerPlayer player, double air, double wet, double meal) {
		YearwheelConfig.Body config = Yearwheel.config().body;
		ServerLevel level = player.level();
		// Nobody has to undress on the way through a portal: in the Nether clothes only count against the cold.
		boolean dressed = level.dimension() != Level.NETHER || air < config.comfortFrom;
		double felt = air + (dressed ? Math.min(Clothes.warmth(player, config), level.dimension() == Level.NETHER ? config.comfortFrom - air : Double.MAX_VALUE) : 0);

		if (level.isBrightOutside() && !level.isRaining() && level.canSeeSky(torso(player))) {
			ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
			felt += BodyModel.sun(air, !head.isEmpty(), Clothes.warmth(head, EquipmentSlot.HEAD, config), config);
		}

		for (InteractionHand hand : InteractionHand.values()) {
			if (player.getItemInHand(hand).getItem() instanceof BlockItem item && item.getBlock().defaultBlockState().is(TORCHES)) {
				felt += config.torch;
				break;
			}
		}

		if (wet > 0) {
			felt -= config.wet;
		}

		if (player.onGround() && !player.isPassenger()) {
			felt += floor(player, config);
		}

		felt += wind(player, air);
		return meal > 0 ? felt + config.hotFoodDegrees : felt;
	}

	private static double wind(ServerPlayer player, double air) {
		ServerLevel level = player.level();
		BlockPos pos = torso(player);
		Wind wind = Winds.at(level, pos);

		if (wind.strength() <= 0) {
			return 0;
		}

		double open = 1 - ClosedAir.shade(level, pos);

		if (open <= 0) {
			return 0;
		}

		YearwheelConfig config = Yearwheel.config();
		// What the weather takes here beyond the cold of plain rain or snow is the wind of a blizzard.
		double weather = WorldClimate.ambient(level, pos, SeasonService.ticks(level.getServer()), config).feltWeather();
		double inAir = Math.max(0, level.getRainLevel(1) * config.climate.rain - weather) * open;
		return BodyModel.wind(air, wind.strength(), open * Winds.reaches(level, pos, wind, true), Winds.severity(level) * config.weather.severeChill, inAir, config.body);
	}

	/** What the block under the feet adds. */
	private static double floor(ServerPlayer player, YearwheelConfig.Body config) {
		ServerLevel level = player.level();
		BlockPos pos = player.getOnPos();
		BlockState state = level.getBlockState(pos);
		byte material = HeatField.material(state);
		double conducts = material == HeatMaterial.METAL || HeatMaterial.isCopper(material) ? 1
			: material == HeatMaterial.STONE || state.is(BlockTags.ICE) ? config.coldStoneShare : 0;
		double fromSources = HeatField.offset(level, pos);
		boolean boots = !player.getItemBySlot(EquipmentSlot.FEET).isEmpty();
		return BodyModel.floor(conducts, Temperatures.background(level, pos) + fromSources, fromSources, boots, config);
	}

	private static double wetness(ServerPlayer player, double wet, boolean source, double air, double seconds) {
		YearwheelConfig.Body config = Yearwheel.config().body;

		if (player.isInWater()) {
			// A hot spring leaves nobody cold: being warmed there is the point of it. Water that is only as warm as the summer
			// around it still cools.
			return source && air >= config.warmWater ? 0 : config.drySeconds;
		}

		if (player.isInWaterOrRain()) {
			return Math.min(config.drySeconds, wet + seconds * config.drySeconds / config.soakSeconds);
		}

		return Math.max(0, wet - seconds * (source ? config.fireDries : 1));
	}

	private static void slow(ServerPlayer player, double warmth) {
		YearwheelConfig.Body config = Yearwheel.config().body;
		AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		double slow = warmth <= -config.freezing ? config.freezingSlow : warmth <= -config.chilled ? config.chilledSlow : 0;

		if (speed == null) {
			return;
		}

		if (slow == 0) {
			speed.removeModifier(SLOW);
		} else {
			AttributeModifier current = speed.getModifier(SLOW);

			if (current == null || current.amount() != -slow) {
				speed.addOrUpdateTransientModifier(new AttributeModifier(SLOW, -slow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		}
	}

	/** The air shimmers in front of an overheated player. */
	private static void haze(ServerPlayer player, double warmth) {
		if (warmth >= Yearwheel.config().body.overheated) {
			player.addPostEffect(HAZE);
		} else {
			player.removePostEffect(HAZE);
		}
	}

	/** None on peaceful, down to half health on easy; on normal and hard cold and heat kill. */
	private static void hurt(ServerPlayer player, ServerLevel level, double warmth, int ticks) {
		YearwheelConfig.Body config = Yearwheel.config().body;
		boolean cold = warmth <= -config.freezing;
		boolean nether = level.dimension() == Level.NETHER;
		boolean hot = warmth >= config.scorching && (!nether || config.netherDamage);

		if ((!cold && !hot) || player.isSleeping() || exempt(player) || config.damage <= 0
			|| player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) < config.graceMinutes * 1200) {
			HURTING.remove(player.getUUID());
			return;
		}

		int spent = HURTING.merge(player.getUUID(), ticks, Integer::sum);

		double interval = BodyModel.hurtSeconds(warmth, cold ? config.freezing : config.scorching,
			cold ? config.freezingHurtSeconds : nether ? config.netherHurtSeconds : config.scorchingHurtSeconds);

		if (spent < interval * 20) {
			return;
		}

		HURTING.put(player.getUUID(), 0);
		Difficulty difficulty = level.getDifficulty();
		// Powder snow and the freezing effect already hurt on their own.
		boolean frozenAlready = cold && player.isFullyFrozen() && player.canFreeze();

		if (hot && nether && player.getHealth() - config.damage < config.netherLeast) {
			return;
		}

		if (!frozenAlready && difficulty != Difficulty.PEACEFUL && (difficulty != Difficulty.EASY || player.getHealth() > 10)) {
			player.hurtServer(level, level.damageSources().source(cold ? COLD : HEAT), (float) config.damage);
		}
	}

	/** Upward speed per tick for elytra: the warmest air below lifts, ice below pulls down a little. */
	public static double lift(ServerPlayer player, ServerLevel level) {
		YearwheelConfig.Body config = Yearwheel.config().body;

		if (!config.enabled || !player.isFallFlying()) {
			return 0;
		}

		double warmest = 0;
		BlockPos.MutableBlockPos pos = player.blockPosition().mutable();

		for (int depth = 0; depth <= config.liftReach; depth++, pos.move(0, -1, 0)) {
			if (!level.isInsideBuildHeight(pos.getY()) || !level.isLoaded(pos)) {
				break;
			}

			BlockState state = level.getBlockState(pos);
			warmest = Math.max(warmest, HeatField.offset(level, pos));

			if (!state.getCollisionShape(level, pos).isEmpty() || !state.getFluidState().isEmpty()) {
				if (warmest < config.liftFrom && state.is(BlockTags.ICE)) {
					return -config.iceSink;
				}

				break;
			}
		}

		return BodyModel.lift(warmest, config);
	}

	private static void send(ServerPlayer player, BodyPayload payload) {
		if (!payload.equals(SENT.get(player.getUUID())) && ServerPlayNetworking.canSend(player, BodyPayload.TYPE)) {
			SENT.put(player.getUUID(), payload);
			ServerPlayNetworking.send(player, payload);
		}
	}

	/** After a meal or a drink. */
	public static void consumed(ServerPlayer player, ItemStack stack) {
		YearwheelConfig.Body config = Yearwheel.config().body;

		if (exempt(player)) {
			return;
		}

		BodyState state = state(player);

		if (stack.is(Items.POTION) && stack.get(DataComponents.POTION_CONTENTS) != null && stack.get(DataComponents.POTION_CONTENTS).is(Potions.WATER)) {
			if (state.warmth() > 0) {
				set(player, state.withWarmth(Math.max(0, state.warmth() - config.waterCools)));
			}
		} else if (stack.is(HOT_FOOD)) {
			double warmth = state.warmth() < 0 ? Math.min(0, state.warmth() + config.hotFood) : state.warmth();
			set(player, new BodyState(warmth, state.wet(), config.hotFoodSeconds));
		}
	}

	/** A night in a cold place shows in the morning. It never hurts by itself. */
	public static void wake(ServerPlayer player) {
		YearwheelConfig.Body config = Yearwheel.config().body;

		if (!config.coldSleep || exempt(player)) {
			return;
		}

		BodyState state = state(player);
		double goal = goal(player, Temperatures.at(player.level(), torso(player)), state.wet(), state.meal());

		if (goal < 0) {
			set(player, state.withWarmth(Math.min(state.warmth(), Math.max(goal, config.sleepFloor))));
		}
	}

	/** Whether the heat wears a player out faster. */
	public static boolean overheated(ServerPlayer player) {
		return Yearwheel.config().body.enabled && state(player).warmth() >= Yearwheel.config().body.overheated;
	}
}
