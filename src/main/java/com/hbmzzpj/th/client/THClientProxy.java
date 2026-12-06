package com.hbmzzpj.th.client;

import com.hbmzzpj.th.THCommonProxy;
import com.hbmzzpj.th.THMod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * 客户端代理：注册聊天客户端（连接、轮询、历史）到客户端 tick。
 *
 * <p>★ 所有网络动作都在<b>后台线程</b>里跑，客户端 tick 只负责把收到的消息
 * 从队列里搬进内存表 —— 界面的每一帧都不能等网络。
 */
public class THClientProxy extends THCommonProxy {

    @Override
    public void preInit(FMLPreInitializationEvent event) {
        super.preInit(event);
        MinecraftForge.EVENT_BUS.register(this);
    }

    /**
     * ★ 显式注册物品模型。
     * <p>
     * 1.12 对"模型文件正好和注册名同名"的物品确实会自动找，
     * 但自动那条路失败时<b>不报错</b>，物品就成了透明的空气。
     * 这里显式指定一次：模型确实存在才安静，不存在会明确写 Missing model。
     */
    @SideOnly(Side.CLIENT)
    @net.minecraftforge.fml.common.eventhandler.SubscribeEvent
    public void registerModels(ModelRegistryEvent event) {
        ModelLoader.setCustomModelResourceLocation(
                com.hbmzzpj.th.item.THItems.CHAT_TABLET, 0,
                new ModelResourceLocation("hbmzzpj_th:chat_tablet", "inventory"));
    }

    /** 启动自检：把"资源能不能读到"写进日志（读不到就是 pack/assets 有问题） */
    private static void selfCheck() {
        String[] probes = {
                "models/item/chat_tablet.json",
                "textures/items/chat_tablet.png",
                "lang/zh_cn.lang",
        };
        for (String p : probes) {
            ResourceLocation loc = new ResourceLocation("hbmzzpj_th", p);
            try {
                Minecraft.getMinecraft().getResourceManager().getResource(loc);
                THMod.log.info("[自检] 资源可读: {}", loc);
            } catch (Throwable t) {
                THMod.log.warn("[自检] 资源读不到: {} （{}）", loc, t.toString());
            }
        }
    }

    @Override
    public void init(FMLInitializationEvent event) {
        super.init(event);
        MinecraftForge.EVENT_BUS.register(new ChatTickHandler());
        MinecraftForge.EVENT_BUS.register(new ChatToasts());
        selfCheck();
        THMod.log.info("聊天平板客户端就绪");
    }

    /** 每 tick 把后台线程收到的消息搬进聊天表 */
    public static class ChatTickHandler {
        @net.minecraftforge.fml.common.eventhandler.SubscribeEvent
        public void onClientTick(net.minecraftforge.fml.common.gameevent.TickEvent.ClientTickEvent event) {
            if (event.phase != net.minecraftforge.fml.common.gameevent.TickEvent.Phase.END) {
                return;
            }
            ChatClient.pump();
            // 背包里有平板就一直连着（开关在界面右上角三个点）
            TabletPresence.tick();
            ChatToasts.pump();
        }
    }
}
