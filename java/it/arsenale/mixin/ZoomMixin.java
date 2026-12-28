package it.arsenale.mixin;

import it.arsenale.GunItem;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayer.class)
public class ZoomMixin {
    @Inject(method = "getFieldOfViewModifier", at = @At("RETURN"), cancellable = true)
    private void zoom(boolean first, float scale, CallbackInfoReturnable<Float> cir) {
        AbstractClientPlayer p = (AbstractClientPlayer) (Object) this;
        if (first && p.isUsingItem() && p.getUseItem().getItem() instanceof GunItem g)
            cir.setReturnValue(cir.getReturnValue() * (g.stats().range() > 100 ? 0.2f : 0.7f));
    }
}
