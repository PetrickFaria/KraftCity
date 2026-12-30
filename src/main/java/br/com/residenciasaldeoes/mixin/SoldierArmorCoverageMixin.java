package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.military.client.SoldierArmorCoverage;
import br.com.residenciasaldeoes.client.render.ResidentVillagerRenderState;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.npc.VillagerModel;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ModelFeatureRenderer.class)
public abstract class SoldierArmorCoverageMixin {
    @WrapOperation(method = "renderModel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void kraftcity$renderCoveredModel(Model<?> model, PoseStack poses, VertexConsumer vertices,
                                              int light, int overlay, int color, Operation<Void> render,
                                              net.minecraft.client.renderer.SubmitNodeStorage.ModelSubmit<?> submit) {
        if (submit.state() instanceof ResidentVillagerRenderState soldier && soldier.soldier && !soldier.steve
                && model instanceof VillagerModel villagerModel) {
            try (var coverage = new SoldierArmorCoverage(soldier.villager, villagerModel.root())) {
                render.call(model, poses, vertices, light, overlay, color);
            }
        } else {
            render.call(model, poses, vertices, light, overlay, color);
        }
    }
}
