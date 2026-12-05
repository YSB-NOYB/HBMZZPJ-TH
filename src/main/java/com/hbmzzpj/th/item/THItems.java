package com.hbmzzpj.th.item;

import com.hbmzzpj.th.THMod;

import net.minecraft.item.Item;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/** 物品注册：一个聊天平板。 */
public final class THItems {

    public static final Item CHAT_TABLET = new ItemChatTablet();

    private THItems() {
    }

    @SubscribeEvent
    public static void registerItems(RegistryEvent.Register<Item> event) {
        event.getRegistry().register(CHAT_TABLET);
    }

    /** 给别的类用的展示名 */
    public static String name(Item item) {
        return item == null ? "?" : item.getRegistryName().toString();
    }

    static {
        if (THMod.log != null) {
            THMod.log.debug("物品定义就绪");
        }
    }
}
