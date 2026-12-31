package dev.yearwheel.test;

import java.util.function.Predicate;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** A camera that stands apart from the player, for the film. Only in the test mod. */
public final class FilmCamera {
	/** Where the camera is, null while it follows the player as usual. */
	public static volatile @Nullable View view;

	/** Which numbers in the air are shown, null for all. */
	public static volatile @Nullable Predicate<Vec3> slice;

	public record View(Vec3 eye, float yaw, float pitch) {
	}

	private FilmCamera() {
	}

	static void look(Vec3 eye, Vec3 target) {
		Vec3 way = target.subtract(eye);
		float yaw = (float) Math.toDegrees(Mth.atan2(-way.x, way.z));
		float pitch = (float) Math.toDegrees(-Mth.atan2(way.y, way.horizontalDistance()));
		view = new View(eye, yaw, pitch);
	}
}
