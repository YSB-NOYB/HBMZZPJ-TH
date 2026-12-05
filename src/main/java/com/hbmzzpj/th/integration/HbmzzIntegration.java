package com.hbmzzpj.th.integration;

import com.hbmzzpj.th.THMod;

import net.minecraftforge.fml.common.Loader;

/**
 * 与 HBMZZ 的兼容接入。
 *
 * <h3>★ 为什么是"软依赖"</h3>
 * 聊天平板本身跟 HBMZZ 没有任何强耦合：它不发红石、不读机器、不碰存档。
 * 所以依赖写成 {@code after:hbmzz}（有就一起用，没有也能单独跑），
 * <b>不做</b> compileOnly 依赖 —— 那样 HBMZZ 一升级，这个附属就得跟着重编。
 *
 * <h3>接入了什么</h3>
 * <ul>
 *   <li>检测到 HBMZZ 时：物品提示里标出来，日志记一条；</li>
 *   <li>对外暴露 {@link THChatApi}：HBMZZ 那边（或任何别的模组）可以读写聊天，
 *       不用知道传输层是 HTTP 还是 WebSocket。</li>
 * </ul>
 */
public final class HbmzzIntegration {

    private static boolean present;

    private HbmzzIntegration() {
    }

    public static void init() {
        present = Loader.isModLoaded("hbmzz");
        THMod.log.info("HBMZZ 联动：{}", present ? "已接入" : "未检测到（可单独运行）");
    }

    public static boolean hbmzzPresent() {
        return present;
    }
}
