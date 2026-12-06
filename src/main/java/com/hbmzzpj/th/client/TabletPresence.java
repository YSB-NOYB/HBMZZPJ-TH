package com.hbmzzpj.th.client;

import com.hbmzzpj.th.THConfig;
import com.hbmzzpj.th.item.THItems;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;

/**
 * "平板在背包里就一直在线"的守卫。
 *
 * <h3>★ 为什么要单独一个类</h3>
 * 常驻登录和界面无关：界面关掉时也要连着，界面开着时又不该重复连。
 * 所以每次客户端 tick 检查一次背包状态，<b>只在状态变化时</b>调 start/stop，
 * 不会反复重连。检查频率是每 10 tick（0.5 秒），扫描 36 格背包的开销可以忽略。
 */
public final class TabletPresence {

    private static int counter;
    private static boolean wasPresent;

    private TabletPresence() {
    }

    /** 玩家背包（含副手）里有没有聊天平板 */
    public static boolean hasTablet(EntityPlayer player) {
        if (player == null) {
            return false;
        }
        for (ItemStack st : player.inventory.mainInventory) {
            if (isTablet(st)) {
                return true;
            }
        }
        for (ItemStack st : player.inventory.offHandInventory) {
            if (isTablet(st)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isTablet(ItemStack st) {
        return st != null && !st.isEmpty() && st.getItem() == THItems.CHAT_TABLET;
    }

    /** 客户端 tick 调 */
    public static void tick() {
        if (++counter < 10) {
            return;
        }
        counter = 0;
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayer player = mc.player;
        if (player == null) {
            return;
        }
        // ★ 界面开着也算"在场"：否则关掉提示后一打开界面，tick 就会把它 stop 掉，
        //   界面立刻变成离线（这个坑第一版就踩了）。
        boolean guiOpen = mc.currentScreen instanceof GuiChatTablet;
        boolean present = hasTablet(player) && (THConfig.notify || guiOpen);
        if (present == wasPresent) {
            return;
        }
        wasPresent = present;
        ChatClient chat = ChatClient.get();
        if (present) {
            chat.player(player.getUniqueID().toString(), player.getName());
            if (THConfig.canLogin()) {
                chat.start();
            }
        } else {
            chat.stop();
        }
    }

    /** 界面打开时也算"在场"（免得关掉提示后打开界面反而不连） */
    public static void markPresent() {
        wasPresent = true;
    }
}
