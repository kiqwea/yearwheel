package dev.yearwheel.test;

import com.mojang.authlib.GameProfile;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.body.BodyService;
import dev.yearwheel.body.BodyState;
import dev.yearwheel.body.Lining;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.stats.Stats;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.GameType;

/** The player of section 6: the lining and what a body does. */
public final class BodyGameTest {
	/** Slot 9 of the player's menu is the first of the main inventory. */
	private static final int FIRST = 9;
	private static final int RIGHT = 1;
	private static final int LEFT = 0;

	@GameTest
	public void liningGoesInAndComesOut(GameTestHelper helper) {
		ServerPlayer player = join(helper);
		AbstractContainerMenu menu = player.inventoryMenu;
		ItemStack leather = dyed(Items.LEATHER_CHESTPLATE, 0x123456);
		leather.setDamageValue(7);
		menu.getSlot(FIRST).set(new ItemStack(Items.IRON_CHESTPLATE));
		menu.setCarried(leather.copy());
		menu.clicked(FIRST, RIGHT, ContainerInput.PICKUP, player);
		check(helper, menu.getCarried().isEmpty(), "the leather stays on the cursor");
		check(helper, menu.getSlot(FIRST).getItem().has(Lining.COMPONENT), "the armor has no lining");

		menu.clicked(FIRST, RIGHT, ContainerInput.PICKUP, player);
		check(helper, ItemStack.matches(menu.getCarried(), leather), "what comes out is not what went in: " + menu.getCarried());
		check(helper, !menu.getSlot(FIRST).getItem().has(Lining.COMPONENT), "the lining is still inside");

		// Another slot, leather itself and more than one click in a row.
		menu.setCarried(ItemStack.EMPTY);
		menu.getSlot(FIRST).set(new ItemStack(Items.IRON_BOOTS));
		menu.setCarried(leather.copy());
		menu.clicked(FIRST, RIGHT, ContainerInput.PICKUP, player);
		check(helper, !menu.getCarried().has(Lining.COMPONENT) && !armorLined(menu), "a chestplate went into boots");

		menu.setCarried(dyed(Items.LEATHER_CHESTPLATE, 1));
		menu.getSlot(FIRST).set(new ItemStack(Items.LEATHER_CHESTPLATE));
		menu.clicked(FIRST, RIGHT, ContainerInput.PICKUP, player);
		check(helper, !armorLined(menu), "leather was lined with leather");

		// A second piece changes places with the first.
		menu.getSlot(FIRST).set(new ItemStack(Items.DIAMOND_CHESTPLATE));
		menu.setCarried(dyed(Items.LEATHER_CHESTPLATE, 2));
		menu.clicked(FIRST, RIGHT, ContainerInput.PICKUP, player);
		menu.setCarried(dyed(Items.LEATHER_CHESTPLATE, 3));
		menu.clicked(FIRST, RIGHT, ContainerInput.PICKUP, player);
		check(helper, color(menu.getCarried()) == 2, "the first lining did not come back: " + menu.getCarried());
		check(helper, color(menu.getSlot(FIRST).getItem().get(Lining.COMPONENT).create()) == 3, "the second lining is not inside");
		leave(helper, player);
		helper.succeed();
	}

	/** Thousands of clicks of every kind, as a laggy or a hostile client might send them: nothing appears or vanishes. */
	@GameTest
	public void noClicksDuplicateALining(GameTestHelper helper) {
		ServerPlayer player = join(helper);
		AbstractContainerMenu menu = player.inventoryMenu;

		for (int i = 0; i < 4; i++) {
			menu.getSlot(FIRST + i).set(dyed(Items.LEATHER_CHESTPLATE, 10 + i));
			menu.getSlot(FIRST + 4 + i).set(new ItemStack(Items.IRON_CHESTPLATE));
		}

		Random random = new Random(1);
		ContainerInput[] inputs = {ContainerInput.PICKUP, ContainerInput.PICKUP, ContainerInput.PICKUP, ContainerInput.QUICK_MOVE,
			ContainerInput.SWAP, ContainerInput.PICKUP_ALL, ContainerInput.CLONE};
		// The crafting grid, the armor, the main inventory, the hotbar and the other hand.
		int slots = menu.slots.size();

		for (int click = 0; click < 20000; click++) {
			ContainerInput input = inputs[random.nextInt(inputs.length)];
			int button = input == ContainerInput.SWAP ? random.nextInt(9) : random.nextInt(2);
			menu.clicked(1 + random.nextInt(slots - 1), button, input, player);
			int leather = leather(menu);
			check(helper, leather == 4, "after click " + click + " (" + input + ") there are " + leather + " leather chestplates");
		}

		leave(helper, player);
		helper.succeed();
	}

