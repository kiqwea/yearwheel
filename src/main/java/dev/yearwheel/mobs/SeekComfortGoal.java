package dev.yearwheel.mobs;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.heat.Temperatures;
import dev.yearwheel.nature.NatureService;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.levelgen.Heightmap;

/** A cold animal walks to warmth, a roof or the others; a hot one to shade or water. */
final class SeekComfortGoal extends Goal {
	private static final int TRIES = 12;
	private static final int REACH = 9;
	private final Animal animal;
	private BlockPos goal;
	private int wait;

	SeekComfortGoal(Animal animal) {
		this.animal = animal;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE));
	}

	@Override
	public boolean canUse() {
		if (this.animal.getRandom().nextInt(this.reducedTickDelay(100)) != 0 || !Yearwheel.config().mobs.enabled
			|| !(this.animal.level() instanceof ServerLevel level) || !NatureService.active(level) || this.animal.isPassenger() || this.animal.isLeashed()) {
			return false;
		}

		YearwheelConfig.Mobs config = Yearwheel.config().mobs;
		double here = Temperatures.at(level, this.animal.blockPosition());
		boolean cold = here < config.idleBelow;

		if (!cold && here <= config.seekShadeAbove) {
			return false;
		}

		this.goal = this.find(level, cold);
		return this.goal != null;
	}

	/** The best of a few places around, if it beats the one the animal stands on. */
	private BlockPos find(ServerLevel level, boolean cold) {
		RandomSource random = this.animal.getRandom();
		BlockPos from = this.animal.blockPosition();
		BlockPos best = null;
		double score = score(level, from, cold) + 1;

		for (int i = 0; i < TRIES; i++) {
			int x = from.getX() + random.nextInt(2 * REACH + 1) - REACH;
			int z = from.getZ() + random.nextInt(2 * REACH + 1) - REACH;
			BlockPos pos = new BlockPos(x, from.getY() + random.nextInt(5) - 2, z);

			// Onto the ground of the column, also under a roof.
			for (int down = 0; down < 4 && level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty(); down++) {
				pos = pos.below();
			}

			if (!level.isLoaded(pos) || !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
				continue;
			}

			double value = score(level, pos, cold);

			if (value > score) {
				score = value;
				best = pos;
			}
		}

		return best;
	}

	private double score(ServerLevel level, BlockPos pos, boolean cold) {
		boolean roof = level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) > pos.getY() + 1;
		double temperature = Temperatures.at(level, pos);

		if (cold) {
			int others = level.getEntitiesOfClass(Animal.class, new net.minecraft.world.phys.AABB(pos).inflate(1.5),
				other -> other != this.animal && Animals.feels(other)).size();
			return temperature + (roof ? 3 : 0) + Math.min(others, 2) * 1.5;
		}

		return -temperature + (roof ? 5 : 0) + (Animals.water(level, pos) ? 5 : 0);
	}

	@Override
	public void start() {
		this.wait = 0;
		this.animal.getNavigation().moveTo(this.goal.getX() + 0.5, this.goal.getY(), this.goal.getZ() + 0.5, 1.0);
	}

	@Override
	public boolean canContinueToUse() {
		return ++this.wait < 100 && !this.animal.getNavigation().isDone();
	}
}
