package leaf.cosmere.allomancy.common.manifestation;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class EmotionalAllomancy
{
	private EmotionalAllomancy() {}

	public static List<LivingEntity> getTargets(LivingEntity self, int state, int range)
	{
		List<LivingEntity> result = new ArrayList<>();
		if (self == null || range <= 0) return result;

		AABB box = self.getBoundingBox().inflate(range);
		List<LivingEntity> candidates = self.level().getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && e != self);

		if (state == 0) {
			// Single: looked-at entity
			var hit = leaf.cosmere.api.helpers.PlayerHelper.pickWithRange(self, range);
			if (hit instanceof net.minecraft.world.phys.EntityHitResult ehr && ehr.getEntity() instanceof LivingEntity le && le.isAlive() && le != self) {
				result.add(le);
			}
			return result;
		}

		if (state == 1) {
			// Blanket: 40 degree cone in front (half-angle)
			Vec3 look = self.getLookAngle().normalize();
			Vec3 eye = self.getEyePosition();
			double cosLimit = Math.cos(Math.toRadians(40.0));
			for (LivingEntity e : candidates) {
				Vec3 to = e.position().add(0, e.getBbHeight() * 0.5, 0).subtract(eye);
				double dist = to.length();
				if (dist < 0.0001 || dist > range) continue;
				double dot = look.dot(to.normalize());
				if (dot >= cosLimit) result.add(e);
			}
			return result;
		}

		// Crowd: cube centered on player
		AABB cube = new AABB(self.blockPosition()).inflate(range);
		for (LivingEntity e : candidates) {
			if (cube.intersects(e.getBoundingBox())) result.add(e);
		}
		return result;
	}
}
