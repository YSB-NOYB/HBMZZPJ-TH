package com.hbmzzpj.th;

import org.apache.logging.log4j.Logger;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;

/**
 * HBMZZPJ-TH —— 给 HBMZZ 用的聊天平板附属。
 *
 * <p>一个物品、一个界面、一条到聊天服务器的连接：
 * 玩家右键平板打开聊天窗口，消息直接从<b>玩家客户端</b>发到
 * {@code https://liaotian.ysbdwz.dpdns.org}，不经过存档、不经过服务端。
 *
 * <h3>★ 为什么聊天走客户端直连</h3>
 * <ul>
 *   <li>聊天服务器和这台 Minecraft 服务器是两回事：走服务端转发的话，
 *       服务器的出网策略、防火墙、甚至玩家自己是不是服主都会变成故障点；</li>
 *   <li>消息不进存档 —— 换存档、换服务器，聊天记录跟着人走，不跟着世界走；</li>
 *   <li>服务端不需要知道你在聊天，也就不需要考虑"服务端没装这个模组"的情况。</li>
 * </ul>
 */
@Mod(
        modid = THMod.MODID,
        name = THMod.NAME,
        version = THMod.VERSION,
        acceptedMinecraftVersions = "[1.12,1.13)",
        dependencies = "after:hbmzz",
        guiFactory = "",
        updateJSON = ""
)
public class THMod {

    public static final String MODID = "hbmzzpj_th";
    public static final String NAME = "HBMZZPJ-TH";
    public static final String VERSION = "1.0.0";

    @Mod.Instance(MODID)
    public static THMod instance;

    @SidedProxy(
            clientSide = "com.hbmzzpj.th.client.THClientProxy",
            serverSide = "com.hbmzzpj.th.THCommonProxy")
    public static THCommonProxy proxy;

    public static Logger log;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        log = event.getModLog();
        THConfig.load(event.getSuggestedConfigurationFile());
        // 物品注册走事件总线（和服务端/客户端无关，两边都要有）
        MinecraftForge.EVENT_BUS.register(com.hbmzzpj.th.item.THItems.class);
        proxy.preInit(event);
        log.info("HBMZZPJ-TH {} 加载完成，聊天端点 {}", VERSION, THConfig.endpoint);
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        proxy.init(event);
        com.hbmzzpj.th.integration.HbmzzIntegration.init();
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        // 目前没有服务端命令；留在这里免得以后忘
    }
}
