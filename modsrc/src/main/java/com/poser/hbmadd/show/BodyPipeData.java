package com.poser.hbmadd.show;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;

import java.util.ArrayList;
import java.util.List;

/**
 * 把蒸汽爆炸时抽出的反应堆主体通道管存进存档：
 * 重进世界后管道仍然保留（不用重新炸一次才出现）。
 */
public class BodyPipeData extends WorldSavedData {

    public static final String KEY = "hbmadd_body_pipes";

    public static final class Entry {
        public final int dim;
        public final int height;
        /** 柱芯底部方块坐标 (x, y, z) 三元组 */
        public final int[] cores;
        public final double cx, cy, cz;
        public final long startTick;

        public Entry(int dim, int height, int[] cores, double cx, double cy, double cz, long startTick) {
            this.dim = dim;
            this.height = height;
            this.cores = cores;
            this.cx = cx;
            this.cy = cy;
            this.cz = cz;
            this.startTick = startTick;
        }
    }

    private final List<Entry> entries = new ArrayList<Entry>();

    public BodyPipeData(String name) {
        super(name);
    }

    public static BodyPipeData get(World world) {
        if (world == null || world.isRemote) return null;
        try {
            MapStorage storage = world.getMapStorage();
            if (storage == null) return null;
            WorldSavedData data = storage.getOrLoadData(BodyPipeData.class, KEY);
            if (!(data instanceof BodyPipeData)) {
                data = new BodyPipeData(KEY);
                storage.setData(KEY, data);
            }
            return (BodyPipeData) data;
        } catch (Throwable t) {
            return null;
        }
    }

    public List<Entry> entries() {
        return entries;
    }

    public void add(int dim, int height, int[] cores, double cx, double cy, double cz, long startTick) {
        for (java.util.Iterator<Entry> it = entries.iterator(); it.hasNext(); ) {
            Entry e = it.next();
            if (e.dim == dim && Math.abs(e.cx - cx) < 3.0D && Math.abs(e.cz - cz) < 3.0D) {
                if (java.util.Arrays.equals(e.cores, cores) && e.height == height) {
                    return;
                }
                // 同一片位置的新反应堆柱芯名单不同：替换旧记录，避免存档里一直保留旧位置
                it.remove();
            }
        }
        entries.add(new Entry(dim, height, cores, cx, cy, cz, startTick));
        markDirty();
    }

    @Override
    public void readFromNBT(NBTTagCompound compound) {
        entries.clear();
        int n = compound.getInteger("count");
        for (int i = 0; i < n; i++) {
            NBTTagCompound c = compound.getCompoundTag("e" + i);
            int dim = c.getInteger("dim");
            int height = c.getInteger("height");
            int[] cores = c.getIntArray("cores");
            double cx = c.getDouble("cx");
            double cy = c.getDouble("cy");
            double cz = c.getDouble("cz");
            long startTick = c.getLong("startTick");
            if (cores.length >= 3) {
                entries.add(new Entry(dim, height, cores, cx, cy, cz, startTick));
            }
        }
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound compound) {
        compound.setInteger("count", entries.size());
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            NBTTagCompound c = new NBTTagCompound();
            c.setInteger("dim", e.dim);
            c.setInteger("height", e.height);
            c.setIntArray("cores", e.cores);
            c.setDouble("cx", e.cx);
            c.setDouble("cy", e.cy);
            c.setDouble("cz", e.cz);
            c.setLong("startTick", e.startTick);
            compound.setTag("e" + i, c);
        }
        return compound;
    }
}