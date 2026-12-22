package br.com.residenciasaldeoes.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ItemStackRenderState.LayerRenderState.class)
public interface ItemLayerTransformAccessor {
    @Accessor("itemTransform")
    ItemTransform kraftcity$itemTransform();

    @Invoker("applyTransform")
    void kraftcity$applyTransform(PoseStack.Pose pose);
}
