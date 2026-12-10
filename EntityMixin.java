package de.naro.client.mixin;

import de.naro.client.NaroState;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Vergrößert die Zielerfassungs-Hitbox anderer Entities (nur Client, nur Zielen). */
@Mixin(Entity.class)
public abstract class EntityMixin {
    @Inject(method = "getPickRadius", at = @At("RETURN"), cancellable = true)
    private void naroclient$biggerPickRadius(CallbackInfoReturnable<Float> cir) {
        if (!NaroState.bigHitbox) return;
        if ((Object) this == Minecraft.getInstance().player) return;
        cir.setReturnValue(cir.getReturnValue() + NaroState.hitboxExtra());
    }
}
