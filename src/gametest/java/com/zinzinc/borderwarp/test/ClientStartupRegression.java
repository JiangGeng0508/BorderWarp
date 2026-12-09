package com.zinzinc.borderwarp.test;

import com.zinzinc.borderwarp.BorderWarp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Exercises normal run/ mods and config through a fully initialized title screen. */
@EventBusSubscriber(modid = "borderwarp", value = Dist.CLIENT)
public final class ClientStartupRegression {
    private static int ticks, readyTicks;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("borderwarp.startupTest")) return;
        var client = Minecraft.getInstance();
        if (++ticks > 1200) throw new AssertionError("Startup did not reach title screen: " + client.screen);
        if (!(client.screen instanceof TitleScreen) || client.getOverlay() != null) { readyTicks = 0; return; }
        if (++readyTicks == 40) {
            BorderWarp.LOGGER.info("STARTUP COMPLETE PASS: normal run directory, title screen ready, no world opened");
            client.stop();
        }
    }

    private ClientStartupRegression() {}
}
