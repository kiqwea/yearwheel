package dev.yearwheel.test;

import java.util.function.Consumer;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

/** Lets a test do something in the middle of the catch-up of a chunk. */
public final class CatchUpHook {
	public static @Nullable Consumer<LevelChunk> during;

	private CatchUpHook() {
	}
}
