package com.poser.hbmadd.client;

/** 运行时调参用的全局值，客户端命令 /hbmadd 会改，渲染每帧读。 */
public class TuneState {

    /** 默认值 = 游戏启动时自动执行 /hbmadd off -0.5 1 -0.5 的结果 */
    public static final double DEF_OFF_X = -0.5D;
    public static final double DEF_OFF_Y = 1.0D;
    public static final double DEF_OFF_Z = -0.5D;

    public static double offX = DEF_OFF_X;
    public static double offY = DEF_OFF_Y;
    public static double offZ = DEF_OFF_Z;

    /** 顶板贴图 UV 偏移（0~1 为单位，允许超出） */
    public static double uvU = 0.0D;
    public static double uvV = 0.0D;

    /** 贴图整体缩放，让图上某个点对准某个位置 */
    public static double uvScale = 1.0D;

    public static void reset() {
        offX = DEF_OFF_X;
        offY = DEF_OFF_Y;
        offZ = DEF_OFF_Z;
        uvU = 0.0D;
        uvV = 0.0D;
        uvScale = 1.0D;
    }

    public static String describe() {
        return String.format("offX=%.2f offY=%.2f offZ=%.2f uvU=%.3f uvV=%.3f uvScale=%.3f",
                offX, offY, offZ, uvU, uvV, uvScale);
    }
}
