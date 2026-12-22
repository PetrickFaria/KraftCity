package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.client.FishingLines;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.conditional.FishingRodCast;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FishingRodCast.class)
abstract class FishingRodCastMixin {
    @Inject(method = "get", at = @At("HEAD"), cancellable = true)
    private void kraftcity$rodCast(ItemStack item, ClientLevel level, LivingEntity owner, int seed,
                                  ItemDisplayContext display, CallbackInfoReturnable<Boolean> callback) {
        if (owner instanceof Villager worker && FishingLines.casting(worker)) callback.setReturnValue(true);
    }
}
