package dev.grapple.client;

import dev.grapple.Grapple;
import net.minecraft.resources.Identifier;
import net.minecraftforge.client.event.AddFramePassEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;

public final class ClientSetup {
    private ClientSetup() {}

    public static void register() {
        TickEvent.ClientTickEvent.Post.BUS.addListener(event -> ClientHooks.tick());
        TickEvent.PlayerTickEvent.Pre.BUS.addListener(event -> ClientHooks.beforeMove(event.player()));
        TickEvent.PlayerTickEvent.Post.BUS.addListener(event -> ClientHooks.afterMove(event.player()));
        ClientPlayerNetworkEvent.LoggingOut.BUS.addListener(event -> ClientHooks.clear());
        AddFramePassEvent.BUS.addListener((AddFramePassEvent event) -> event.addPass(
                Identifier.fromNamespaceAndPath(Grapple.MODID, "ropes"), new RopeRenderer()));
    }
}
