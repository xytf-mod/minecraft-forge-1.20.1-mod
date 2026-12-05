package com.example.examplemod;

import com.mojang.logging.LogUtils;
import com.example.examplemod.block.ArtifactForgeBlock;
import com.example.examplemod.block.ArtifactForgeBlockEntity;
import com.example.examplemod.client.ArtifactForgeScreen;
import com.example.examplemod.event.TimeSandDropHandler;
import com.example.examplemod.item.MaterialItem;
import com.example.examplemod.item.TimeRewindItem;
import com.example.examplemod.menu.ArtifactForgeMenu;
import com.example.examplemod.network.ModNetwork;
import com.example.examplemod.time.TimeRewindManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;

// The value here should match an entry in the META-INF/mods.toml file
@Mod(ExampleMod.MODID)
public class ExampleMod
{
    // Define mod id in a common place for everything to reference
    public static final String MODID = "examplemod";
    // Directly reference a slf4j logger
    private static final Logger LOGGER = LogUtils.getLogger();
    // Create a Deferred Register to hold Blocks which will all be registered under the "examplemod" namespace
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, MODID);
    // Create a Deferred Register to hold Items which will all be registered under the "examplemod" namespace
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);
    // Create a Deferred Register to hold CreativeModeTabs which will all be registered under the "examplemod" namespace
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);
    // 方块实体与容器菜单
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, MODID);
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(ForgeRegistries.MENU_TYPES, MODID);

    // Creates a new Block with the id "examplemod:example_block", combining the namespace and path
    public static final RegistryObject<Block> EXAMPLE_BLOCK = BLOCKS.register("example_block", () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.STONE)));
    // Creates a new BlockItem with the id "examplemod:example_block", combining the namespace and path
    public static final RegistryObject<Item> EXAMPLE_BLOCK_ITEM = ITEMS.register("example_block", () -> new BlockItem(EXAMPLE_BLOCK.get(), new Item.Properties()));

    // Creates a new food item with the id "examplemod:example_id", nutrition 1 and saturation 2
    public static final RegistryObject<Item> EXAMPLE_ITEM = ITEMS.register("example_item", () -> new Item(new Item.Properties().food(new FoodProperties.Builder()
            .alwaysEat().nutrition(1).saturationMod(2f).build())));

    // 时间回溯道具：右键还原使用者及周围 16 格内方块、实体到 5 秒前
    public static final RegistryObject<Item> TIME_REWIND = ITEMS.register("time_rewind",
            () -> new TimeRewindItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    // 合成材料：时之沙、神器碎片，以及未装沙的沙漏
    public static final RegistryObject<Item> TIME_SAND = ITEMS.register("time_sand",
            () -> new MaterialItem(new Item.Properties(), "item.examplemod.time_sand.lore"));
    public static final RegistryObject<Item> ARTIFACT_SHARD = ITEMS.register("artifact_shard",
            () -> new MaterialItem(new Item.Properties(), "item.examplemod.artifact_shard.lore"));
    public static final RegistryObject<Item> EMPTY_HOURGLASS = ITEMS.register("empty_hourglass",
            () -> new Item(new Item.Properties()));
    // 时间碎片：用于提升沙漏位格
    public static final RegistryObject<Item> TIME_SHARD = ITEMS.register("time_shard",
            () -> new MaterialItem(new Item.Properties(), "item.examplemod.time_shard.lore"));
    // 永昼时芯：把破损时间沙漏提升为普通
    public static final RegistryObject<Item> ETERNAL_DAY_CORE = ITEMS.register("eternal_day_core",
            () -> new MaterialItem(new Item.Properties(), "item.examplemod.eternal_day_core.lore"));
    // 光阴残骸：破损升普通所需的附加材料
    public static final RegistryObject<Item> TIME_REMNANT = ITEMS.register("time_remnant",
            () -> new MaterialItem(new Item.Properties(), "item.examplemod.time_remnant.lore"));

    // 神器锻造台：初级 / 中级 / 高级三个方块，共用方块实体与界面
    public static final RegistryObject<Block> ARTIFACT_FORGE_BASIC = BLOCKS.register("artifact_forge_basic",
            () -> new ArtifactForgeBlock(forgeProperties(), 1));
    public static final RegistryObject<Block> ARTIFACT_FORGE_INTERMEDIATE = BLOCKS.register("artifact_forge_intermediate",
            () -> new ArtifactForgeBlock(forgeProperties(), 2));
    public static final RegistryObject<Block> ARTIFACT_FORGE_ADVANCED = BLOCKS.register("artifact_forge_advanced",
            () -> new ArtifactForgeBlock(forgeProperties(), 3));
    public static final RegistryObject<Item> ARTIFACT_FORGE_BASIC_ITEM = ITEMS.register("artifact_forge_basic",
            () -> new BlockItem(ARTIFACT_FORGE_BASIC.get(), new Item.Properties()));
    public static final RegistryObject<Item> ARTIFACT_FORGE_INTERMEDIATE_ITEM = ITEMS.register("artifact_forge_intermediate",
            () -> new BlockItem(ARTIFACT_FORGE_INTERMEDIATE.get(), new Item.Properties()));
    public static final RegistryObject<Item> ARTIFACT_FORGE_ADVANCED_ITEM = ITEMS.register("artifact_forge_advanced",
            () -> new BlockItem(ARTIFACT_FORGE_ADVANCED.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<ArtifactForgeBlockEntity>> ARTIFACT_FORGE_BE =
            BLOCK_ENTITIES.register("artifact_forge", () -> BlockEntityType.Builder
                    .of(ArtifactForgeBlockEntity::new, ARTIFACT_FORGE_BASIC.get(),
                            ARTIFACT_FORGE_INTERMEDIATE.get(), ARTIFACT_FORGE_ADVANCED.get()).build(null));
    public static final RegistryObject<MenuType<ArtifactForgeMenu>> ARTIFACT_FORGE_MENU = MENUS.register(
            "artifact_forge", () -> IForgeMenuType.create(
                    (id, inventory, data) -> new ArtifactForgeMenu(id, inventory, data.readBlockPos())));

    // Creates a creative tab with the id "examplemod:example_tab" for the example item, that is placed after the combat tab
    public static final RegistryObject<CreativeModeTab> EXAMPLE_TAB = CREATIVE_MODE_TABS.register("example_tab", () -> CreativeModeTab.builder()
            .withTabsBefore(CreativeModeTabs.COMBAT)
            .icon(() -> EXAMPLE_ITEM.get().getDefaultInstance())
            .displayItems((parameters, output) -> {
                output.accept(EXAMPLE_ITEM.get()); // Add the example item to the tab. For your own tabs, this method is preferred over the event
            }).build());

    private static BlockBehaviour.Properties forgeProperties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                .strength(3.5F).requiresCorrectToolForDrops().sound(SoundType.METAL);
    }

    public ExampleMod(FMLJavaModLoadingContext context)
    {
        IEventBus modEventBus = context.getModEventBus();

        // Register the commonSetup method for modloading
        modEventBus.addListener(this::commonSetup);

        // Register the Deferred Register to the mod event bus so blocks get registered
        BLOCKS.register(modEventBus);
        // Register the Deferred Register to the mod event bus so items get registered
        ITEMS.register(modEventBus);
        // Register the Deferred Register to the mod event bus so tabs get registered
        CREATIVE_MODE_TABS.register(modEventBus);
        // 注册方块实体与菜单
        BLOCK_ENTITIES.register(modEventBus);
        MENUS.register(modEventBus);
        // 注册网络通道（锻造台一键升级请求）
        ModNetwork.register();

        // Register ourselves for server and other game events we are interested in
        MinecraftForge.EVENT_BUS.register(this);
        // Register the time rewind recorder (server tick / logout / server stop)
        MinecraftForge.EVENT_BUS.register(TimeRewindManager.EventHandlers.class);
        // 挖沙子额外掉落时之沙
        MinecraftForge.EVENT_BUS.register(TimeSandDropHandler.class);

        // Register the item to a creative tab
        modEventBus.addListener(this::addCreative);

        // Register our mod's ForgeConfigSpec so that Forge can create and load the config file for us
        context.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        // 服务端配置（冷却时间等），单人游戏位于 saves/<世界>/serverconfig/examplemod-server.toml
        context.registerConfig(ModConfig.Type.SERVER, Config.SERVER_SPEC);
    }

    private void commonSetup(final FMLCommonSetupEvent event)
    {
        // Some common setup code
        LOGGER.info("HELLO FROM COMMON SETUP");

        if (Config.logDirtBlock)
            LOGGER.info("DIRT BLOCK >> {}", ForgeRegistries.BLOCKS.getKey(Blocks.DIRT));

        LOGGER.info(Config.magicNumberIntroduction + Config.magicNumber);

        Config.items.forEach((item) -> LOGGER.info("ITEM >> {}", item.toString()));
    }

    // Add the example block item to the building blocks tab
    private void addCreative(BuildCreativeModeTabContentsEvent event)
    {
        if (event.getTabKey() == CreativeModeTabs.BUILDING_BLOCKS)
            event.accept(EXAMPLE_BLOCK_ITEM);
        // 材料放入原料标签页，空沙漏与成品放在工具与实用物品
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            event.accept(TIME_SAND);
            event.accept(ARTIFACT_SHARD);
            event.accept(TIME_SHARD);
            event.accept(ETERNAL_DAY_CORE);
            event.accept(TIME_REMNANT);
        }
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(TIME_REWIND);
            event.accept(EMPTY_HOURGLASS);
        }
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(ARTIFACT_FORGE_BASIC_ITEM);
            event.accept(ARTIFACT_FORGE_INTERMEDIATE_ITEM);
            event.accept(ARTIFACT_FORGE_ADVANCED_ITEM);
        }
    }

    // You can use SubscribeEvent and let the Event Bus discover methods to call
    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event)
    {
        // Do something when the server starts
        LOGGER.info("HELLO from server starting");
    }

    // You can use EventBusSubscriber to automatically register all static methods in the class annotated with @SubscribeEvent
    @Mod.EventBusSubscriber(modid = MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class ClientModEvents
    {
        @SubscribeEvent
        public static void onClientSetup(FMLClientSetupEvent event)
        {
            // Some client setup code
            LOGGER.info("HELLO FROM CLIENT SETUP");
            LOGGER.info("MINECRAFT NAME >> {}", Minecraft.getInstance().getUser().getName());
            MenuScreens.register(ARTIFACT_FORGE_MENU.get(), ArtifactForgeScreen::new);
        }
    }
}
