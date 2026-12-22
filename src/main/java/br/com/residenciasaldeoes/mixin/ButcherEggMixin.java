package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.ButcherWork;
import java.util.function.BiConsumer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootTable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Chicken.class)
abstract class ButcherEggMixin {
    @Redirect(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/animal/chicken/Chicken;dropFromGiftLootTable(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/resources/ResourceKey;Ljava/util/function/BiConsumer;)Z"))
    private boolean kraftcity$markLaidEgg(Chicken chicken, ServerLevel level, ResourceKey<LootTable> loot,
                                         BiConsumer<ServerLevel, ItemStack> vanilla) {
        return chicken.dropFromGiftLootTable(level, loot,
                (world, egg) -> ButcherWork.markEgg(chicken, chicken.spawnAtLocation(world, egg)));
    }
}
