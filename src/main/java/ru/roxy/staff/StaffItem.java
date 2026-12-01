package ru.roxy.staff;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

public class StaffItem extends Item {
    private static final String MANA_KEY = "RoxyMana";
    private static final String MAX_MANA_KEY = "RoxyMaxMana";
    public static final int STARTING_MANA = 100;
    public static final int SHOT_COST = 10;
    public static final int MAX_MANA_LIMIT = 500;

    public StaffItem(Properties properties) { super(properties.stacksTo(1)); }

    private static CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    public static int getMaxMana(ItemStack stack) {
        CompoundTag tag = data(stack);
        // Old versions stored the number of shots in RoxyMana. Turn that into max mana.
        if (!tag.contains(MAX_MANA_KEY)) return Math.min(MAX_MANA_LIMIT, STARTING_MANA + Math.max(0, tag.getInt(MANA_KEY)));
        return Math.clamp(tag.getInt(MAX_MANA_KEY), STARTING_MANA, MAX_MANA_LIMIT);
    }

    public static int getMana(ItemStack stack) {
        CompoundTag tag = data(stack);
        if (!tag.contains(MAX_MANA_KEY)) return getMaxMana(stack);
        return Math.clamp(tag.getInt(MANA_KEY), 0, getMaxMana(stack));
    }

    private static void setMana(ItemStack stack, int mana, int maxMana) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putInt(MANA_KEY, mana);
            tag.putInt(MAX_MANA_KEY, maxMana);
        });
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        super.inventoryTick(stack, level, entity, slot, selected);
        if (!level.isClientSide && entity instanceof Player && entity.tickCount % 20 == 0) {
            int mana = getMana(stack), max = getMaxMana(stack);
            if (mana < max) setMana(stack, mana + 1, max);
        }
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack staff = player.getItemInHand(hand);
        if (getMana(staff) < SHOT_COST) return InteractionResultHolder.fail(staff);
        if (!level.isClientSide) {
            int max = Math.min(MAX_MANA_LIMIT, getMaxMana(staff) + 1);
            setMana(staff, getMana(staff) - SHOT_COST, max);
            Snowball shot = new Snowball(level, player);
            shot.setItem(new ItemStack(Items.HEART_OF_THE_SEA));
            shot.getPersistentData().putBoolean(RoxyStaffMod.WATER_SHOT, true);
            shot.shootFromRotation(player, player.getXRot(), player.getYRot(), 0, 1.8F, 0.5F);
            level.addFreshEntity(shot);
            ((ServerLevel) level).sendParticles(ParticleTypes.SPLASH, shot.getX(), shot.getY(), shot.getZ(), 18, 0.15, 0.15, 0.15, 0.08);
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 0.7F, 1.2F);
            player.getCooldowns().addCooldown(this, 10);
        }
        // Animate immediately on the client; the server broadcasts the swing to other players.
        player.swing(hand, true);
        return InteractionResultHolder.sidedSuccess(staff, level.isClientSide());
    }
}
