package com.poser.hbmadd.rbmk;

import net.minecraft.util.math.BlockPos;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 顶盖动画时的竖直跳动偏移表（单位：格）。
 *
 * <p>顶盖方块（hbmadd:rbmk_lid_plate）的碰撞体积会读这里的值整体向上/向下平移，
 * 所以顶盖在动画里向上跳起、再落回去的时候，玩家站上去的碰撞面也跟着一起动；
 * 顶盖爆炸掀飞变成实体之后，方块被清成空气，表里的条目也一起清掉 —— 没有碰撞体积。</p>
 *
 * <p>服务端由 ShowManager 每 tick 写；客户端由 PacketCoverAnim 同步写入。</p>
 */
public final class LidJump {

    public static final Map<BlockPos, Double> OFFSETS = new ConcurrentHashMap<BlockPos, Double>();

    private LidJump() {
    }

    /** 当前偏移（格），没有记录或者小于 0 都当 0 */
    public static double get(BlockPos pos) {
        if (pos == null) return 0.0D;
        Double v = OFFSETS.get(pos);
        if (v == null) return 0.0D;
        double d = v.doubleValue();
        if (Double.isNaN(d) || d <= 0.0D) return 0.0D;
        return Math.min(d, 2.0D);
    }

    public static void set(BlockPos pos, double offset) {
        if (pos == null) return;
        if (offset > 1.0E-4D) OFFSETS.put(pos, offset);
        else OFFSETS.remove(pos);
    }

    public static void clear(BlockPos pos) {
        if (pos != null) OFFSETS.remove(pos);
    }
}