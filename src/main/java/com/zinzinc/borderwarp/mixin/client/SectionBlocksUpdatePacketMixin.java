package com.zinzinc.borderwarp.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.zinzinc.borderwarp.client.ClientView;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ClientboundSectionBlocksUpdatePacket.class)
public abstract class SectionBlocksUpdatePacketMixin {
    @WrapOperation(method = "runUpdates", at = @At(value = "INVOKE", target = "Ljava/util/function/BiConsumer;accept(Ljava/lang/Object;Ljava/lang/Object;)V"))
    private void borderwarp$allClientConsumers(BiConsumer<?, ?> consumer, Object position, Object state, Operation<Void> original) {
        // NeoVoxy 也会再次 runUpdates；在包的公共遍历入口只映射一次，两个消费者坐标才能一致。
        // 集成服务器线程可能检查同一个包，不能把它的真实坐标转换为客户端视图。
        Object pos = Minecraft.getInstance().isSameThread() ? ClientView.image((BlockPos) position) : position;
        original.call(consumer, pos, state);
    }
}
