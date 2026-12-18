package fr.citizen.statues.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** Poudre de téléportation : préparée par les potionnistes, exigée par les statues guides. */
public class TeleportPowderItem extends Item {
    public TeleportPowderItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.citizenstatues.poudre_teleportation.vendeur")
                .withStyle(ChatFormatting.DARK_PURPLE));
        tooltip.add(Component.translatable("tooltip.citizenstatues.poudre_teleportation.usage")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.citizenstatues.poudre_teleportation.consommation")
                .withStyle(ChatFormatting.GRAY));
    }
}
