package com.hbmzzpj.th.client;

import com.hbmzzpj.th.THCommonProxy;
import com.hbmzzpj.th.THMod;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;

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
    }

    @Override
    public void init(FMLInitializationEvent event) {
        super.init(event);
        MinecraftForge.EVENT_BUS.register(new ChatTickHandler());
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
        }
    }
}
