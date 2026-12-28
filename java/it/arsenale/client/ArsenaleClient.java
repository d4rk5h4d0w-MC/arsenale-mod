package it.arsenale.client;

import com.mojang.blaze3d.platform.InputConstants;
import it.arsenale.Azione;
import it.arsenale.GunItem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public class ArsenaleClient implements ClientModInitializer {
    private static long next;

    @Override
    public void onInitializeClient() {
        ClientPreAttackCallback.EVENT.register((mc, player, clicks) -> {
            var st = player.getMainHandItem();
            if (!(st.getItem() instanceof GunItem g)) return false;
            var s = g.stats();
            long now = mc.level.getGameTime();
            if ((s.auto() || clicks > 0) && now >= next && !player.isSprinting() && !player.getCooldowns().isOnCooldown(st)) {
                next = now + s.delay();
                ClientPlayNetworking.send(new Azione(false));
                if (st.getDamageValue() < s.mag()) {
                    float k = player.isUsingItem() ? 0.6f : 1.3f;
                    player.setXRot(player.getXRot() - s.recoil() * k);
                    player.setYRot(player.getYRot() + (player.getRandom().nextFloat() - 0.5f) * s.recoil() * k);
                }
            }
            return true;
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.player != null && mc.screen == null && mc.player.getMainHandItem().getItem() instanceof GunItem
                    && InputConstants.isKeyDown(mc.getWindow(), GLFW.GLFW_KEY_R))
                ClientPlayNetworking.send(new Azione(true));
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("arsenale", "mirino"), (gui, delta) -> {
            var p = Minecraft.getInstance().player;
            if (p == null || !(p.getMainHandItem().getItem() instanceof GunItem g)) return;
            var st = p.getMainHandItem();
            int W = gui.guiWidth(), H = gui.guiHeight(), cx = W / 2, cy = H / 2;
            gui.drawString(Minecraft.getInstance().font, (g.stats().mag() - st.getDamageValue()) + " / " + g.stats().mag(), W - 60, H - 30, 0xFFFFFFFF);
            if (!p.isUsingItem()) return;
            if (g.stats().range() > 100) {
                int r = H * 2 / 5;
                for (int y = 0; y < H; y++) {
                    int dy = y - cy;
                    int half = Math.abs(dy) >= r ? 0 : (int) Math.sqrt(r * r - dy * dy);
                    gui.fill(0, y, cx - half, y + 1, 0xFF000000);
                    gui.fill(cx + half, y, W, y + 1, 0xFF000000);
                }
                gui.fill(cx - r, cy, cx + r, cy + 1, 0xFF000000);
                gui.fill(cx, cy - r, cx + 1, cy + r, 0xFF000000);
            }
            gui.fill(cx - 1, cy - 1, cx + 1, cy + 1, 0xFFFF2020);
        });
    }
}
