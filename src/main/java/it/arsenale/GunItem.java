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
        if (stack.getDamageValue() >= s.mag || (player.isShiftKeyDown() && player.getXRot() > 70 && stack.getDamageValue() > 0)) {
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
        player.getCooldowns().addCooldown(stack, s.mag >= 150 ? 100 : s.mag >= 25 ? 50 : s.mag >= 8 ? 35 : 55);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.PLAYERS, 1f, 1.6f);
    }

    private void shoot(Level level, Player player, ItemStack stack) {
        if (level.isClientSide()) {
            float k = player.isShiftKeyDown() ? 0.5f : 1f;
            player.setXRot(player.getXRot() - s.recoil * k * 1.4f);
            player.setYRot(player.getYRot() + (player.getRandom().nextFloat() - 0.5f) * s.recoil * k);
            return;
        }
        ServerLevel world = (ServerLevel) level;
        if (!player.getAbilities().instabuild) stack.setDamageValue(stack.getDamageValue() + 1);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                s.kind == Kind.FLAME ? SoundEvents.FIRECHARGE_USE : SoundEvents.FIREWORK_ROCKET_BLAST,
                SoundSource.PLAYERS, 1.5f, s.pitch);
        if (s.kind == Kind.BULLET) level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.5f, Math.min(2f, s.pitch + 0.4f));
        Vec3 eye = player.getEyePosition();
        Vec3 muzzle = eye.add(player.getLookAngle().scale(1.2)).add(0, -0.2, 0);
        world.sendParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, 4, 0.05, 0.05, 0.05, 0.02);
        world.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 2, 0.02, 0.02, 0.02, 0.01);
        for (int i = 0; i < s.pellets; i++) ray(world, player, eye);
    }

    private void ray(ServerLevel world, Player player, Vec3 eye) {
        var r = player.getRandom();
        double sp = s.spread * (player.isShiftKeyDown() ? 0.3 : 1.6) + (player.isSprinting() ? 0.04 : 0);
        Vec3 dir = player.getLookAngle().add(r.nextGaussian() * sp, r.nextGaussian() * sp, r.nextGaussian() * sp).normalize();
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
        for (double d = 2; d < eye.distanceTo(end); d += s.kind == Kind.BULLET ? 3 : 1) {
            Vec3 p = eye.add(dir.scale(d));
            world.sendParticles(trail, p.x, p.y - 0.15, p.z, 1, 0, 0, 0, 0);
        }
        if (hit != null && hit.getEntity() instanceof LivingEntity target) {
            target.invulnerableTime = 0;
            boolean head = s.kind == Kind.BULLET && end.y > target.getEyeY() - 0.25;
            float dmg = s.damage * (float) (1 - 0.4 * eye.distanceTo(end) / s.range) * (head ? 2f : 1f);
            target.hurtServer(world, world.damageSources().playerAttack(player), dmg);
            if (head) {
                world.sendParticles(ParticleTypes.CRIT, end.x, end.y, end.z, 15, 0.1, 0.1, 0.1, 0.4);
                world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARROW_HIT_PLAYER, SoundSource.PLAYERS, 0.7f, 1.2f);
            }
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
