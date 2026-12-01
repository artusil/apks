package ru.roxy.staff;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(RoxyStaffMod.ID)
public class RoxyStaffMod {
    public static final String ID = "roxystaff";
    public static final String WATER_SHOT = "roxystaff_water_shot";
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    public static final DeferredItem<StaffItem> STAFF = ITEMS.registerItem("roxy_staff", StaffItem::new);

    public RoxyStaffMod(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener(this::creativeTab);
        NeoForge.EVENT_BUS.addListener(this::projectileImpact);
        NeoForge.EVENT_BUS.addListener(this::projectileTick);
    }

    private void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.COMBAT) event.accept(STAFF);
    }

    private void projectileTick(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof Snowball shot
                && shot.getPersistentData().getBoolean(WATER_SHOT)
                && shot.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.BUBBLE, shot.getX(), shot.getY(), shot.getZ(), 4, 0.08, 0.08, 0.08, 0.01);
            level.sendParticles(ParticleTypes.SPLASH, shot.getX(), shot.getY(), shot.getZ(), 2, 0.06, 0.06, 0.06, 0.01);
        }
    }

    private void projectileImpact(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof Snowball shot)
                || !shot.getPersistentData().getBoolean(WATER_SHOT)
                || !(shot.level() instanceof ServerLevel level)) return;
        if (event.getRayTraceResult() instanceof EntityHitResult hit) {
            hit.getEntity().hurt(level.damageSources().thrown(shot, shot.getOwner()), 5.0F);
        }
        var pos = event.getRayTraceResult().getLocation();
        level.sendParticles(ParticleTypes.SPLASH, pos.x, pos.y, pos.z, 25, 0.25, 0.25, 0.25, 0.1);
        shot.discard();
        event.setCanceled(true);
    }
}
