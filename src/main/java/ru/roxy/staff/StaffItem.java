package ru.roxy.staff;

import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

public class StaffItem extends Item {
    private static final String MANA_KEY = "RoxyMana";
    public StaffItem(Properties properties) { super(properties.stacksTo(1)); }

    public static int getMana(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getInt(MANA_KEY);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack staff = player.getItemInHand(hand);
        if (!level.isClientSide) {
            Snowball shot = new Snowball(level, player);
            shot.setItem(new ItemStack(Items.HEART_OF_THE_SEA));
            shot.getPersistentData().putBoolean(RoxyStaffMod.WATER_SHOT, true);
            shot.shootFromRotation(player, player.getXRot(), player.getYRot(), 0, 1.8F, 0.5F);
            level.addFreshEntity(shot);
            int nextMana = (int)Math.min((long)getMana(staff) + 1L, 1000000L);
            CustomData.update(DataComponents.CUSTOM_DATA, staff, tag -> tag.putInt(MANA_KEY, nextMana));
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 0.7F, 1.2F);
            player.getCooldowns().addCooldown(this, 10);
        }
        return InteractionResultHolder.sidedSuccess(staff, level.isClientSide());
    }
}
