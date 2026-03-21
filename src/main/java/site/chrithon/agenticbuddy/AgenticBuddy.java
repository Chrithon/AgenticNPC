package site.chrithon.agenticbuddy;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import site.chrithon.agenticbuddy.command.BuddyCommand;
import site.chrithon.agenticbuddy.config.GlobalConfig;
import site.chrithon.agenticbuddy.entity.BuddyEntity;
import net.minecraft.world.phys.AABB;
import java.util.List;
import java.util.regex.Pattern;

// The value here should match an entry in the META-INF/neoforge.mods.toml file
@Mod(AgenticBuddy.MODID)
public class AgenticBuddy {
    // Define mod id in a common place for everything to reference
    public static final String MODID = "agenticbuddy";
    // Directly reference a slf4j logger
    public static final Logger LOGGER = LogUtils.getLogger();
    // Create a Deferred Register to hold Blocks which will all be registered under the "agenticbuddy" namespace
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MODID);
    // Create a Deferred Register to hold Items which will all be registered under the "agenticbuddy" namespace
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    // Create a Deferred Register to hold CreativeModeTabs which will all be registered under the "agenticbuddy" namespace
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    // Create a Deferred Register for Entity Types
    public static final DeferredRegister<net.minecraft.world.entity.EntityType<?>> ENTITY_TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, MODID);

    // Register BuddyEntity
    public static final DeferredHolder<net.minecraft.world.entity.EntityType<?>, net.minecraft.world.entity.EntityType<site.chrithon.agenticbuddy.entity.BuddyEntity>> BUDDY_ENTITY = ENTITY_TYPES.register("buddy",
            () -> net.minecraft.world.entity.EntityType.Builder.<site.chrithon.agenticbuddy.entity.BuddyEntity>of(site.chrithon.agenticbuddy.entity.BuddyEntity::new, net.minecraft.world.entity.MobCategory.CREATURE)
                    .sized(0.6F, 1.95F) // roughly player size
                    .clientTrackingRange(8)
                    .build("buddy"));

    // Creates a new Block with the id "agenticbuddy:example_block", combining the namespace and path
    public static final DeferredBlock<Block> EXAMPLE_BLOCK = BLOCKS.registerSimpleBlock("example_block", BlockBehaviour.Properties.of().mapColor(MapColor.STONE));
    // Creates a new BlockItem with the id "agenticbuddy:example_block", combining the namespace and path
    public static final DeferredItem<BlockItem> EXAMPLE_BLOCK_ITEM = ITEMS.registerSimpleBlockItem("example_block", EXAMPLE_BLOCK);

    // Creates a new food item with the id "agenticbuddy:example_id", nutrition 1 and saturation 2
    public static final DeferredItem<Item> EXAMPLE_ITEM = ITEMS.registerSimpleItem("example_item", new Item.Properties().food(new FoodProperties.Builder()
            .alwaysEdible().nutrition(1).saturationModifier(2f).build()));

    // Creates a creative tab with the id "agenticbuddy:example_tab" for the example item, that is placed after the combat tab
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> EXAMPLE_TAB = CREATIVE_MODE_TABS.register("example_tab", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.agenticbuddy")) //The language key for the title of your CreativeModeTab
            .withTabsBefore(CreativeModeTabs.COMBAT)
            .icon(() -> EXAMPLE_ITEM.get().getDefaultInstance())
            .displayItems((parameters, output) -> {
                output.accept(EXAMPLE_ITEM.get()); // Add the example item to the tab. For your own tabs, this method is preferred over the event
            }).build());

    // The constructor for the mod class is the first code that is run when your mod is loaded.
    // FML will recognize some parameter types like IEventBus or ModContainer and pass them in automatically.
    public AgenticBuddy(IEventBus modEventBus, ModContainer modContainer) {
        // Register the commonSetup method for modloading
        modEventBus.addListener(this::commonSetup);

        // Register the Deferred Register to the mod event bus so blocks get registered
        BLOCKS.register(modEventBus);
        // Register the Deferred Register to the mod event bus so items get registered
        ITEMS.register(modEventBus);
        // Register the Deferred Register to the mod event bus so tabs get registered
        CREATIVE_MODE_TABS.register(modEventBus);
        // Register entities
        ENTITY_TYPES.register(modEventBus);

        // Register ourselves for server and other game events we are interested in.
        // Note that this is necessary if and only if we want *this* class (AgenticBuddy) to respond directly to events.
        // Do not add this line if there are no @SubscribeEvent-annotated functions in this class, like onServerStarting() below.
        NeoForge.EVENT_BUS.register(this);

        // Register the item to a creative tab
        modEventBus.addListener(this::addCreative);

        // Register our mod's ModConfigSpec so that FML can create and load the config file for us
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);

        modEventBus.addListener(this::registerEntityAttributes);
    }

    private void registerEntityAttributes(net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent event) {
        event.put(BUDDY_ENTITY.get(), site.chrithon.agenticbuddy.entity.BuddyEntity.createAttributes().build());
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        // Some common setup code
        LOGGER.info("HELLO FROM COMMON SETUP");

        if (Config.LOG_DIRT_BLOCK.getAsBoolean()) {
            LOGGER.info("DIRT BLOCK >> {}", BuiltInRegistries.BLOCK.getKey(Blocks.DIRT));
        }

        LOGGER.info("{}{}", Config.MAGIC_NUMBER_INTRODUCTION.get(), Config.MAGIC_NUMBER.getAsInt());

        Config.ITEM_STRINGS.get().forEach((item) -> LOGGER.info("ITEM >> {}", item));
    }

    // Add the example block item to the building blocks tab
    private void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.BUILDING_BLOCKS) {
            event.accept(EXAMPLE_BLOCK_ITEM);
        }
    }

    // You can use SubscribeEvent and let the Event Bus discover methods to call
    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
        // Do something when the server starts
        LOGGER.info("HELLO from server starting");
        GlobalConfig.load(); // Load global configuration when server starts
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        BuddyCommand.register(event.getDispatcher());
    }

    @SubscribeEvent
    public void onServerChat(ServerChatEvent event) {
        String rawText = event.getRawText();
        if (rawText == null || rawText.isBlank()) {
            return;
        }

        String normalized = rawText.replace('＠', '@');
        if (!normalized.contains("@")) {
            return;
        }

        net.minecraft.server.level.ServerPlayer player = event.getPlayer();
        AABB searchBox = player.getBoundingBox().inflate(128.0);
        List<BuddyEntity> buddies = player.level().getEntitiesOfClass(BuddyEntity.class, searchBox);
        boolean matched = false;

        for (BuddyEntity buddy : buddies) {
            String buddyName = buddy.getBuddyName();
            if (buddyName == null || buddyName.isBlank()) {
                continue;
            }
            String mention = "@" + buddyName;
            if (!normalized.toLowerCase().contains(mention.toLowerCase())) {
                continue;
            }

            event.setCanceled(true);
            matched = true;
            String chatContent = Pattern.compile("(?i)" + Pattern.quote(mention)).matcher(normalized).replaceFirst("").trim();
            if (chatContent.isEmpty()) {
                player.sendSystemMessage(Component.literal("§e请在 @" + buddyName + " 后输入要说的话。"));
            } else {
                buddy.chat(chatContent, player);
            }
            break;
        }
        if (!matched) {
            player.sendSystemMessage(Component.literal("§e附近 128 格内未找到被 @ 的 Buddy，请确认名字是否正确。"));
        }
    }
}
