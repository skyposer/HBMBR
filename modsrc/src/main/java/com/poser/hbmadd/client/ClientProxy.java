package com.poser.hbmadd.client;

import com.poser.hbmadd.entity.EntityRBMKCap;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.RenderingRegistry;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPostInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;

import com.poser.hbmadd.CommonProxy;

public class ClientProxy extends CommonProxy {

    @Override
    public void preInit(FMLPreInitializationEvent event) {
        super.preInit(event);
    }

    @Override
    public void init(FMLInitializationEvent event) {
        super.init(event);
        MinecraftForge.EVENT_BUS.register(new CoverRenderer());
        BlueBeamFx.init();
        RbmkSmokeFx.init();
        BodyPipeFx.init();
        ClientShake.init();
        net.minecraftforge.client.ClientCommandHandler.instance.registerCommand(new CommandHbmAdd());
        RenderingRegistry.registerEntityRenderingHandler(EntityRBMKCap.class, RenderRBMKCap::new);
    }

    @Override
    public void postInit(FMLPostInitializationEvent event) {
        super.postInit(event);
    }
}
