package com.poser.hbmadd.show;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.WorldSavedData;

import java.util.ArrayList;
import java.util.List;

/** 把爆炸后的黑烟发射点存进存档，重进世界后仍然会继续冒烟。 */
public class ReactorSmokeData extends WorldSavedData {

    public static final String KEY = "hbmadd_reactor_smoke";

    public static final class Entry {
        public final int dim;
        public final double x, y, z;
        public final float scale;

        public Entry(int dim, double x, double y, double z, float scale) {
            this.dim = dim;
            this.x = x;
            this.y = y;
            this.z = z;
            this.scale = scale;
        }
    }

    private final List<Entry> entries = new ArrayList<Entry>();

    public ReactorSmokeData(String name) {
        super(name);
    }

    public static ReactorSmokeData get(World world) {
        if (world == null || world.isRemote) return null;
        try {
            MapStorage storage = world.getMapStorage();
            if (storage == null) return null;
            WorldSavedData data = storage.getOrLoadData(ReactorSmokeData.class, KEY);
            if (!(data instanceof ReactorSmokeData)) {
                data = new ReactorSmokeData(KEY);
                storage.setData(KEY, data);
            }
            return (ReactorSmokeData) data;
        } catch (Throwable t) {
            return null;
        }
    }

    public List<Entry> entries() {
        return entries;
    }

    public void add(int dim, double x, double y, double z, float scale) {
        for (Entry e : entries) {
            if (e.dim == dim && Math.abs(e.x - x) < 2.0D && Math.abs(e.y - y) < 3.0D
                    && Math.abs(e.z - z) < 2.0D) {
                return;
            }
        }
        entries.add(new Entry(dim, x, y, z, scale));
        markDirty();
    }

    @Override
    public void readFromNBT(NBTTagCompound compound) {
        entries.clear();
        NBTTagList list = compound.getTagList("entries", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound c = list.getCompoundTagAt(i);
            entries.add(new Entry(c.getInteger("dim"), c.getDouble("x"), c.getDouble("y"),
                    c.getDouble("z"), c.getFloat("scale")));
        }
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound compound) {
        NBTTagList list = new NBTTagList();
        for (Entry e : entries) {
            NBTTagCompound c = new NBTTagCompound();
            c.setInteger("dim", e.dim);
            c.setDouble("x", e.x);
            c.setDouble("y", e.y);
            c.setDouble("z", e.z);
            c.setFloat("scale", e.scale);
            list.appendTag(c);
        }
        compound.setTag("entries", list);
        return compound;
    }
}
