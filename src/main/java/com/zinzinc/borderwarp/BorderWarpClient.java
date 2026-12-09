package com.zinzinc.borderwarp;

import com.zinzinc.borderwarp.client.ClientView;
import com.zinzinc.borderwarp.client.ClientImages;
import com.zinzinc.borderwarp.client.compat.VoxyCompatibility;
import com.zinzinc.borderwarp.network.VehicleWarpPayload;
import com.zinzinc.borderwarp.network.WrapPayload;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

@Mod(value = BorderWarp.MODID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = BorderWarp.MODID, value = Dist.CLIENT)
public final class BorderWarpClient {
    public BorderWarpClient(ModContainer container) {
        VoxyCompatibility.install();
        VehicleWarpPayload.clientHandler = ClientImages::shiftVehicle;
        WrapPayload.clientHandler = ClientView::prepare;
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        Topology.clearClient();
        ClientView.clear();
        VoxyCompatibility.clear();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Pre event) { ClientImages.updateImages(); VoxyCompatibility.tick(); }
}
