package br.com.residenciasaldeoes.mixin;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraftforge.client.model.pipeline.BakedQuadBuilder;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps Forge 68.0.1's vertex cursor on the current vertex, including its UV. */
@Mixin(value = BakedQuadBuilder.class, remap = false)
abstract class ForgeObjQuadBuilderMixin {
    @Shadow private Vector3f[] positions;
    @Shadow int vertexIndex;
    @Shadow public abstract BakedQuad build();

    @Inject(method = "setup", at = @At("TAIL"))
    private void kraftcity$beforeFirstVertex(CallbackInfo callback) {
        vertexIndex = -1;
    }

    @Inject(method = "addVertex", at = @At("HEAD"), cancellable = true)
    private void kraftcity$appendVertex(float x, float y, float z, CallbackInfoReturnable<VertexConsumer> callback) {
        if (vertexIndex == positions.length - 1) build();
        positions[++vertexIndex].set(x, y, z);
        callback.setReturnValue((VertexConsumer) (Object) this);
    }
}
