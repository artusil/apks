package ru.roxy.staff;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public class StaffItem extends Item {
    private static final String MANA_KEY = "RoxyMana";
    private static final String MAX_MANA_KEY = "RoxyMaxMana";
    public static final int STARTING_MANA = 100;
    public static final int SHOT_COST = 10;
    public static final int MAX_MANA_LIMIT = 500;
    private static final int USE_DURATION = 72000;
    private static final int CHARGE_TICKS = 30;
    private static final int MIN_CHARGE_TICKS = 8;
    private static final DustParticleOptions WATER_GLOW = new DustParticleOptions(new Vector3f(0.12F, 0.70F, 1.0F), 1.35F);

    public StaffItem(Properties properties) { super(properties.stacksTo(1)); }

    private static CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    public static int getMaxMana(ItemStack stack) {
        CompoundTag tag = data(stack);
        // Old versions stored the number of shots in RoxyMana. Turn that into max mana.
        if (!tag.contains(MAX_MANA_KEY)) return (int) Math.min(MAX_MANA_LIMIT, (long) STARTING_MANA + Math.max(0, tag.getInt(MANA_KEY)));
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
    public int getUseDuration(ItemStack stack, LivingEntity entity) { return USE_DURATION; }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.BOW; }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack staff = player.getItemInHand(hand);
        if (getMana(staff) < SHOT_COST) return InteractionResultHolder.fail(staff);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(staff);
    }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remainingTicks) {
        super.onUseTick(level, entity, stack, remainingTicks);
        if (!(level instanceof ServerLevel server) || !(entity instanceof Player player)) return;
        int elapsed = USE_DURATION - remainingTicks;
        float charge = Math.min(1.0F, Math.max(0, elapsed) / (float) CHARGE_TICKS);
        // A growing cloud of blue particles forms a visible sphere in front of the caster.
        Vec3 center = player.getEyePosition().add(player.getLookAngle().scale(1.5));
        double radius = 0.08 + 0.42 * charge;
        for (int i = 0; i < 18; i++) {
            double y = 2.0 * server.random.nextDouble() - 1.0;
            double angle = server.random.nextDouble() * Math.PI * 2.0;
            double ring = Math.sqrt(1.0 - y * y);
            server.sendParticles(WATER_GLOW, center.x + radius * ring * Math.cos(angle),
                    center.y + radius * y, center.z + radius * ring * Math.sin(angle), 1, 0, 0, 0, 0);
        }
        if (elapsed == CHARGE_TICKS) {
            server.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, SoundSource.PLAYERS, 0.5F, 1.4F);
        }
    }

    @Override
    public void releaseUsing(ItemStack staff, Level level, LivingEntity entity, int remainingTicks) {
        if (!(entity instanceof Player player)) return;
        int elapsed = USE_DURATION - remainingTicks;
        if (elapsed < MIN_CHARGE_TICKS || getMana(staff) < SHOT_COST) return;
        if (!level.isClientSide) {
            int max = Math.min(MAX_MANA_LIMIT, getMaxMana(staff) + 1);
            setMana(staff, getMana(staff) - SHOT_COST, max);
            Snowball shot = new Snowball(level, player);
            shot.setItem(new ItemStack(Items.HEART_OF_THE_SEA));
            shot.getPersistentData().putBoolean(RoxyStaffMod.WATER_SHOT, true);
            float power = Math.min(1.0F, elapsed / (float) CHARGE_TICKS);
            shot.shootFromRotation(player, player.getXRot(), player.getYRot(), 0, 1.0F + power * 1.2F, 0.5F);
            level.addFreshEntity(shot);
            Vec3 center = player.getEyePosition().add(player.getLookAngle().scale(1.5));
            ((ServerLevel) level).sendParticles(ParticleTypes.SPLASH, center.x, center.y, center.z, 45, 0.3, 0.3, 0.3, 0.12);
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 1.0F, 1.2F);
            player.getCooldowns().addCooldown(this, 10);
            player.swing(player.getUsedItemHand(), true);
        }
    }
}
