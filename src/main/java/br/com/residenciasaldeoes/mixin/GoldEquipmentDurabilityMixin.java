package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.equipment.BasicArmorMaterial;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Tiers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Item.class)
abstract class GoldEquipmentDurabilityMixin {
    @Inject(method = "getMaxDamage()I", at = @At("HEAD"), cancellable = true)
    private void kraftcity$stoneDurabilityForGold(CallbackInfoReturnable<Integer> callback) {
        var item = (Item)(Object)this;
        if (item == Items.GOLDEN_AXE || item == Items.GOLDEN_PICKAXE || item == Items.GOLDEN_HOE
                || item == Items.GOLDEN_SHOVEL || item == Items.GOLDEN_SWORD) {
            callback.setReturnValue(Tiers.STONE.getUses());
        } else if (item == Items.GOLDEN_HELMET || item == Items.GOLDEN_CHESTPLATE
                || item == Items.GOLDEN_LEGGINGS || item == Items.GOLDEN_BOOTS) {
            callback.setReturnValue(BasicArmorMaterial.STONE.getDurabilityForSlot(((ArmorItem)item).getSlot()));
        }
    }
}
