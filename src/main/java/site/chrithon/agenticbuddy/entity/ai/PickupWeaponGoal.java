package site.chrithon.agenticbuddy.entity.ai;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import site.chrithon.agenticbuddy.entity.BuddyEntity;

public class PickupWeaponGoal extends Goal {
    private final BuddyEntity buddy;
    private ItemEntity targetTool;
    private EquipmentSlot targetSlot = EquipmentSlot.MAINHAND;

    public PickupWeaponGoal(BuddyEntity buddy) {
        this.buddy = buddy;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        String activity = buddy.getActivity();
        PickupTarget target = selectTarget(activity);
        if (target == null) {
            return false;
        }
        this.targetTool = target.item;
        this.targetSlot = target.slot;
        return this.targetTool != null;
    }

    @Override
    public boolean canContinueToUse() {
        return targetTool != null && targetTool.isAlive();
    }

    @Override
    public void stop() {
        targetTool = null;
        buddy.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (targetTool == null || !targetTool.isAlive()) {
            return;
        }
        buddy.getNavigation().moveTo(targetTool, 1.15D);
        buddy.getLookControl().setLookAt(targetTool, 30.0F, 30.0F);
        if (buddy.distanceToSqr(targetTool) > 2.25D) {
            return;
        }
        ItemStack ground = targetTool.getItem();
        if (!isValidForSlot(ground, targetSlot, buddy.getActivity())) {
            targetTool = null;
            return;
        }
        ItemStack equipped = ground.copy();
        equipped.setCount(1);
        buddy.equipItem(targetSlot, equipped);
        buddy.swing(InteractionHand.MAIN_HAND);
        ground.shrink(1);
        if (ground.isEmpty()) {
            targetTool.discard();
        }
        targetTool = null;
    }

    private PickupTarget selectTarget(String activity) {
        PickupTarget mainHand = findMainHandTarget(activity);
        if (mainHand != null) {
            return mainHand;
        }
        if ("FIGHT".equals(activity)) {
            PickupTarget offhand = findOffhandShieldTarget();
            if (offhand != null) {
                return offhand;
            }
        }
        return findArmorTarget();
    }

    private PickupTarget findMainHandTarget(String activity) {
        List<ItemEntity> drops = buddy.level().getEntitiesOfClass(
            ItemEntity.class,
            buddy.getBoundingBox().inflate(16.0D),
            item -> item.isAlive() && isToolForActivity(item.getItem(), activity)
        );
        if (drops.isEmpty()) {
            return null;
        }
        ItemEntity bestByScore = drops.stream()
            .max(Comparator.comparingDouble(item -> toolScore(item.getItem(), activity)))
            .orElse(null);
        if (bestByScore != null && toolScore(bestByScore.getItem(), activity) > toolScore(buddy.getMainHandItem(), activity) + 0.001D) {
            return new PickupTarget(bestByScore, EquipmentSlot.MAINHAND);
        }
        return null;
    }

    private PickupTarget findOffhandShieldTarget() {
        ItemStack offhand = buddy.getOffhandItem();
        if (offhand.getItem() instanceof ShieldItem) {
            return null;
        }
        ItemEntity shield = buddy.level().getEntitiesOfClass(
            ItemEntity.class,
            buddy.getBoundingBox().inflate(12.0D),
            item -> item.isAlive() && item.getItem().getItem() instanceof ShieldItem
        ).stream()
            .min(Comparator.comparingDouble(buddy::distanceToSqr))
            .orElse(null);
        if (shield == null) {
            return null;
        }
        return new PickupTarget(shield, EquipmentSlot.OFFHAND);
    }

