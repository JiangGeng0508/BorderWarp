package com.zinzinc.borderwarp.compat;

import java.util.List;
import java.util.Set;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** 在启动扫描阶段决定可选联动，不能用 Class.forName 提前定义 Voxy 的目标类。 */
public final class VoxyMixinPlugin implements IMixinConfigPlugin {
    private boolean voxy;
    private boolean sable, simulated;
    @Override public void onLoad(String mixinPackage) {
        var mods = LoadingModList.get();
        voxy = FMLLoader.getDist() == Dist.CLIENT && mods != null && mods.getModFileById("voxy") != null;
        sable = mods != null && mods.getModFileById("sable") != null;
        simulated = mods != null && mods.getModFileById("simulated") != null;
    }
    @Override public boolean shouldApplyMixin(String target, String mixin) {
        if (mixin.contains(".compat.sable.")) return sable;
        if (mixin.contains(".compat.simulated.")) return sable && simulated;
        return !mixin.contains(".compat.voxy.") || voxy;
    }
    @Override public String getRefMapperConfig() { return null; }
    @Override public List<String> getMixins() { return null; }
    @Override public void acceptTargets(Set<String> mine, Set<String> others) {}
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
