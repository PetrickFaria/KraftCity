package br.com.residenciasaldeoes.mixin;

import br.com.residenciasaldeoes.client.render.ResidentVillagerRenderState;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.renderer.entity.VillagerRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Supplies a resident's full skin as the renderer's base texture, preserving PNG alpha. */
@Mixin(VillagerRenderer.class)
public abstract class VillagerRendererMixin {
    @Inject(method = "createRenderState()Lnet/minecraft/client/renderer/entity/state/VillagerRenderState;",
            at = @At("HEAD"), cancellable = true)
    private void kraftcity$createResidentState(CallbackInfoReturnable<VillagerRenderState> callback) {
        callback.setReturnValue(new ResidentVillagerRenderState());
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/npc/villager/Villager;Lnet/minecraft/client/renderer/entity/state/VillagerRenderState;F)V",
            at = @At("TAIL"))
    private void kraftcity$extractResident(Villager villager, VillagerRenderState state, float partialTick,
                                          CallbackInfo callback) {
        if (state instanceof ResidentVillagerRenderState resident) resident.extractResident(villager, partialTick);
    }

    @Inject(method = "getTextureLocation(Lnet/minecraft/client/renderer/entity/state/VillagerRenderState;)Lnet/minecraft/resources/Identifier;",
            at = @At("HEAD"), cancellable = true)
    private void residenciasaldeoes$useFullResidentSkin(VillagerRenderState state, CallbackInfoReturnable<Identifier> callback) {
        if (!(state instanceof ResidentVillagerRenderState resident) || resident.villager == null) return;
        if (resident.completeSkin) callback.setReturnValue(resident.skin);
        else if (resident.steve) callback.setReturnValue(DefaultPlayerSkin.get(resident.villager.getUUID()).body().texturePath());
    }
}
