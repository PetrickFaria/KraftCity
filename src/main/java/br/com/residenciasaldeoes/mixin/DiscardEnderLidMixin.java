package br.com.residenciasaldeoes.mixin;

import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.ContainerOpenersCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EnderChestBlockEntity.class)
public interface DiscardEnderLidMixin {
    @Accessor("openersCounter")
    ContainerOpenersCounter kraftcity$openers();
}
