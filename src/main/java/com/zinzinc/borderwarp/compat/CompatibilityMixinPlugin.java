package com.zinzinc.borderwarp.compat;

import java.util.List;
import java.util.Set;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLLoader;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Select optional mixins from loader metadata before defining any target classes. */
public final class CompatibilityMixinPlugin implements IMixinConfigPlugin {
    private boolean voxy;
    private boolean sable, simulated;
    @Override public void onLoad(String mixinPackage) {
        sable = supported(OptionalMod.SABLE);
        simulated = sable && supported(OptionalMod.SIMULATED);
        voxy = FMLLoader.getDist() == Dist.CLIENT && supported(OptionalMod.VOXY);
    }

    private static boolean supported(OptionalMod mod) {
        String version = mod.installedVersion();
        if (version != null && !mod.supports(version)) {
            LoggerFactory.getLogger("BorderWarp").warn("Skipping BorderWarp integration for {} {} (supported: {})",
                    mod.id(), version, mod.supportedVersion());
        }
        return mod.supports(version);
    }
    @Override public boolean shouldApplyMixin(String target, String mixin) {
        if (mixin.contains(".compat.sable.")) return sable;
        if (mixin.contains(".compat.simulated.")) return sable && simulated;
        return mixin.contains(".compat.voxy.") && voxy;
    }
    @Override public String getRefMapperConfig() { return null; }
    @Override public List<String> getMixins() { return null; }
    @Override public void acceptTargets(Set<String> mine, Set<String> others) {}
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
