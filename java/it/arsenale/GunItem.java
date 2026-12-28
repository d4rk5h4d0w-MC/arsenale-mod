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

    private static final java.util.Map<java.util.UUID, long[]> RELOAD = new java.util.HashMap<>();
    public Stats stats() { return s; }
    private static final java.util.Map<java.util.UUID, Long> FLASH = new java.util.HashMap<>();

    private static void pose(ItemStack stack, float v) {
        Long f = FLASH.get(player.getUUID());
        if (f != null && world.getGameTime() - f < 2 && r == null && (s.delay > 1 || world.getGameTime() % 2 == 0)) pose = 4f;
        pose(stack, pose);
    }

    public void shoot(ServerLevel world, Player player, ItemStack stack) {
        if (player.isSprinting() || RELOAD.containsKey(player.getUUID()) || player.getCooldowns().isOnCooldown(stack)) return;
        if (stack.getDamageValue() >= s.mag) { click(world, player, 2f); reload(world, player, stack); return; }
        player.getCooldowns().addCooldown(stack, s.delay);
        stack.setDamageValue(stack.getDamageValue() + 1);
        FLASH.put(player.getUUID(), world.getGameTime());
        pose(stack, 4f);
        world.playSound(null, player.getX(), player.getY(), player.getZ(),
                net.minecraft.sounds.SoundEvent.createVariableRangeEvent(net.minecraft.resources.Identifier.fromNamespaceAndPath("arsenale", name())),
                SoundSource.PLAYERS, 3f, 0.95f + player.getRandom().nextFloat() * 0.1f);
        Vec3 eye = player.getEyePosition();
        Vec3 m = eye.add(player.getLookAngle().scale(1.3)).add(0, player.isUsingItem() ? -0.1 : -0.25, 0);
        world.sendParticles(ParticleTypes.SMOKE, m.x, m.y, m.z, 3, 0.03, 0.03, 0.03, 0.01);
        world.sendParticles(ParticleTypes.END_ROD, m.x, m.y, m.z, s.pellets > 1 ? 8 : 1, 0.02, 0.02, 0.02, 0.06);
        world.sendParticles(ParticleTypes.SMALL_FLAME, m.x, m.y, m.z, 2, 0.02, 0.02, 0.02, 0.01);
        for (int i = 0; i < s.pellets; i++) ray(world, player, eye);
        if (stack.getDamageValue() >= s.mag) reload(world, player, stack);
    }

    private void ray(ServerLevel world, Player player, Vec3 eye) {
        var r = player.getRandom();
        double sp = s.spread * (player.isUsingItem() ? 0.15 : 1.8) + (player.isSprinting() ? 0.04 : 0);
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
            default -> new net.minecraft.core.particles.DustParticleOptions(color(), s.damage > 12 ? 0.8f : 0.4f);
        };
        for (double d = 2; d < eye.distanceTo(end); d += s.kind == Kind.BULLET ? (s.pellets > 1 ? 2 : 0.7) : 0.6) {
            Vec3 p = eye.add(dir.scale(d));
            world.sendParticles(trail, p.x, p.y - (player.isUsingItem() ? 0.08 : 0.25) * Math.max(0, 1 - d / 12), p.z, 1, 0, 0, 0, 0);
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
        if (hit == null && block.getType() != net.minecraft.world.phys.HitResult.Type.MISS)
            world.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, world.getBlockState(block.getBlockPos())), end.x, end.y, end.z, 10, 0.1, 0.1, 0.1, 0.1);
        if (s.kind == Kind.ROCKET) world.explode(player, end.x, end.y, end.z, 4f, Level.ExplosionInteraction.NONE);
        else if (s.kind == Kind.THUNDER) {
            world.sendParticles(ParticleTypes.ELECTRIC_SPARK, end.x, end.y, end.z, 80, 0.5, 1.5, 0.5, 0.3);
            world.playSound(null, end.x, end.y, end.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 1f, 1.3f);
        } else world.sendParticles(ParticleTypes.SMOKE, end.x, end.y, end.z, 5, 0.05, 0.05, 0.05, 0.02);
    }
}
