package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;

public final class YearwheelGameTest {
	@GameTest
	public void modLoads(GameTestHelper helper) {
		helper.assertTrue(FabricLoader.getInstance().isModLoaded(Yearwheel.MOD_ID), Component.literal("yearwheel is not loaded"));
		helper.succeed();
	}
}
