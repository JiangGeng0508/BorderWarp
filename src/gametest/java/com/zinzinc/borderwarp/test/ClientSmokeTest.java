package com.zinzinc.borderwarp.test;

import com.zinzinc.borderwarp.BorderWarp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import com.zinzinc.borderwarp.Topology;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = "borderwarp", value = Dist.CLIENT)
public final class ClientSmokeTest {
    private static int phase, ticks;
    private static boolean creating, muted;
    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        boolean natural = Boolean.getBoolean("borderwarp.naturalChunkTest");
        boolean voxy = Boolean.getBoolean("borderwarp.voxySmoke");
        if (!Boolean.getBoolean("borderwarp.smokeTest") && !voxy && !natural) return;
        var minecraft = Minecraft.getInstance();
        if (!muted) {
            minecraft.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(0.0);
            muted = true;
        }
        if (!creating && (minecraft.screen instanceof TitleScreen || minecraft.screen instanceof AccessibilityOnboardingScreen)) {
            creating = true;
            minecraft.options.pauseOnLostFocus = false;
            minecraft.getTutorial().setStep(TutorialSteps.NONE);
            if (voxy) minecraft.options.renderDistance().set(4);
            if (natural) NaturalChunkLoadingRegression.startWatchdog(minecraft);
            if (natural && System.getProperty("borderwarp.naturalWorld") != null) {
                minecraft.createWorldOpenFlows().openWorld(System.getProperty("borderwarp.naturalWorld"),
                        () -> minecraft.setScreen(new TitleScreen()));
                return;
            }
            minecraft.createWorldOpenFlows().createFreshLevel("BorderWarp-Smoke-" + System.currentTimeMillis(),
                    new LevelSettings("BorderWarp Smoke", GameType.CREATIVE, false, natural ? Difficulty.NORMAL : Difficulty.PEACEFUL, true,
                            new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(natural ? 1837103329070135674L : 42, natural, false),
                    WorldPresets::createNormalWorldDimensions, new TitleScreen());
            return;
        }
        if (natural) { NaturalChunkLoadingRegression.tick(minecraft); return; }
        if (minecraft.level == null || minecraft.player == null || minecraft.gameMode == null) return;
        if (minecraft.screen != null) return;
        if (voxy) { VoxyCompatibilitySmoke.tick(minecraft); return; }
        if (Boolean.getBoolean("borderwarp.sableSeamTest")) { SableSeamSmoke.tick(minecraft); return; }
        if (Boolean.getBoolean("borderwarp.sableAssemblyTest")) { SableAssemblySmoke.tick(minecraft); return; }
        if (Boolean.getBoolean("borderwarp.chunkLoadingTest")) { ClientChunkLoadingRegression.tick(minecraft); return; }
        if (phase == 0 && Topology.bounds(minecraft.level) != null
                && minecraft.level.getBlockState(new BlockPos(125, 150, 0)).is(Blocks.LIGHT_BLUE_CONCRETE)
                && Math.abs(minecraft.player.getY() - 151) < 0.1
                && minecraft.level.getBlockState(new BlockPos(128, 150, 0)).is(Blocks.LIME_CONCRETE)) {
            if (!Topology.bounds(minecraft.level).equals(new com.zinzinc.borderwarp.world.WrapBounds(-128, 128, -128, 128)))
                throw new AssertionError("Client did not receive the server topology");
            phase = 1; ticks = 0;
            BorderWarp.LOGGER.info("SMOKE CLIENT PASS: opposite terrain arrived as an image beyond X=128");
            if (Boolean.getBoolean("borderwarp.traversalTest")) {
                ClientTraversalRegression.start(); phase = 7;
            }
        } else if (phase == 1) {
            if (++ticks % 100 == 0) {
                Screenshot.grab(minecraft.gameDirectory, "before-crossing-" + ticks + ".png", minecraft.getMainRenderTarget(), message -> {});
                BorderWarp.LOGGER.info("SMOKE diagnostic tick={} player={} camera={} floor={} front={}", ticks,
                        minecraft.player.position(), minecraft.gameRenderer.getMainCamera().getPosition(),
                        minecraft.level.getBlockState(new BlockPos(128,150,0)), minecraft.level.getBlockState(new BlockPos(128,152,0)));
            }
            if (ticks == 100) Screenshot.grab(minecraft.gameDirectory, "before-crossing.png", minecraft.getMainRenderTarget(), message -> {});
            if (ticks > 120) {
                minecraft.gameMode.startDestroyBlock(new BlockPos(128, 151, 0), Direction.WEST);
                phase = 2; ticks = 0;
            }
        } else if (phase == 2 && ++ticks > 80) {
            minecraft.options.keyUp.setDown(true);
            phase = 3; ticks = 0;
        } else if (phase == 3) {
            if (Topology.bounds(minecraft.level).wrapX(minecraft.player.getX()) < -120) {
                minecraft.options.keyUp.setDown(false);
                BorderWarp.LOGGER.info("SMOKE CLIENT PASS: normal movement crossed the seam; client position {}", minecraft.player.position());
                phase = 4; ticks = 0;
            } else if (++ticks > 400) {
                minecraft.options.keyUp.setDown(false);
                BorderWarp.LOGGER.error("SMOKE CLIENT FAIL: movement did not cross within 400 ticks");
                phase = 4; ticks = 0;
            }
        } else if (phase == 4) {
            if (++ticks == 40) Screenshot.grab(minecraft.gameDirectory, "after-crossing.png", minecraft.getMainRenderTarget(), message -> {});
            if (ticks > 240 && minecraft.player.isPassenger() && Topology.bounds(minecraft.level).wrapX(minecraft.player.getX()) > 120) {
                minecraft.options.keyUp.setDown(true);
                phase = 5; ticks = 0;
            } else if (ticks > 400) {
                BorderWarp.LOGGER.error("SMOKE CLIENT FAIL: boat fixture not ready");
                minecraft.stop();
            }
        } else if (phase == 5) {
            if (Topology.bounds(minecraft.level).wrapX(minecraft.player.getX()) < -120) {
                minecraft.options.keyUp.setDown(false);
                BorderWarp.LOGGER.info("SMOKE CLIENT {}: controlled boat crossed with passenger attached={}",
                        minecraft.player.isPassenger() ? "PASS" : "FAIL", minecraft.player.isPassenger());
                phase = 6; ticks = 0;
            } else if (++ticks > 400) {
                minecraft.options.keyUp.setDown(false);
                BorderWarp.LOGGER.error("SMOKE CLIENT FAIL: controlled boat did not cross");
                phase = 6; ticks = 0;
            }
        } else if (phase == 6) {
            if (++ticks == 40) Screenshot.grab(minecraft.gameDirectory, "boat-crossing.png", minecraft.getMainRenderTarget(), message -> {});
            if (ticks > 100) {
                ClientTraversalRegression.start();
                phase = 7;
            }
        }
    }
}