	@GameTest
	public void brokenArmorGivesTheLiningBack(GameTestHelper helper) {
		ServerPlayer player = join(helper);
		player.setItemSlot(EquipmentSlot.CHEST, lined(Items.IRON_CHESTPLATE, Items.LEATHER_CHESTPLATE));
		player.getItemBySlot(EquipmentSlot.CHEST).hurtAndBreak(10000, player, EquipmentSlot.CHEST);
		check(helper, player.getItemBySlot(EquipmentSlot.CHEST).isEmpty(), "the armor did not break");
		check(helper, player.getInventory().countItem(Items.LEATHER_CHESTPLATE) == 1, "the lining did not come back exactly once");

		var zombie = helper.spawn(EntityTypes.HUSK, new BlockPos(1, 2, 1));
		zombie.setItemSlot(EquipmentSlot.FEET, lined(Items.IRON_BOOTS, Items.LEATHER_BOOTS));
		zombie.getItemBySlot(EquipmentSlot.FEET).hurtAndBreak(10000, zombie, EquipmentSlot.FEET);
		List<ItemEntity> dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class, zombie.getBoundingBox().inflate(4),
			item -> item.getItem().is(Items.LEATHER_BOOTS));
		check(helper, dropped.size() == 1, "a mob dropped " + dropped.size() + " linings");
		leave(helper, player);
		helper.succeed();
	}

	/** Ways a lined piece could be used up: the grid, a furnace, a brewing stand, a trade. */
	@GameTest
	public void nothingUsesUpALining(GameTestHelper helper) {
		ServerPlayer player = join(helper);
		AbstractContainerMenu menu = player.inventoryMenu;
		// Slot 0 is the result, 1 and 2 are cells of the crafting grid.
		menu.getSlot(1).set(new ItemStack(Items.IRON_CHESTPLATE));
		menu.getSlot(2).set(new ItemStack(Items.IRON_CHESTPLATE));
		menu.slotsChanged(player.getInventory());
		menu.slotsChanged(menu.getSlot(1).container);
		check(helper, !menu.getSlot(0).getItem().isEmpty(), "two chestplates cannot be repaired in the grid");
		menu.setCarried(new ItemStack(Items.LEATHER_CHESTPLATE));
		menu.clicked(1, RIGHT, ContainerInput.PICKUP, player);
		check(helper, menu.getSlot(1).getItem().has(Lining.COMPONENT), "no lining in the grid");
		check(helper, menu.getSlot(0).getItem().isEmpty(), "the old result can still be taken");

		ItemStack iron = lined(Items.IRON_CHESTPLATE, Items.LEATHER_CHESTPLATE);
		var level = helper.getLevel();
		var recipes = level.getServer().getRecipeManager();
		var input = new net.minecraft.world.item.crafting.SingleRecipeInput(iron);
		check(helper, recipes.getRecipeFor(net.minecraft.world.item.crafting.RecipeType.SMELTING, input, level).isEmpty(), "a furnace takes lined armor");
		var plain = new net.minecraft.world.item.crafting.SingleRecipeInput(new ItemStack(Items.IRON_CHESTPLATE));
		check(helper, recipes.getRecipeFor(net.minecraft.world.item.crafting.RecipeType.SMELTING, plain, level).isPresent(), "a furnace takes no armor at all");
		var trade = new net.minecraft.world.item.trading.ItemCost(Items.IRON_CHESTPLATE);
		check(helper, !trade.test(iron) && trade.test(new ItemStack(Items.IRON_CHESTPLATE)), "a villager takes lined armor");
		menu.setCarried(ItemStack.EMPTY);
		leave(helper, player);
		helper.succeed();
	}

	@GameTest
	public void liningProtectsFromPowderSnow(GameTestHelper helper) {
		ServerPlayer player = join(helper);
		player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
		check(helper, player.canFreeze(), "bare iron protects");
		player.setItemSlot(EquipmentSlot.CHEST, lined(Items.IRON_CHESTPLATE, Items.LEATHER_CHESTPLATE));
		check(helper, !player.canFreeze(), "a lining does not protect");
		// A little more than the 7 degrees: the wind bites harder in colder air.
		double colder = BodyService.felt(player, 0, 0, 0) - BodyService.felt(player, -7, 0, 0);
		check(helper, colder >= 7 && colder < 8, "felt temperature does not follow the air: " + colder);
		double with = BodyService.felt(player, 0, 0, 0);
		player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
		check(helper, Math.abs(with - BodyService.felt(player, 0, 0, 0) - 7) < 1e-9, "a lining is not worth its 7 degrees");
		leave(helper, player);
		helper.succeed();
	}

	@GameTest
	public void foodWarmsAndWaterCools(GameTestHelper helper) {
		ServerPlayer player = join(helper);
		BodyService.set(player, new BodyState(-60, 0, 0));
		BodyService.consumed(player, new ItemStack(Items.RABBIT_STEW));
		check(helper, BodyService.state(player).warmth() == -35 && BodyService.state(player).meal() > 0, "stew: " + BodyService.state(player));
		BodyService.set(player, new BodyState(50, 0, 0));
		ItemStack water = new ItemStack(Items.POTION);
		water.set(DataComponents.POTION_CONTENTS, new PotionContents(Potions.WATER));
		water.finishUsingItem(helper.getLevel(), player);
		check(helper, BodyService.state(player).warmth() == 30, "water: " + BodyService.state(player));
		leave(helper, player);
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void freezingSlowsAndHurts(GameTestHelper helper) {
		ServerPlayer player = join(helper);
		Difficulty difficulty = helper.getLevel().getDifficulty();
		helper.getLevel().getServer().setDifficulty(Difficulty.NORMAL, true);
		double speed = player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);

		// A new player cannot be hurt for the first moments.
		helper.runAfterDelay(80, () -> {
			BodyService.set(player, new BodyState(-90, 0, 0));
			float health = player.getHealth();
			BodyService.step(player, 80);
			check(helper, player.getHealth() == health, "a player who has just begun was hurt");
			player.getStats().setValue(player, Stats.CUSTOM.get(Stats.PLAY_TIME), 20 * 60 * 20);
			// On normal the cold does not stop at half a heart: the last one goes too.
			player.setHealth(1);
			BodyService.set(player, new BodyState(-90, 0, 0));
			BodyService.step(player, 80);
			check(helper, player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) < speed * 0.85, "not slowed");
			check(helper, !player.isAlive(), "freezing did not kill on normal: " + player.getHealth());

			BodyService.set(player, new BodyState(0, 0, 0));
			BodyService.step(player, 5);
			check(helper, player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) == speed, "still slowed");
			helper.getLevel().getServer().setDifficulty(difficulty, true);
			leave(helper, player);
			helper.succeed();
		});
	}

	@GameTest
	public void sleepingInTheColdShows(GameTestHelper helper) {
		ServerPlayer player = join(helper);
		BodyService.set(player, BodyState.RESTED);
		BodyService.wake(player);
		double warmth = BodyService.state(player).warmth();
		check(helper, warmth >= Yearwheel.config().body.sleepFloor, "sleep alone can hurt: " + warmth);
		leave(helper, player);
		helper.succeed();
	}

	static ServerPlayer join(GameTestHelper helper) {
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "yw-test"), false);
		ServerPlayer player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), cookie.gameProfile(), cookie.clientInformation()) {
			@Override
			public GameType gameMode() {
				return GameType.SURVIVAL;
			}
		};
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		helper.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
		BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
		player.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
		// Gametest servers hand out creative abilities.
		GameType.SURVIVAL.updatePlayerAbilities(player.getAbilities());
		player.getInventory().clearContent();
		return player;
	}

	static void leave(GameTestHelper helper, ServerPlayer player) {
		helper.getLevel().getServer().getPlayerList().remove(player);
	}

	private static ItemStack dyed(net.minecraft.world.item.Item item, int color) {
		ItemStack stack = new ItemStack(item);
		stack.set(DataComponents.DYED_COLOR, new DyedItemColor(color));
		return stack;
	}

	private static int color(ItemStack stack) {
		DyedItemColor color = stack.get(DataComponents.DYED_COLOR);
		return color == null ? -1 : color.rgb();
	}

	private static ItemStack lined(net.minecraft.world.item.Item armor, net.minecraft.world.item.Item leather) {
		ItemStack stack = new ItemStack(armor);
		stack.set(Lining.COMPONENT, net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(new ItemStack(leather)));
		return stack;
	}

	private static boolean armorLined(AbstractContainerMenu menu) {
		return menu.getSlot(FIRST).getItem().has(Lining.COMPONENT);
	}

	/** Leather chestplates anywhere in the menu or on the cursor, loose or inside armor. */
	private static int leather(AbstractContainerMenu menu) {
		int count = leatherIn(menu.getCarried());

		for (int i = 1; i < menu.slots.size(); i++) {
			count += leatherIn(menu.getSlot(i).getItem());
		}

		return count;
	}

	private static int leatherIn(ItemStack stack) {
		if (stack.is(Items.LEATHER_CHESTPLATE)) {
			return stack.getCount();
		}

		var inside = stack.get(Lining.COMPONENT);
		return inside != null && inside.create().is(Items.LEATHER_CHESTPLATE) ? stack.getCount() : 0;
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		HeatGameTest.check(helper, condition, message);
	}
}