    private PickupTarget findArmorTarget() {
        List<ItemEntity> armors = buddy.level().getEntitiesOfClass(
            ItemEntity.class,
            buddy.getBoundingBox().inflate(12.0D),
            item -> item.isAlive() && item.getItem().getItem() instanceof ArmorItem
        );
        PickupTarget best = null;
        double bestGain = 0.0D;
        for (ItemEntity itemEntity : armors) {
            ArmorItem armor = (ArmorItem) itemEntity.getItem().getItem();
            EquipmentSlot slot = armor.getEquipmentSlot();
            double current = armorScore(buddy.getItemBySlot(slot));
            double incoming = armorScore(itemEntity.getItem());
            double gain = incoming - current;
            if (gain > bestGain + 0.001D) {
                bestGain = gain;
                best = new PickupTarget(itemEntity, slot);
            }
        }
        return best;
    }

    private boolean isToolForActivity(ItemStack stack, String activity) {
        if ("FIGHT".equals(activity)) {
            if (prefersRanged() && buddy.hasArrowAmmo()) {
                return isBow(stack) || isCrossbow(stack);
            }
            if (prefersRanged() && !buddy.hasArrowAmmo()) {
                return isBow(stack) || isCrossbow(stack) || isSword(stack) || isAxe(stack);
            }
            return isSword(stack) || isAxe(stack);
        }
        return false;
    }

    private boolean isValidForSlot(ItemStack stack, EquipmentSlot slot, String activity) {
        if (slot == EquipmentSlot.MAINHAND) {
            return isToolForActivity(stack, activity);
        }
        if (slot == EquipmentSlot.OFFHAND) {
            return stack.getItem() instanceof ShieldItem;
        }
        if (slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR) {
            return stack.getItem() instanceof ArmorItem armor && armor.getEquipmentSlot() == slot;
        }
        return false;
    }

    private boolean isSword(ItemStack stack) {
        return stack.getItem() instanceof SwordItem;
    }

    private boolean isAxe(ItemStack stack) {
        return stack.getItem() instanceof AxeItem;
    }

    private boolean isBow(ItemStack stack) {
        return stack.getItem() instanceof BowItem;
    }

    private boolean isCrossbow(ItemStack stack) {
        return stack.getItem() instanceof CrossbowItem;
    }

    private double toolScore(ItemStack stack, String activity) {
        if (!isToolForActivity(stack, activity)) {
            return -1.0D;
        }
        if (stack.getItem() instanceof CrossbowItem) {
            return prefersRanged() ? 280.0D : 120.0D;
        }
        if (stack.getItem() instanceof BowItem) {
            return prefersRanged() ? 260.0D : 115.0D;
        }
        if (stack.getItem() instanceof SwordItem sword) {
            Tier tier = sword.getTier();
            double base = prefersRanged() && buddy.hasArrowAmmo() ? 80.0D : 200.0D;
            return base + tierAttackScore(tier) + tierUseScore(tier);
        }
        if (stack.getItem() instanceof DiggerItem digger) {
            double base = 100.0D;
            if ("FIGHT".equals(activity) && prefersRanged() && buddy.hasArrowAmmo()) {
                base = 70.0D;
            }
            Tier tier = digger.getTier();
            return base + tierAttackScore(tier) + tierUseScore(tier);
        }
        return 0.0D;
    }

    private double tierAttackScore(Tier tier) {
        return tier == null ? 0.0D : tier.getAttackDamageBonus() * 8.0D;
    }

    private double tierUseScore(Tier tier) {
        return tier == null ? 0.0D : Math.min(20.0D, tier.getUses() / 100.0D);
    }

    private double armorScore(ItemStack stack) {
        if (!(stack.getItem() instanceof ArmorItem armor)) {
            return -1.0D;
        }
        return armor.getDefense() * 20.0D + armor.getToughness() * 10.0D;
    }

    private boolean prefersRanged() {
        return "ranged".equalsIgnoreCase(buddy.getFightPrefer());
    }

    private static class PickupTarget {
        private final ItemEntity item;
        private final EquipmentSlot slot;

        private PickupTarget(ItemEntity item, EquipmentSlot slot) {
            this.item = item;
            this.slot = slot;
        }
    }
}
