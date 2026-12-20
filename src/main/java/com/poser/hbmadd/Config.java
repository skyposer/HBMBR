package com.poser.hbmadd;

import net.minecraftforge.common.config.Configuration;

import java.io.File;

public class Config {

    public static double coverOffsetX = 0.5D;
    public static double coverOffsetY = 1.0D;
    public static double coverOffsetZ = 0.5D;

    public static boolean enableCovers = true;
    /** 盖板贴图如果要半透明（不是单纯挖空），渲染层改成 translucent */
    public static boolean lidTranslucent = false;
    public static boolean enableShow = true;
    public static boolean enablePositiveFeedback = true;
    public static double feedbackRate = 0.02D;

    public static int jitterTicks = 28;
    public static int hopTicks = 16;
    public static int hopRest = 6;
    public static int hopCount = 4;
    public static int flyTicks = 55;
    public static int showTicks = 110;
    public static int h2DelayTicks = 200;
    public static double h2ExplosionPower = 18.0D;
    public static double leakRadPerTick = 30.0D;

    public static void load(File file) {
        Configuration cfg = new Configuration(file);
        try {
            cfg.load();
            // 旧配置文件里存着上一版的错偏移（-0.5 / 60 tick），升级时直接改写一次，
            // 否则改代码默认值对已经生成过 cfg 的存档完全无效
            int ver = cfg.getInt("cfgVersion", "general", 0, 0, 100, "internal, do not edit");
            if (ver < 3) {
                cfg.get("cover", "coverOffsetX", -0.5F).set(0.5F);
                cfg.get("cover", "coverOffsetY", 1.0F).set(1.0F);
                cfg.get("cover", "coverOffsetZ", -0.5F).set(0.5F);
                cfg.get("show", "showTicks", 130).set(110);
                cfg.get("show", "h2DelayTicks", 60).set(80);
                ver = 3;
            }
            if (ver < 4) {
                cfg.get("show", "showTicks", 60).set(110);
                cfg.get("show", "hopTicks", 16).set(16);
                cfg.get("show", "hopRest", 6).set(6);
                ver = 4;
            }
            if (ver < 5) {
                // 1.3.1：蒸汽爆炸 → 氢气爆炸固定 200 tick（10 秒）
                cfg.get("show", "h2DelayTicks", 80).set(200);
                ver = 5;
            }
            cfg.get("general", "cfgVersion", 5).set(ver);

            cfg.setCategoryComment("cover", "RBMK cover blocks above lidded columns");
            coverOffsetX = cfg.getFloat("coverOffsetX", "cover", (float) coverOffsetX, -1.5F, 1.5F,
                    "Horizontal X offset of the cover model (blocks). Non-control columns only.");
            coverOffsetY = cfg.getFloat("coverOffsetY", "cover", (float) coverOffsetY, -1.5F, 2.5F,
                    "Vertical Y offset of the cover model (blocks). Applied to every lidded column.");
            coverOffsetZ = cfg.getFloat("coverOffsetZ", "cover", (float) coverOffsetZ, -1.5F, 1.5F,
                    "Horizontal Z offset of the cover model (blocks). Non-control columns only.");
            enableCovers = cfg.getBoolean("enableCovers", "cover", true, "Place cover blocks above lidded RBMK columns");
            lidTranslucent = cfg.getBoolean("lidTranslucent", "cover", false,
                    "true = 半透明渲染(alpha 渐变生效)；false = cutout(透明像素直接挖空)");

            cfg.setCategoryComment("show", "Meltdown show timing");
            enableShow = cfg.getBoolean("enableShow", "show", true, "Play the jump / steam animation before meltdown");
            jitterTicks = cfg.getInt("jitterTicks", "show", jitterTicks, 4, 200, "Ticks used to stagger the columns");
            hopTicks = cfg.getInt("hopTicks", "show", hopTicks, 6, 60, "Ticks one single hop lasts");
            hopRest = cfg.getInt("hopRest", "show", hopRest, 0, 60, "Ticks a column rests on the lid before its next hop");
            hopCount = cfg.getInt("hopCount", "show", hopCount, 1, 12, "Number of small hops");
            flyTicks = cfg.getInt("flyTicks", "show", flyTicks, 20, 300, "Ticks used by the big fly-up and fall");
            showTicks = cfg.getInt("showTicks", "show", showTicks, 30, 600, "Total show duration in ticks");
            h2DelayTicks = cfg.getInt("h2DelayTicks", "show", h2DelayTicks, 0, 400, "Delay between steam explosion and hydrogen explosion (200 = 10s)");
            h2ExplosionPower = cfg.getFloat("h2ExplosionPower", "show", (float) h2ExplosionPower, 1F, 64F,
                    "Power of the vanilla explosion used to blow the structure apart");
            leakRadPerTick = cfg.getFloat("leakRadPerTick", "show", (float) leakRadPerTick, 0F, 500F,
                    "Radiation leaked per tick while the lid is gone but the core is intact");

            cfg.setCategoryComment("steam", "Steam channel positive feedback");
            enablePositiveFeedback = cfg.getBoolean("enablePositiveFeedback", "steam", true,
                    "More steam -> faster steam generation");
            feedbackRate = cfg.getFloat("feedbackRate", "steam", (float) feedbackRate, 0F, 0.2F,
                    "Extra steam fraction added per second, scaled by fill ratio");
        } finally {
            if (cfg.hasChanged()) cfg.save();
        }
    }
}
