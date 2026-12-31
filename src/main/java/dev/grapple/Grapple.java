package dev.grapple;

import dev.grapple.client.ClientSetup;
import dev.grapple.net.Network;
import dev.grapple.server.HookManager;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(Grapple.MODID)
public final class Grapple {
    public static final String MODID = "grapple";

    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);

    public static final RegistryObject<Item> HOOK = ITEMS.register("grappling_hook",
            () -> new GrapplingHookItem(new Item.Properties().setId(ITEMS.key("grappling_hook")).stacksTo(1)));

    public Grapple(FMLJavaModLoadingContext context) {
        ITEMS.register(context.getModBusGroup());
        Network.init();
        HookManager.register();
        BuildCreativeModeTabContentsEvent.BUS.addListener(Grapple::addToTab);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ClientSetup.register();
        }
    }

    private static void addToTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(HOOK);
        }
    }
}
