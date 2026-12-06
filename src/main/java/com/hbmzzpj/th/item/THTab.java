package com.hbmzzpj.th.item;

import com.hbmzzpj.th.THMod;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.ItemStack;

/**
 * 独立的创造栏。
 *
 * <p>★ 为什么不放「杂项」：投进杂项要和几百个原版物品一起翻，玩家根本找不到；
 * 而且一旦模型没加载出来，那一格就是透明的，看起来像"根本没这个物品"。
 * 单独开一栏，栏名本身就是"这里有东西"。
 */
public final class THTab extends CreativeTabs {

    public static final THTab TAB = new THTab();

    private THTab() {
        super(THMod.MODID);
    }

    @Override
    public ItemStack getTabIconItem() {
        return new ItemStack(THItems.CHAT_TABLET);
    }

    @Override
    public String getTranslatedTabLabel() {
        return "HBMZZPJ-TH";
    }
}
