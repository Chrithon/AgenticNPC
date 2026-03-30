package site.chrithon.agenticbuddy.entity;

import site.chrithon.agenticbuddy.entity.ai.FollowOwnerNoTeleportGoal;
import site.chrithon.agenticbuddy.entity.ai.PickupWeaponGoal;
import site.chrithon.agenticbuddy.entity.ai.RangedDefendGoal;
import site.chrithon.agenticbuddy.config.GlobalConfig;
import site.chrithon.agenticbuddy.llm.LLMService;
import site.chrithon.agenticbuddy.skill.BasicSkills;
import site.chrithon.agenticbuddy.storage.NpcProfileStore;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class BuddyEntity extends TamableAnimal {
    private String buddyName = "Agent";
    private LLMService llmService;
    private String currentActivity = "IDLE"; // IDLE, FIGHT
    private String llmSelector = "";
    private String fightPrefer = "melee";
    private boolean defendUseShield = true;
    private boolean followEnabled = true;
    private boolean sneakEnabled = false;
    private final List<String> toolBackpack = new ArrayList<>();
    private final SimpleContainer backpack = new SimpleContainer(27);
    private final EnumSet<EquipmentSlot> manualUnequippedSlots = EnumSet.noneOf(EquipmentSlot.class);
    private final Deque<QueuedChat> chatQueue = new ArrayDeque<>();
    private boolean chatInFlight = false;
    private static final int CHAT_QUEUE_LIMIT = 4;
    private static final long CHAT_MIN_INTERVAL_MS = 900L;
    private boolean rangedFallbackNotified = false;
    private static final double BASE_MOVEMENT_SPEED = 0.3D;
    private static final double PLAYER_WALK_SPEED_BLOCKS = 4.317D;
    private static final double PLAYER_SNEAK_SPEED_BLOCKS = 1.295D;
    private static final double SNEAK_MOVEMENT_RATIO = PLAYER_SNEAK_SPEED_BLOCKS / PLAYER_WALK_SPEED_BLOCKS;

    private static final EntityDataAccessor<Boolean> DATA_SNEAKING = SynchedEntityData.defineId(BuddyEntity.class, EntityDataSerializers.BOOLEAN);

    public BuddyEntity(EntityType<? extends TamableAnimal> entityType, Level level) {
        super(entityType, level);
        this.setTame(false, false);
        this.setCanPickUpLoot(true);
        this.setPathfindingMalus(PathType.WATER, 0.0F);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_SNEAKING, false);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0D)
                .add(Attributes.MOVEMENT_SPEED, BASE_MOVEMENT_SPEED)
                .add(Attributes.ATTACK_DAMAGE, 3.0D);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        // Base goals
        this.goalSelector.addGoal(0, new FloatGoal(this));
        
        // Activity-based goals will be handled here or toggled based on currentActivity
        this.goalSelector.addGoal(2, new FollowOwnerNoTeleportGoal(this, 1.0D, 10.0F, 2.0F));
        
        this.goalSelector.addGoal(3, new WaterAvoidingRandomStrollGoal(this, 1.0D) {
            @Override
            public boolean canUse() {
                return "IDLE".equals(currentActivity) && super.canUse();
            }
        });
        
        this.goalSelector.addGoal(4, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(5, new RandomLookAroundGoal(this));
        
        // Custom goals
        this.goalSelector.addGoal(1, new PickupWeaponGoal(this));

        // Combat goals for FIGHT
        this.goalSelector.addGoal(1, new RangedDefendGoal(this));
        this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.0D, true) {
            @Override
            public boolean canUse() {
                return "FIGHT".equals(currentActivity) && !shouldUseRangedInDefend() && super.canUse();
            }
        });
        
        this.targetSelector.addGoal(1, new OwnerHurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new OwnerHurtTargetGoal(this));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Monster.class, true) {
            @Override
            public boolean canUse() {
                return "FIGHT".equals(currentActivity) && super.canUse();
            }

            @Override
            public boolean canContinueToUse() {
                return "FIGHT".equals(currentActivity) && super.canContinueToUse();
            }
        });
    }

    @Nullable
    @Override
    public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob otherParent) {
        return null; // Buddy doesn't breed
    }

    @Override
    public boolean isFood(ItemStack stack) {
        return false;
    }

    public void setBuddyName(String name) {
        this.buddyName = name;
        this.setCustomName(net.minecraft.network.chat.Component.literal(name));
        this.setCustomNameVisible(true);
    }

    public String getBuddyName() {
        return this.buddyName;
    }

    public void setLlmService(LLMService llmService) {
        this.llmService = llmService;
    }

    public LLMService getLlmService() {
        return this.llmService;
    }

    public void setLlmSelector(String selector) {
        this.llmSelector = selector == null ? "" : selector.trim();
    }

    public void setActivity(String activity) {
        String normalized = activity == null ? "" : activity.trim().toUpperCase();
        if ("FIGHT".equals(normalized)) {
            this.currentActivity = "FIGHT";
        } else {
            this.currentActivity = "IDLE";
        }
        if (!this.level().isClientSide) {
            autoWearFromBackpack(true);
        }
        NpcProfileStore.updateNpcRuntimeState(this);
    }

    public String getActivity() {
        return this.currentActivity;
    }

    public String getFightPrefer() {
        return this.fightPrefer;
    }

    public boolean isFollowEnabled() {
        return this.followEnabled;
    }

    public void setFollowEnabled(boolean enabled) {
        this.followEnabled = enabled;
        NpcProfileStore.updateNpcRuntimeState(this);
    }

    public boolean isSneakEnabled() {
        return this.entityData.get(DATA_SNEAKING);
    }

    public void setSneakEnabled(boolean enabled) {
        this.sneakEnabled = enabled;
        this.entityData.set(DATA_SNEAKING, enabled);
        this.setShiftKeyDown(enabled);
        refreshMovementSpeed();
        if (enabled) {
            this.setPose(net.minecraft.world.entity.Pose.CROUCHING);
        } else {
            this.setPose(net.minecraft.world.entity.Pose.STANDING);
        }
        
        NpcProfileStore.updateNpcRuntimeState(this);
    }

    public void setFightPrefer(String value) {
        if ("ranged".equalsIgnoreCase(value)) {
            this.fightPrefer = "ranged";
        } else {
            this.fightPrefer = "melee";
        }
        if (!this.level().isClientSide) {
            autoWearFromBackpack(true);
        }
        NpcProfileStore.updateNpcRuntimeState(this);
    }

    public boolean switchMainHandToSword() {
        boolean switched = switchMainHandToType(
            stack -> stack.getItem() instanceof SwordItem,
            this::toolScore
        );
        if (switched) {
            setFightPrefer("melee");
        }
        return switched;
    }

    public boolean switchMainHandToAxe() {
        boolean switched = switchMainHandToType(
            stack -> stack.getItem() instanceof AxeItem,
            this::toolScore
        );
        if (switched) {
            setFightPrefer("melee");
        }
        return switched;
    }

    public boolean switchMainHandToBow() {
        boolean switched = switchMainHandToType(
            stack -> stack.getItem() instanceof BowItem,
            this::toolScore
        );
        if (switched) {
            setFightPrefer("ranged");
        }
        return switched;
    }

    public boolean switchMainHandToCrossbow() {
        boolean switched = switchMainHandToType(
            stack -> stack.getItem() instanceof CrossbowItem,
            this::toolScore
        );
        if (switched) {
            setFightPrefer("ranged");
        }
        return switched;
    }

    private boolean switchMainHandToType(java.util.function.Predicate<ItemStack> filter, java.util.function.ToDoubleFunction<ItemStack> scorer) {
        ItemStack current = this.getMainHandItem();
        if (!current.isEmpty() && filter.test(current)) {
            return true;
        }
        ItemStack candidate = takeBestFromBackpack(filter, scorer, -1.0D);
        if (candidate.isEmpty()) {
            return false;
        }
        equipItem(EquipmentSlot.MAINHAND, candidate);
        return true;
    }

    public boolean isDefendUseShield() {
        return this.defendUseShield;
    }

    public void setDefendUseShield(boolean enabled) {
        this.defendUseShield = enabled;
        if (enabled) {
            manualUnequippedSlots.remove(EquipmentSlot.OFFHAND);
        }
        if (!this.level().isClientSide) {
            autoWearFromBackpack(true);
        }
        NpcProfileStore.updateNpcRuntimeState(this);
    }

    public boolean shouldUseRangedInDefend() {
        return "FIGHT".equals(this.currentActivity) && "ranged".equals(this.fightPrefer) && hasArrowAmmo();
    }

    public boolean hasArrowAmmo() {
        return isArrowStack(this.getOffhandItem()) || isArrowStack(this.getMainHandItem()) || hasArrowInBackpack();
    }

    public boolean consumeArrowAmmo() {
        if (consumeArrowFromBackpack()) {
            return true;
        }
        if (consumeArrowFrom(this.getOffhandItem())) {
            return true;
        }
        return consumeArrowFrom(this.getMainHandItem());
    }

    public void equipTaskTool(ItemStack stack) {
        equipItem(EquipmentSlot.MAINHAND, stack);
    }

    public void equipItem(EquipmentSlot slot, ItemStack stack) {
        if (slot == null || stack == null || stack.isEmpty()) {
            return;
        }
        manualUnequippedSlots.remove(slot);
        ItemStack current = getSlotStack(slot);
        pushBackpack(current);
        if (slot == EquipmentSlot.MAINHAND) {
            this.setItemInHand(InteractionHand.MAIN_HAND, stack);
        } else {
            this.setItemSlot(slot, stack);
        }
        NpcProfileStore.updateNpcRuntimeState(this);
    }

    public List<String> getToolBackpack() {
        return Collections.unmodifiableList(this.toolBackpack);
    }

    public List<String> getBackpackContents() {
        List<String> result = new ArrayList<>();
        for (int i = 0; i < this.backpack.getContainerSize(); i++) {
            ItemStack stack = this.backpack.getItem(i);
            if (!stack.isEmpty()) {
                result.add(itemId(stack.getItem()) + " x" + stack.getCount());
            }
        }
        return result;
    }

    public boolean unequipByCommand(String slotName) {
        String key = slotName == null ? "" : slotName.trim().toLowerCase();
        if ("all".equals(key)) {
            boolean changed = false;
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (isManagedSlot(slot)) {
                    changed |= unequipAndLock(slot);
                }
            }
            return changed;
        }
        EquipmentSlot slot = parseSlot(key);
        if (slot == null) {
            return false;
        }
        return unequipAndLock(slot);
    }

    public boolean reenableAutoWear(String slotName) {
        String key = slotName == null ? "" : slotName.trim().toLowerCase();
        if ("all".equals(key)) {
            manualUnequippedSlots.clear();
            return true;
        }
        EquipmentSlot slot = parseSlot(key);
        if (slot == null) {
            return false;
        }
        return manualUnequippedSlots.remove(slot);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("BuddyName", this.buddyName == null ? "Agent" : this.buddyName);
        tag.putString("BuddyActivity", this.currentActivity == null ? "IDLE" : this.currentActivity);
        if (this.llmSelector != null && !this.llmSelector.isBlank()) {
            tag.putString("BuddyLlmSelector", this.llmSelector);
        }
        tag.putString("BuddyFightPrefer", this.fightPrefer == null ? "melee" : this.fightPrefer);
        tag.putBoolean("BuddyDefendUseShield", this.defendUseShield);
        tag.putBoolean("BuddyFollowEnabled", this.followEnabled);
        tag.putBoolean("BuddySneakEnabled", this.sneakEnabled);
        if (!this.toolBackpack.isEmpty()) {
            tag.putString("BuddyToolBackpack", String.join(",", this.toolBackpack));
        }
        if (!this.manualUnequippedSlots.isEmpty()) {
            List<String> slots = new ArrayList<>();
            for (EquipmentSlot slot : this.manualUnequippedSlots) {
                slots.add(slot.getName());
            }
            tag.putString("BuddyManualUnequip", String.join(",", slots));
        }
        NonNullList<ItemStack> backpackItems = NonNullList.withSize(this.backpack.getContainerSize(), ItemStack.EMPTY);
        for (int i = 0; i < this.backpack.getContainerSize(); i++) {
            backpackItems.set(i, this.backpack.getItem(i));
        }
        ContainerHelper.saveAllItems(tag, backpackItems, this.registryAccess());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("BuddyName")) {
            this.setBuddyName(tag.getString("BuddyName"));
        }
        if (tag.contains("BuddyActivity")) {
            setActivity(tag.getString("BuddyActivity"));
        }
        if (tag.contains("BuddyLlmSelector")) {
            this.llmSelector = tag.getString("BuddyLlmSelector");
        }
        if (tag.contains("BuddyFightPrefer")) {
            this.fightPrefer = "ranged".equalsIgnoreCase(tag.getString("BuddyFightPrefer")) ? "ranged" : "melee";
        }
        if (tag.contains("BuddyDefendUseShield")) {
            this.defendUseShield = tag.getBoolean("BuddyDefendUseShield");
        }
        if (tag.contains("BuddyFollowEnabled")) {
            this.followEnabled = tag.getBoolean("BuddyFollowEnabled");
        }
        if (tag.contains("BuddySneakEnabled")) {
            this.setSneakEnabled(tag.getBoolean("BuddySneakEnabled"));
        }
        if (tag.contains("BuddyToolBackpack")) {
            this.toolBackpack.clear();
            String raw = tag.getString("BuddyToolBackpack");
            if (raw != null && !raw.isBlank()) {
                for (String part : raw.split(",")) {
                    String v = part.trim();
                    if (!v.isEmpty()) {
                        this.toolBackpack.add(v);
                    }
                }
                trimBackpack();
            }
        }
        if (tag.contains("BuddyManualUnequip")) {
            this.manualUnequippedSlots.clear();
            String raw = tag.getString("BuddyManualUnequip");
            if (raw != null && !raw.isBlank()) {
                for (String part : raw.split(",")) {
                    EquipmentSlot slot = parseSlot(part.trim().toLowerCase());
                    if (slot != null && isManagedSlot(slot)) {
                        this.manualUnequippedSlots.add(slot);
                    }
                }
            }
        }
        NonNullList<ItemStack> backpackItems = NonNullList.withSize(this.backpack.getContainerSize(), ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, backpackItems, this.registryAccess());
        for (int i = 0; i < this.backpack.getContainerSize(); i++) {
            this.backpack.setItem(i, backpackItems.get(i));
        }
        restoreLlmServiceIfNeeded();
        NpcProfileStore.updateNpcRuntimeState(this);
    }

    private void restoreLlmServiceIfNeeded() {
        if (this.level().isClientSide || this.llmService != null) {
            return;
        }
        String selector = this.llmSelector;
        if (selector == null || selector.isBlank()) {
            String provider = GlobalConfig.getDefaultProvider();
            java.util.List<String> models = GlobalConfig.getToolUseModels(provider);
            String model = models.isEmpty() ? "" : models.get(0);
            if (!provider.isBlank() && !model.isBlank()) {
                selector = provider + "/" + model;
                this.llmSelector = selector;
            }
        }
        if (selector == null || selector.isBlank()) {
            return;
        }
        String[] parts = selector.split("/", 2);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            return;
        }
        java.util.Map<String, Object> llmConfig = GlobalConfig.getLlmConfig(parts[0].trim(), parts[1].trim());
        if (llmConfig == null) {
            return;
        }
        this.llmService = LLMService.createFromConfig(llmConfig, new BasicSkills(this));
    }

    public void chat(String message, Player player) {
        restoreLlmServiceIfNeeded();
        if (this.llmService == null) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§c[" + this.buddyName + "] 我还没有连接到大脑(LLM)。"));
            return;
        }
        String prompt = message == null ? "" : message.trim();
        if (prompt.isEmpty()) {
            return;
        }
        UUID playerId = player.getUUID();
        synchronized (chatQueue) {
            if (chatInFlight) {
                if (chatQueue.size() >= CHAT_QUEUE_LIMIT) {
                    player.sendSystemMessage(Component.literal("§e[" + this.buddyName + "] 我这边消息有点多，稍后再试一下。"));
                    return;
                }
                chatQueue.addLast(new QueuedChat(playerId, prompt));
                player.sendSystemMessage(Component.literal("§7[" + this.buddyName + "] 已加入队列，当前排队: " + chatQueue.size()));
                return;
            }
            chatInFlight = true;
        }
        runChatTask(new QueuedChat(playerId, prompt), true);
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        InteractionResult result = super.mobInteract(player, hand);
        if (!this.level().isClientSide && this.isOwnedBy(player) && hand == InteractionHand.MAIN_HAND) {
            if (player.isShiftKeyDown()) {
                openBackpack((ServerPlayer) player);
                return InteractionResult.SUCCESS;
            }
            NpcProfileStore.updateNpcRuntimeState(this);
            ItemStack equipped = this.getMainHandItem();
            String toolName = equipped.isEmpty() ? "空手" : equipped.getHoverName().getString();
            String offhandName = this.getOffhandItem().isEmpty() ? "空手" : this.getOffhandItem().getHoverName().getString();
            String armorInfo = "头:" + slotName(EquipmentSlot.HEAD) + " 胸:" + slotName(EquipmentSlot.CHEST)
                + " 腿:" + slotName(EquipmentSlot.LEGS) + " 脚:" + slotName(EquipmentSlot.FEET);
            String backpackInfo = getBackpackContents().isEmpty() ? "空" : String.join(", ", getBackpackContents());
            player.sendSystemMessage(Component.literal("§7[" + this.buddyName + "] 状态: " + this.currentActivity
                + "，跟随: " + (this.followEnabled ? "开启" : "关闭") + "，潜行: " + (this.sneakEnabled ? "开启" : "关闭") + "，战斗偏好: " + this.fightPrefer + "，护盾: " + (this.defendUseShield ? "开启" : "关闭")
                + "，主手: " + toolName + "，副手: " + offhandName + "，护具: " + armorInfo + "，背包: " + backpackInfo + "（Shift+右键可打开）"));
            return InteractionResult.SUCCESS;
        }
        return result;
    }

    private void pushBackpack(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        String id = itemId(stack.getItem());
        if (id.isBlank()) {
            return;
        }
        ItemStack toStore = stack.copy();
        ItemStack remain = this.backpack.addItem(toStore);
        if (remain.isEmpty()) {
            stack.setCount(0);
        } else {
            stack.setCount(remain.getCount());
        }
        this.toolBackpack.add(id);
        trimBackpack();
    }

    private ItemStack getSlotStack(EquipmentSlot slot) {
        if (slot == EquipmentSlot.MAINHAND) {
            return this.getMainHandItem();
        }
        return super.getItemBySlot(slot);
    }

    private String slotName(EquipmentSlot slot) {
        ItemStack stack = getSlotStack(slot);
        return stack.isEmpty() ? "无" : stack.getHoverName().getString();
    }

    private static String itemId(Item item) {
        if (item == null) {
            return "";
        }
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    private void trimBackpack() {
        int overflow = this.toolBackpack.size() - 16;
        if (overflow > 0) {
            this.toolBackpack.subList(0, overflow).clear();
        }
    }

    private boolean isArrowStack(ItemStack stack) {
        return stack != null && !stack.isEmpty() && (stack.is(ItemTags.ARROWS) || stack.getItem() instanceof ArrowItem);
    }

    private boolean consumeArrowFrom(ItemStack stack) {
        if (!isArrowStack(stack)) {
            return false;
        }
        stack.shrink(1);
        NpcProfileStore.updateNpcRuntimeState(this);
        return true;
    }

    private boolean consumeArrowFromBackpack() {
        for (int i = 0; i < this.backpack.getContainerSize(); i++) {
            ItemStack stack = this.backpack.getItem(i);
            if (!isArrowStack(stack)) {
                continue;
            }
            stack.shrink(1);
            if (stack.isEmpty()) {
                this.backpack.setItem(i, ItemStack.EMPTY);
            }
            NpcProfileStore.updateNpcRuntimeState(this);
            return true;
        }
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            boolean sneaking = this.entityData.get(DATA_SNEAKING);
            if (sneaking && this.getPose() != net.minecraft.world.entity.Pose.CROUCHING) {
                this.setPose(net.minecraft.world.entity.Pose.CROUCHING);
            } else if (!sneaking && this.getPose() == net.minecraft.world.entity.Pose.CROUCHING) {
                this.setPose(net.minecraft.world.entity.Pose.STANDING);
            }
        } else {
            if (this.sneakEnabled && this.getPose() != net.minecraft.world.entity.Pose.CROUCHING) {
                this.setPose(net.minecraft.world.entity.Pose.CROUCHING);
            } else if (!this.sneakEnabled && this.getPose() == net.minecraft.world.entity.Pose.CROUCHING) {
                this.setPose(net.minecraft.world.entity.Pose.STANDING);
            }
        }
    }

    private void refreshMovementSpeed() {
        var movementSpeed = this.getAttribute(Attributes.MOVEMENT_SPEED);
        if (movementSpeed == null) {
            return;
        }
        movementSpeed.setBaseValue(this.sneakEnabled ? BASE_MOVEMENT_SPEED * SNEAK_MOVEMENT_RATIO : BASE_MOVEMENT_SPEED);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (this.tickCount % 10 != 0) {
            return;
        }
        collectNearbyDrops();
        autoWearFromBackpack();
    }

    private void collectNearbyDrops() {
        List<net.minecraft.world.entity.item.ItemEntity> drops = this.level().getEntitiesOfClass(
            net.minecraft.world.entity.item.ItemEntity.class,
            this.getBoundingBox().inflate(2.4D),
            item -> item.isAlive() && !item.getItem().isEmpty()
        );
        boolean changed = false;
        for (net.minecraft.world.entity.item.ItemEntity drop : drops) {
            ItemStack before = drop.getItem();
            ItemStack remain = this.backpack.addItem(before.copy());
            if (remain.getCount() == before.getCount()) {
                continue;
            }
            changed = true;
            drop.setItem(remain);
            if (remain.isEmpty()) {
                drop.discard();
            }
        }
        if (changed) {
            NpcProfileStore.updateNpcRuntimeState(this);
        }
    }

    private void openBackpack(ServerPlayer player) {
        SimpleContainer displayContainer = createDisplayContainer();
        MenuProvider provider = new MenuProvider() {
            @Override
            public Component getDisplayName() {
                return Component.literal(buddyName + " 的背包（前6格: 主手/副手/头/胸/腿/脚）");
            }

            @Override
            public AbstractContainerMenu createMenu(int containerId, net.minecraft.world.entity.player.Inventory inventory, Player p) {
                return ChestMenu.sixRows(containerId, inventory, displayContainer);
            }
        };
        player.openMenu(provider);
    }

    private SimpleContainer createDisplayContainer() {
        BuddyDisplayContainer container = new BuddyDisplayContainer(this, 54);
        container.setItem(0, this.getMainHandItem().copy());
        container.setItem(1, this.getOffhandItem().copy());
        container.setItem(2, this.getItemBySlot(EquipmentSlot.HEAD).copy());
        container.setItem(3, this.getItemBySlot(EquipmentSlot.CHEST).copy());
        container.setItem(4, this.getItemBySlot(EquipmentSlot.LEGS).copy());
        container.setItem(5, this.getItemBySlot(EquipmentSlot.FEET).copy());
        int index = 9;
        for (int i = 0; i < this.backpack.getContainerSize() && index < container.getContainerSize(); i++) {
            ItemStack stack = this.backpack.getItem(i);
            if (!stack.isEmpty()) {
                container.setItem(index++, stack.copy());
            }
        }
        return container;
    }

    private void syncFromDisplay(SimpleContainer container) {
        applyEquippedSlot(EquipmentSlot.MAINHAND, container.getItem(0));
        applyEquippedSlot(EquipmentSlot.OFFHAND, container.getItem(1));
        applyEquippedSlot(EquipmentSlot.HEAD, container.getItem(2));
        applyEquippedSlot(EquipmentSlot.CHEST, container.getItem(3));
        applyEquippedSlot(EquipmentSlot.LEGS, container.getItem(4));
        applyEquippedSlot(EquipmentSlot.FEET, container.getItem(5));

        this.backpack.clearContent();
        int writeIndex = 0;
        for (int i = 6; i < container.getContainerSize() && writeIndex < this.backpack.getContainerSize(); i++) {
            if (i <= 8) {
                continue;
            }
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty()) {
                this.backpack.setItem(writeIndex++, stack.copy());
            }
        }
        NpcProfileStore.updateNpcRuntimeState(this);
    }

    private void applyEquippedSlot(EquipmentSlot slot, ItemStack stack) {
        ItemStack value = stack == null ? ItemStack.EMPTY : stack.copy();
        if (slot == EquipmentSlot.MAINHAND) {
            this.setItemInHand(InteractionHand.MAIN_HAND, value);
        } else {
            this.setItemSlot(slot, value);
        }
        if (value.isEmpty()) {
            manualUnequippedSlots.add(slot);
        } else {
            manualUnequippedSlots.remove(slot);
        }
    }

    private void autoWearFromBackpack() {
        autoWearFromBackpack(false);
    }

    private void autoWearFromBackpack(boolean forceCombatSelection) {
        autoEquipArmorSlot(EquipmentSlot.HEAD);
        autoEquipArmorSlot(EquipmentSlot.CHEST);
        autoEquipArmorSlot(EquipmentSlot.LEGS);
        autoEquipArmorSlot(EquipmentSlot.FEET);
        if (!forceCombatSelection && !"FIGHT".equals(this.currentActivity)) {
            return;
        }
        if (this.defendUseShield && !manualUnequippedSlots.contains(EquipmentSlot.OFFHAND)) {
            autoEquipOffhand(stack -> stack.getItem() instanceof ShieldItem, this::offhandScore);
        }
        if ("ranged".equals(this.fightPrefer) && hasArrowAmmo()) {
            autoEquipMainHand(stack -> stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem, this::toolScore);
            rangedFallbackNotified = false;
            return;
        }
        ItemStack before = this.getMainHandItem().copy();
        autoEquipMainHand(stack -> stack.getItem() instanceof SwordItem || stack.getItem() instanceof AxeItem, this::toolScore);
        if ("ranged".equals(this.fightPrefer) && !hasArrowAmmo()) {
            ItemStack after = this.getMainHandItem();
            if (isRangedWeapon(before) && !isRangedWeapon(after) && !rangedFallbackNotified) {
                notifyOwner("弹药耗尽，已自动切换近战武器：" + after.getHoverName().getString());
                rangedFallbackNotified = true;
            }
        } else {
            rangedFallbackNotified = false;
        }
    }

    private void autoEquipArmorSlot(EquipmentSlot slot) {
        if (manualUnequippedSlots.contains(slot)) {
            return;
        }
        ItemStack current = getSlotStack(slot);
        ItemStack best = takeBestFromBackpack(stack ->
            stack.getItem() instanceof ArmorItem armor && armor.getEquipmentSlot() == slot,
            this::armorScore,
            armorScore(current)
        );
        if (!best.isEmpty()) {
            equipItem(slot, best);
        }
    }

    private void autoEquipMainHand(java.util.function.Predicate<ItemStack> filter, java.util.function.ToDoubleFunction<ItemStack> scorer) {
        if (manualUnequippedSlots.contains(EquipmentSlot.MAINHAND)) {
            return;
        }
        ItemStack current = getMainHandItem();
        double currentScore = filter.test(current) ? scorer.applyAsDouble(current) : -1.0D;
        ItemStack best = takeBestFromBackpack(filter, scorer, currentScore);
        if (!best.isEmpty()) {
            equipItem(EquipmentSlot.MAINHAND, best);
        }
    }

    private void autoEquipOffhand(java.util.function.Predicate<ItemStack> filter, java.util.function.ToDoubleFunction<ItemStack> scorer) {
        if (manualUnequippedSlots.contains(EquipmentSlot.OFFHAND)) {
            return;
        }
        ItemStack current = getOffhandItem();
        ItemStack best = takeBestFromBackpack(filter, scorer, scorer.applyAsDouble(current));
        if (!best.isEmpty()) {
            equipItem(EquipmentSlot.OFFHAND, best);
        }
    }

    private ItemStack takeBestFromBackpack(java.util.function.Predicate<ItemStack> filter, java.util.function.ToDoubleFunction<ItemStack> scorer, double currentScore) {
        int bestSlot = -1;
        double bestScore = currentScore + 0.001D;
        for (int i = 0; i < this.backpack.getContainerSize(); i++) {
            ItemStack stack = this.backpack.getItem(i);
            if (stack.isEmpty() || !filter.test(stack)) {
                continue;
            }
            double score = scorer.applyAsDouble(stack);
            if (score > bestScore) {
                bestScore = score;
                bestSlot = i;
            }
        }
        if (bestSlot < 0) {
            return ItemStack.EMPTY;
        }
        return this.backpack.removeItem(bestSlot, 1);
    }

    private double toolScore(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return -1.0D;
        }
        if (stack.getItem() instanceof CrossbowItem) {
            return 300.0D;
        }
        if (stack.getItem() instanceof BowItem) {
            return 280.0D;
        }
        if (stack.getItem() instanceof SwordItem sword) {
            return 200.0D + sword.getTier().getAttackDamageBonus() * 8.0D;
        }
        if (stack.getItem() instanceof AxeItem axe) {
            return 180.0D + axe.getTier().getAttackDamageBonus() * 8.0D;
        }
        return -1.0D;
    }

    private double offhandScore(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return -1.0D;
        }
        if (isArrowStack(stack)) {
            return 200.0D + stack.getCount();
        }
        if (stack.getItem() instanceof ShieldItem) {
            return 150.0D;
        }
        return -1.0D;
    }

    private double armorScore(ItemStack stack) {
        if (!(stack.getItem() instanceof ArmorItem armor)) {
            return -1.0D;
        }
        return armor.getDefense() * 20.0D + armor.getToughness() * 10.0D;
    }

    private boolean hasArrowInBackpack() {
        for (int i = 0; i < this.backpack.getContainerSize(); i++) {
            if (isArrowStack(this.backpack.getItem(i))) {
                return true;
            }
        }
        return false;
    }

    private EquipmentSlot parseSlot(String key) {
        return switch (key) {
            case "main", "mainhand", "weapon" -> EquipmentSlot.MAINHAND;
            case "off", "offhand" -> EquipmentSlot.OFFHAND;
            case "head", "helmet" -> EquipmentSlot.HEAD;
            case "chest", "chestplate" -> EquipmentSlot.CHEST;
            case "legs", "leggings" -> EquipmentSlot.LEGS;
            case "feet", "boots" -> EquipmentSlot.FEET;
            default -> null;
        };
    }

    private boolean isManagedSlot(EquipmentSlot slot) {
        return slot == EquipmentSlot.MAINHAND || slot == EquipmentSlot.OFFHAND || slot == EquipmentSlot.HEAD
            || slot == EquipmentSlot.CHEST || slot == EquipmentSlot.LEGS || slot == EquipmentSlot.FEET;
    }

    private boolean unequipAndLock(EquipmentSlot slot) {
        if (!isManagedSlot(slot)) {
            return false;
        }
        ItemStack equipped = getSlotStack(slot);
        if (!equipped.isEmpty()) {
            ItemStack remain = this.backpack.addItem(equipped.copy());
            if (remain.isEmpty()) {
                equipped.setCount(0);
            } else {
                equipped.setCount(remain.getCount());
            }
        }
        if (slot == EquipmentSlot.MAINHAND) {
            this.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        } else {
            this.setItemSlot(slot, ItemStack.EMPTY);
        }
        manualUnequippedSlots.add(slot);
        NpcProfileStore.updateNpcRuntimeState(this);
        return true;
    }

    private void runChatTask(QueuedChat task, boolean immediate) {
        Runnable action = () -> {
            ServerPlayer targetPlayer = findOnlinePlayer(task.playerId());
            if (targetPlayer != null) {
                targetPlayer.sendSystemMessage(Component.literal("§7[" + this.buddyName + "] 思考中..."));
            }
            this.llmService.chatAsync(task.prompt()).whenComplete((reply, throwable) -> {
                ServerPlayer current = findOnlinePlayer(task.playerId());
                String result = reply == null || reply.isBlank() ? "收到，但我现在没组织好语言。" : reply;
                if (current != null && !this.level().isClientSide) {
                    current.sendSystemMessage(Component.literal("§a[" + this.buddyName + "] " + result));
                }
                QueuedChat nextTask;
                synchronized (chatQueue) {
                    nextTask = chatQueue.pollFirst();
                    if (nextTask == null) {
                        chatInFlight = false;
                        return;
                    }
                }
                runChatTask(nextTask, false);
            });
        };
        if (immediate) {
            action.run();
            return;
        }
        CompletableFuture.runAsync(action, CompletableFuture.delayedExecutor(CHAT_MIN_INTERVAL_MS, java.util.concurrent.TimeUnit.MILLISECONDS));
    }

    private ServerPlayer findOnlinePlayer(UUID playerId) {
        if (playerId == null || !(this.level() instanceof ServerLevel serverLevel)) {
            return null;
        }
        return serverLevel.getServer().getPlayerList().getPlayer(playerId);
    }

    private boolean isRangedWeapon(ItemStack stack) {
        return !stack.isEmpty() && (stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem);
    }

    private void notifyOwner(String message) {
        if (this.level().isClientSide || message == null || message.isBlank()) {
            return;
        }
        if (this.getOwner() instanceof ServerPlayer owner) {
            owner.sendSystemMessage(Component.literal("§e[" + this.buddyName + "] " + message));
        }
    }

    private static class BuddyDisplayContainer extends SimpleContainer {
        private final BuddyEntity buddy;

        private BuddyDisplayContainer(BuddyEntity buddy, int size) {
            super(size);
            this.buddy = buddy;
        }

        @Override
        public void stopOpen(Player player) {
            super.stopOpen(player);
            if (!buddy.level().isClientSide) {
                buddy.syncFromDisplay(this);
            }
        }
    }

    private record QueuedChat(UUID playerId, String prompt) {
    }
}
