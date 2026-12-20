package com.poser.hbmadd.rbmk;

import java.util.ArrayList;
import java.util.List;

/**
 * 顶盖板布局：把整块板拆成每个 1x1 盖板相对中心的位置，压成一个字符串。
 *
 * <p>参考 HBMZZ 的 RbmkLayout：偏移按<b>半格</b>存储（乘 2 的整数），
 * 格式为 {@code dx,dz;dx,dz;...}；dx / dz 是相对板子中心的<b>方块角</b>偏移，
 * 所以偶数宽的堆也能正好居中，不会向一边偏半格。</p>
 */
public final class CapLayout {

    private CapLayout() {
    }

    /** entries：每个元素 int[]{dx,dz}，dx/dz 已经是乘 2 的整数偏移 */
    public static String encode(List<int[]> entries) {
        StringBuilder out = new StringBuilder();
        if (entries == null) {
            return "";
        }
        boolean first = true;
        for (int[] entry : entries) {
            if (entry == null || entry.length < 2) {
                continue;
            }
            if (!first) {
                out.append(';');
            }
            first = false;
            out.append(entry[0]).append(',').append(entry[1]);
            if (entry.length >= 3 && entry[2] != 0) {
                out.append(',').append(entry[2]);
            }
        }
        return out.toString();
    }

    /** 解析失败不抛异常：坏掉的一格丢掉，别让一次渲染把客户端带走。 */
    public static List<int[]> decode(String layout) {
        List<int[]> entries = new ArrayList<int[]>();
        if (layout == null || layout.isEmpty()) {
            return entries;
        }
        for (String item : layout.split(";")) {
            String[] parts = item.split(",");
            if (parts.length < 2 || parts.length > 3) {
                continue;
            }
            try {
                int dx = Integer.parseInt(parts[0].trim());
                int dz = Integer.parseInt(parts[1].trim());
                int lift = parts.length >= 3 ? Integer.parseInt(parts[2].trim()) : 0;
                entries.add(new int[]{dx, dz, lift});
            } catch (NumberFormatException ignored) {
                // 一格坏掉，不是一整块板坏掉
            }
        }
        return entries;
    }

    /**
     * 板子沿 Z 轴一半的厚度（格）：侧躺落地时用它把盖板抬到刚好立在地上，
     * 而不是半个板子插进地面。
     */
    public static double halfDepth(String layout) {
        double max = 0.5D;
        for (int[] entry : decode(layout)) {
            double z0 = entry[1] / 2.0D;
            max = Math.max(max, Math.max(z0 + 1.0D, -z0));
        }
        return max;
    }

    /** 板子半宽（格），用来算顶盖在回家系绳上的活动半径。 */
    public static double radius(String layout) {
        double max = 0.0D;
        for (int[] entry : decode(layout)) {
            double dx = entry[0] / 2.0D;
            double dz = entry[1] / 2.0D;
            max = Math.max(max, Math.max(Math.abs(dx), Math.abs(dz)) + 1.0D);
        }
        return max;
    }
}
