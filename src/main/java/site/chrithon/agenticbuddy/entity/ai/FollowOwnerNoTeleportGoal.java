package site.chrithon.agenticbuddy.entity.ai;

import java.util.EnumSet;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import site.chrithon.agenticbuddy.entity.BuddyEntity;

public class FollowOwnerNoTeleportGoal extends Goal {
    private final BuddyEntity buddy;
    private final double speed;
    private final float startDistance;
    private final float stopDistance;
    private LivingEntity owner;

    public FollowOwnerNoTeleportGoal(BuddyEntity buddy, double speed, float startDistance, float stopDistance) {
        this.buddy = buddy;
        this.speed = speed;
        this.startDistance = startDistance;
        this.stopDistance = stopDistance;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!buddy.isFollowEnabled()) {
            return false;
        }
        LivingEntity currentOwner = buddy.getOwner();
        if (currentOwner == null || currentOwner.isSpectator()) {
            return false;
        }
        if (buddy.distanceToSqr(currentOwner) < (double) (startDistance * startDistance)) {
            return false;
        }
        owner = currentOwner;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (!buddy.isFollowEnabled() || owner == null || !owner.isAlive()) {
            return false;
        }
        return buddy.distanceToSqr(owner) > (double) (stopDistance * stopDistance);
    }

    @Override
    public void stop() {
        owner = null;
        buddy.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (owner == null) {
            return;
        }
        buddy.getLookControl().setLookAt(owner, 10.0F, buddy.getMaxHeadXRot());
        if (buddy.isInWater()) {
            buddy.getMoveControl().setWantedPosition(owner.getX(), owner.getY(), owner.getZ(), speed * 1.15D);
            if (owner.getY() > buddy.getY()) {
                Vec3 movement = buddy.getDeltaMovement();
                buddy.setDeltaMovement(movement.x, movement.y + 0.03D, movement.z);
            }
            return;
        }
        buddy.getNavigation().moveTo(owner, speed);
    }
}
