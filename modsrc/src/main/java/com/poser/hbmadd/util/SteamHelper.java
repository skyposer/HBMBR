package com.poser.hbmadd.util;

import com.hbm.inventory.fluid.tank.FluidTankNTM;

import net.minecraft.tileentity.TileEntity;

import java.lang.reflect.Field;

/** Reads the steam tank of RBMK boilers without hard-depending on the OC API classes. */
public class SteamHelper {

    private static Field steamField;
    private static boolean looked;

    /** 判断储罐里装的是不是蒸汽类流体（STEAM / HOTSTEAM / SUPERHOTSTEAM / ULTRAHOTSTEAM / SPENTSTEAM）。 */
    public static boolean isSteamType(com.hbm.inventory.fluid.FluidType type) {
        if (type == null) return false;
        String name = type.getName();
        return name != null && name.toUpperCase(java.util.Locale.ROOT).contains("STEAM");
    }

    /** 该通道的蒸汽罐里是否还有蒸汽。 */
    public static boolean hasSteam(TileEntity te) {
        FluidTankNTM tank = steamTank(te);
        return tank != null && tank.getFill() > 0 && isSteamType(tank.getTankType());
    }

    /** 扣减蒸汽储量，返回实际扣掉的量。 */
    public static int drainSteam(TileEntity te, int amount) {
        FluidTankNTM tank = steamTank(te);
        if (tank == null || amount <= 0 || !isSteamType(tank.getTankType())) return 0;
        int fill = tank.getFill();
        if (fill <= 0) return 0;
        int d = Math.min(fill, amount);
        tank.setFill(fill - d);
        return d;
    }

    public static FluidTankNTM steamTank(TileEntity te) {
        if (te == null) return null;
        String name = te.getClass().getName();
        if (!name.contains("RBMKBoiler")) return null;
        if (!looked) {
            looked = true;
            try {
                steamField = te.getClass().getField("steam");
            } catch (Throwable ignored) {
            }
        }
        try {
            if (steamField == null) return null;
            Object v = steamField.get(te);
            return v instanceof FluidTankNTM ? (FluidTankNTM) v : null;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
