package site.chrithon.agenticbuddy.entity.ai;

import java.util.EnumSet;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import site.chrithon.agenticbuddy.entity.BuddyEntity;

public class RangedDefendGoal extends Goal {
    private final BuddyEntity buddy;
    private int cooldownTicks;
    private int strafeTicks;
    private int strafeDirection = 1;

    public RangedDefendGoal(BuddyEntity buddy) {
        this.buddy = buddy;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return "FIGHT".equals(buddy.getActivity()) && hasRangedWeapon() && buddy.shouldUseRangedInDefend() && buddy.getTarget() != null;
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = buddy.getTarget();
        return "FIGHT".equals(buddy.getActivity()) && hasRangedWeapon() && buddy.shouldUseRangedInDefend() && target != null && target.isAlive();
    }

    @Override
    public void start() {
        this.cooldownTicks = 0;
        this.strafeTicks = 0;
        this.strafeDirection = 1;
    }

    @Override
    public void tick() {
        LivingEntity target = buddy.getTarget();
        if (target == null) {
            return;
        }
        buddy.getLookControl().setLookAt(target, 30.0F, 30.0F);
        double distance = buddy.distanceToSqr(target);
        if (distance > 196.0D) {
            buddy.getNavigation().moveTo(target, 1.05D);
        } else if (distance < 25.0D) {
            double dx = buddy.getX() - target.getX();
            double dz = buddy.getZ() - target.getZ();
            double len = Math.sqrt(dx * dx + dz * dz);
            if (len > 0.001D) {
                buddy.getNavigation().moveTo(
                    buddy.getX() + (dx / len) * 5.0D,
                    buddy.getY(),
                    buddy.getZ() + (dz / len) * 5.0D,
                    1.1D
                );
            }
        } else {
            strafeAround(target);
        }
        if (cooldownTicks > 0) {
            cooldownTicks--;
            return;
        }
        if (distance > 400.0D) {
            return;
        }
        if (buddy.consumeArrowAmmo()) {
            shootAt(target);
            cooldownTicks = fireInterval();
        }
    }

    private void shootAt(LivingEntity target) {
        Arrow arrow = new Arrow(buddy.level(), buddy, net.minecraft.world.item.ItemStack.EMPTY, buddy.getMainHandItem());
        double dx = target.getX() - buddy.getX();
        double dy = target.getY(0.3333333333333333D) - arrow.getY();
        double dz = target.getZ() - buddy.getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        arrow.shoot(dx, dy + horizontal * 0.2D, dz, projectileVelocity(), 1.2F);
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        arrow.setBaseDamage(7.0D);
        arrow.setCritArrow(true);
        buddy.level().addFreshEntity(arrow);
        buddy.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
    }

    private void strafeAround(LivingEntity target) {
        strafeTicks++;
        if (strafeTicks >= 24) {
            strafeDirection = -strafeDirection;
            strafeTicks = 0;
        }
        double dx = target.getX() - buddy.getX();
        double dz = target.getZ() - buddy.getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 0.001D) {
            buddy.getNavigation().stop();
            return;
        }
        double lateralX = -dz / len * strafeDirection;
        double lateralZ = dx / len * strafeDirection;
        double pointX = buddy.getX() + lateralX * 4.0D;
        double pointZ = buddy.getZ() + lateralZ * 4.0D;
        buddy.getNavigation().moveTo(pointX, buddy.getY(), pointZ, 1.0D);
    }

    private boolean hasRangedWeapon() {
        ItemStack hand = buddy.getMainHandItem();
        return hand.getItem() instanceof BowItem || hand.getItem() instanceof CrossbowItem;
    }

    private float projectileVelocity() {
        return buddy.getMainHandItem().getItem() instanceof CrossbowItem ? 2.2F : 1.8F;
    }

    private int fireInterval() {
        return buddy.getMainHandItem().getItem() instanceof CrossbowItem ? 26 : 18;
    }
}
