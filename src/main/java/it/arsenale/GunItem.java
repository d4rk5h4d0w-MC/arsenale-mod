package it.arsenale;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

public class GunItem extends Item {
    public enum Kind { BULLET, ROCKET, FLAME, THUNDER }
    public record Stats(Kind kind, float damage, int delay, int mag, int pellets, double spread, double range, boolean auto, float recoil, float pitch) {}
    private final Stats s;

    public GunItem(Properties p, Stats s) { super(p); this.s = s; }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.getCooldowns().isOnCooldown(stack)) return InteractionResult.FAIL;
        if (stack.getDamageValue() >= s.mag || (player.isShiftKeyDown() && stack.getDamageValue() > 0)) {
            reload(level, player, stack);
            return InteractionResult.CONSUME;
        }
        if (s.auto) player.startUsingItem(hand);
        else {
            shoot(level, player, stack);
            player.getCooldowns().addCooldown(stack, s.delay);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
        if (!(user instanceof Player player)) return;
        if ((getUseDuration(stack, user) - remaining) % s.delay != 0) return;
        if (stack.getDamageValue() >= s.mag) { player.stopUsingItem(); return; }
        shoot(level, player, stack);
    }

    @Override public int getUseDuration(ItemStack stack, LivingEntity e) { return 72000; }
    @Override public ItemUseAnimation getUseAnimation(ItemStack stack) { return ItemUseAnimation.NONE; }

    private void reload(Level level, Player player, ItemStack stack) {
        if (level.isClientSide()) return;
        boolean ok = player.getAbilities().instabuild;
        var inv = player.getInventory();
        for (int i = 0; !ok && i < inv.getContainerSize(); i++) {
            if (inv.getItem(i).is(Arsenale.AMMO)) { inv.getItem(i).shrink(1); ok = true; }
        }
        if (!ok) { player.displayClientMessage(Component.literal("Niente munizioni!"), true); return; }
        stack.setDamageValue(0);
        player.getCooldowns().addCooldown(stack, 30);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.PLAYERS, 1f, 1.6f);
    }

    private void shoot(Level level, Player player, ItemStack stack) {
        if (level.isClientSide()) {
            player.setXRot(player.getXRot() - s.recoil);
            return;
        }
        ServerLevel world = (ServerLevel) level;
        if (!player.getAbilities().instabuild) stack.setDamageValue(stack.getDamageValue() + 1);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                s.kind == Kind.FLAME ? SoundEvents.FIRECHARGE_USE : SoundEvents.FIREWORK_ROCKET_BLAST,
                SoundSource.PLAYERS, 1.5f, s.pitch);
        Vec3 eye = player.getEyePosition();
        Vec3 muzzle = eye.add(player.getLookAngle().scale(1.2)).add(0, -0.2, 0);
        world.sendParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, 4, 0.05, 0.05, 0.05, 0.02);
        world.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 2, 0.02, 0.02, 0.02, 0.01);
        for (int i = 0; i < s.pellets; i++) ray(world, player, eye);
    }

    private void ray(ServerLevel world, Player player, Vec3 eye) {
        var r = player.getRandom();
        Vec3 dir = player.getLookAngle().add(r.nextGaussian() * s.spread, r.nextGaussian() * s.spread, r.nextGaussian() * s.spread).normalize();
        Vec3 end = eye.add(dir.scale(s.range));
        var block = world.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        end = block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end,
                player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1),
                e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator(), eye.distanceToSqr(end));
        if (hit != null) end = hit.getLocation();

        var trail = switch (s.kind) {
            case FLAME -> ParticleTypes.FLAME;
            case THUNDER -> ParticleTypes.ELECTRIC_SPARK;
            case ROCKET -> ParticleTypes.LARGE_SMOKE;
            default -> ParticleTypes.CRIT;
        };
        for (double d = 2; d < eye.distanceTo(end); d += 1) {
            Vec3 p = eye.add(dir.scale(d));
            world.sendParticles(trail, p.x, p.y - 0.15, p.z, 1, 0, 0, 0, 0);
        }
        if (hit != null && hit.getEntity() instanceof LivingEntity target) {
            target.invulnerableTime = 0;
            target.hurtServer(world, world.damageSources().playerAttack(player), s.damage);
            if (s.kind == Kind.FLAME) target.igniteForSeconds(5);
        }
        boolean impact = hit != null || block.getType() != net.minecraft.world.phys.HitResult.Type.MISS;
        if (!impact) return;
        if (s.kind == Kind.ROCKET) world.explode(player, end.x, end.y, end.z, 4f, Level.ExplosionInteraction.NONE);
        else if (s.kind == Kind.THUNDER) {
            world.sendParticles(ParticleTypes.ELECTRIC_SPARK, end.x, end.y, end.z, 80, 0.5, 1.5, 0.5, 0.3);
            world.playSound(null, end.x, end.y, end.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 1f, 1.3f);
        } else world.sendParticles(ParticleTypes.SMOKE, end.x, end.y, end.z, 5, 0.05, 0.05, 0.05, 0.02);
    }
}
