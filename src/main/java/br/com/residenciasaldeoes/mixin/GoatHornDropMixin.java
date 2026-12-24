package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.ButcherWork;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(Goat.class)
abstract class GoatHornDropMixin {
    @ModifyArg(method = "dropHorn", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private Entity kraftCity$markHorn(Entity drop) {
        if (drop instanceof ItemEntity item) ButcherWork.markPassiveResource((Goat) (Object) this, item);
        return drop;
    }
}
