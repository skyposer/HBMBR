package com.poser.hbmadd;

import com.poser.hbmadd.block.BlockLidPlate;
import com.poser.hbmadd.item.ItemRBMKBuilder;
import com.poser.hbmadd.item.ItemRBMKProbe;
import com.poser.hbmadd.item.ItemRBMKProbe;
import com.poser.hbmadd.entity.EntityRBMKCap;
import com.poser.hbmadd.event.WorldHandler;
import com.poser.hbmadd.net.PacketCoverAnim;
import com.poser.hbmadd.net.PacketJet;

import net.minecraft.util.ResourceLocation;
import org.apache.logging.log4j.Logger;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPostInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.common.registry.EntityRegistry;
import net.minecraftforge.fml.relauncher.Side;

@Mod(modid = HbmAdd.MODID, name = HbmAdd.NAME, version = HbmAdd.VERSION,
        dependencies = "required-after:hbm@[2.5.0.5,)",
        acceptedMinecraftVersions = "[1.12,1.13)")
public class HbmAdd {

    public static final String MODID = "hbmadd";
    public static final String NAME = "HBM's Addition for Improved RBMK";
    public static final String VERSION = "1.7.8";

    /** 顶盖方块（负责整方块碰撞体积 + 颜色通道贴图），其它地方放置/判断都从这里拿 */
    public static BlockLidPlate LID_PLATE;

    @Mod.Instance(MODID)
    public static HbmAdd instance;

    @SidedProxy(clientSide = "com.poser.hbmadd.client.ClientProxy",
            serverSide = "com.poser.hbmadd.CommonProxy")
    public static CommonProxy proxy;

    public static SimpleNetworkWrapper NET;

    public static Logger LOG;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        Config.load(event.getSuggestedConfigurationFile());
        LOG = event.getModLog();
        LOG.info("hbmadd 1.2.4 loaded: coverOffsetX={} coverOffsetY={} coverOffsetZ={} showTicks={} h2DelayTicks={}",
                Config.coverOffsetX, Config.coverOffsetY, Config.coverOffsetZ, Config.showTicks, Config.h2DelayTicks);

        // 顶盖方块：平时不靠方块模型显示（外观仍由 CoverRenderer 画），
        // 但每个柱芯顶上都会放一块 show=true 的实体方块 —— 它的整个 1×1×1 就是顶盖的碰撞体积
        BlockLidPlate lidPlate = new BlockLidPlate();
        LID_PLATE = lidPlate;
        lidPlate.setRegistryName(MODID, "rbmk_lid_plate");
        lidPlate.setUnlocalizedName("hbmadd.rbmk_lid_plate");
        net.minecraftforge.fml.common.registry.ForgeRegistries.BLOCKS.register(lidPlate);
        net.minecraft.item.ItemBlock lidItem = new net.minecraft.item.ItemBlock(lidPlate);
        lidItem.setRegistryName(MODID, "rbmk_lid_plate");
        lidItem.setUnlocalizedName("hbmadd.rbmk_lid_plate");
        net.minecraftforge.fml.common.registry.ForgeRegistries.ITEMS.register(lidItem);

        net.minecraftforge.fml.common.registry.GameRegistry.registerTileEntity(
                com.poser.hbmadd.tile.TileEntityLidPlate.class, "hbmadd:lid_plate");

        ItemRBMKProbe probe = new ItemRBMKProbe();
        probe.setRegistryName(MODID, "rbmk_probe");
        probe.setUnlocalizedName("hbmadd.rbmk_probe");
        net.minecraftforge.fml.common.registry.ForgeRegistries.ITEMS.register(probe);

        ItemRBMKBuilder builder = new ItemRBMKBuilder();
        builder.setRegistryName(MODID, "rbmk_build");
        builder.setUnlocalizedName("hbmadd.rbmk_build");
        net.minecraftforge.fml.common.registry.ForgeRegistries.ITEMS.register(builder);

        NET = NetworkRegistry.INSTANCE.newSimpleChannel(MODID);
        NET.registerMessage(PacketCoverAnim.Handler.class, PacketCoverAnim.class, 0, Side.CLIENT);
        NET.registerMessage(PacketJet.Handler.class, PacketJet.class, 1, Side.CLIENT);
        NET.registerMessage(com.poser.hbmadd.net.PacketCapMaster.Handler.class,
                com.poser.hbmadd.net.PacketCapMaster.class, 2, Side.CLIENT);
        NET.registerMessage(com.poser.hbmadd.net.PacketShake.Handler.class,
                com.poser.hbmadd.net.PacketShake.class, 3, Side.CLIENT);
        NET.registerMessage(com.poser.hbmadd.net.PacketBlueBeam.Handler.class,
                com.poser.hbmadd.net.PacketBlueBeam.class, 4, Side.CLIENT);
        NET.registerMessage(com.poser.hbmadd.net.PacketOpenBuilderMenu.Handler.class,
                com.poser.hbmadd.net.PacketOpenBuilderMenu.class, 5, Side.CLIENT);
        NET.registerMessage(com.poser.hbmadd.net.PacketBuildRBMK.Handler.class,
                com.poser.hbmadd.net.PacketBuildRBMK.class, 6, Side.SERVER);
        NET.registerMessage(com.poser.hbmadd.net.PacketReactorSmoke.Handler.class,
                com.poser.hbmadd.net.PacketReactorSmoke.class, 7, Side.CLIENT);
        NET.registerMessage(com.poser.hbmadd.net.PacketBodyPipes.Handler.class,
                com.poser.hbmadd.net.PacketBodyPipes.class, 8, Side.CLIENT);



        EntityRegistry.registerModEntity(new ResourceLocation(MODID, "rbmk_cap"),
                EntityRBMKCap.class, "rbmk_cap", 0, instance, 256, 2, true);

        proxy.preInit(event);
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        MinecraftForge.EVENT_BUS.register(new WorldHandler());
        proxy.init(event);
    }

    @Mod.EventHandler
    public void postInit(FMLPostInitializationEvent event) {
        proxy.postInit(event);
    }
}
