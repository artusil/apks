package ru.roxy.staff;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

@EventBusSubscriber(modid = RoxyStaffMod.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public class ClientEvents {
    @SubscribeEvent
    public static void registerLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(RoxyStaffMod.ID, "mana"), (graphics, delta) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.options.hideGui) return;
            ItemStack staff = mc.player.getMainHandItem();
            if (!staff.is(RoxyStaffMod.STAFF.get())) staff = mc.player.getOffhandItem();
            if (!staff.is(RoxyStaffMod.STAFF.get())) return;
            Component text = Component.translatable("hud.roxystaff.mana", StaffItem.getMana(staff), StaffItem.getMaxMana(staff));
            int x = graphics.guiWidth() - mc.font.width(text) - 12;
            int y = graphics.guiHeight() - 22;
            graphics.fill(x - 5, y - 5, graphics.guiWidth() - 7, y + 13, 0x99001122);
            graphics.drawString(mc.font, text, x, y - 2, 0x55DDFF, true);
            int width = graphics.guiWidth() - 12 - x;
            graphics.fill(x, y + 9, x + width, y + 12, 0xFF1B3854);
            graphics.fill(x, y + 9, x + width * StaffItem.getMana(staff) / StaffItem.getMaxMana(staff), y + 12, 0xFF37BFFF);
        });
    }
}
