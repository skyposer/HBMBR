package com.poser.hbmadd.client;

/** 客户端记录的顶盖主体位置；所有盖板都按 自身位置 + (主体 - 基准) 实时摆放 */
public class CapMasterState {

    public static double baseX, baseY, baseZ;
    public static double posX, posY, posZ;
    public static boolean active = false;

    public static double dx() { return active ? posX - baseX : 0.0D; }
    public static double dy() { return active ? posY - baseY : 0.0D; }
    public static double dz() { return active ? posZ - baseZ : 0.0D; }
}
