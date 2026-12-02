package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.ButcherMeatQuota;
import java.util.Collection;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraftforge.common.ForgeHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LivingEntity.class)
public abstract class ButcherDeathLootMixin {
    @Redirect(method = "dropAllDeathLoot", at = @At(value = "INVOKE", remap = false,
        target = "Lnet/minecraftforge/common/ForgeHooks;onLivingDrops(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;Ljava/util/Collection;IZ)Z"))
    private boolean kraftcity$limitProfessionalMeat(LivingEntity victim, DamageSource source,
            Collection<ItemEntity> drops, int looting, boolean recentlyHit) {
        boolean canceled = ForgeHooks.onLivingDrops(victim, source, drops, looting, recentlyHit);
        if (!canceled) ButcherMeatQuota.accountDrops(victim, source, drops);
        return canceled;
    }
}
