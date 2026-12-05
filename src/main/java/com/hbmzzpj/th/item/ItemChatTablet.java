package com.hbmzzpj.th.item;

import java.util.List;

import com.hbmzzpj.th.THMod;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.EnumRarity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * 聊天平板：右键打开聊天界面。
 *
 * <p>★ 界面只在客户端开：聊天是<b>玩家自己的事</b>，服务端不需要知道
 * （也就不会出现"服务端没装这个模组"的兼容问题）。服务端只确认这一下右键
 * 用掉了，其余全在客户端。
 */
public class ItemChatTablet extends Item {

    public ItemChatTablet() {
        setRegistryName(THMod.MODID, "chat_tablet");
        setUnlocalizedName(THMod.MODID + ".chat_tablet");
        setMaxStackSize(1);
        // ★ 不设创造栏 = 创造背包里根本看不到
        setCreativeTab(net.minecraft.creativetab.CreativeTabs.MISC);
    }

    @Override
    public EnumRarity getRarity(ItemStack stack) {
        return EnumRarity.EPIC;
    }

    @Override
    public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        ItemStack stack = player.getHeldItem(hand);
        if (world.isRemote) {
            openGui();
        }
        return new ActionResult<ItemStack>(EnumActionResult.SUCCESS, stack);
    }

    @SideOnly(Side.CLIENT)
    private void openGui() {
        try {
            Minecraft.getMinecraft().displayGuiScreen(
                    new com.hbmzzpj.th.client.GuiChatTablet());
        } catch (Throwable t) {
            THMod.log.warn("打开聊天界面失败: {}", t.toString());
            if (Minecraft.getMinecraft().player != null) {
                Minecraft.getMinecraft().player.sendStatusMessage(
                        new TextComponentTranslation("chat.hbmzzpj_th.open_failed", t.toString()), false);
            }
        }
    }

    @Override
    public void addInformation(ItemStack stack, World world, List<String> tooltip,
                               net.minecraft.client.util.ITooltipFlag flag) {
        super.addInformation(stack, world, tooltip, flag);
        tooltip.add(TextFormatting.GRAY + "右键打开聊天");
        tooltip.add(TextFormatting.DARK_GRAY + "云聊：" + com.hbmzzpj.th.THConfig.baseUrl());
        tooltip.add(TextFormatting.DARK_GRAY + "房间：" + com.hbmzzpj.th.THConfig.room);
        tooltip.add(TextFormatting.DARK_GRAY + (com.hbmzzpj.th.THConfig.hasCredentials()
                ? "账号：你自己的云聊账号"
                : "账号：按玩家 UUID 自动创建"));
        if (net.minecraftforge.fml.common.Loader.isModLoaded("hbmzz")) {
            tooltip.add(TextFormatting.DARK_AQUA + "已检测到 HBMZZ");
        }
    }
}
