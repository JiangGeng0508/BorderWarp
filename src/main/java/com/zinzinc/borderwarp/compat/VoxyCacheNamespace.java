package com.zinzinc.borderwarp.compat;

import com.zinzinc.borderwarp.world.WrapBounds;

/** 显示坐标 LoD 与真实坐标 LoD 分库存储；跨界偏移不能进入库名，否则每次跨界都会换库。 */
public final class VoxyCacheNamespace {
    public static String isolate(String original, WrapBounds bounds) {
        return bounds == null ? original : original + "_borderwarp_view_v1_"
                + bounds.minX() + "_" + bounds.maxX() + "_" + bounds.minZ() + "_" + bounds.maxZ();
    }
    private VoxyCacheNamespace() {}
}
