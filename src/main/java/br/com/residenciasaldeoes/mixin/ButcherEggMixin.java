package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.ButcherWork;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ItemLike;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Chicken.class)
abstract class ButcherEggMixin {
    @Redirect(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/animal/chicken/Chicken;spawnAtLocation(Lnet/minecraft/world/level/ItemLike;)Lnet/minecraft/world/entity/item/ItemEntity;"))
    private ItemEntity kraftcity$markLaidEgg(Chicken chicken, ItemLike egg) {
        var item = chicken.spawnAtLocation(egg);
        ButcherWork.markEgg(chicken, item);
        return item;
    }
}
