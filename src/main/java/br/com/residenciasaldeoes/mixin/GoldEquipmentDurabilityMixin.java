package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.equipment.BasicArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ToolMaterial;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemStack.class)
abstract class GoldEquipmentDurabilityMixin {
    @Inject(method = "getMaxDamage()I", at = @At("HEAD"), cancellable = true)
    private void kraftcity$stoneDurabilityForGold(CallbackInfoReturnable<Integer> callback) {
        var item = ((ItemStack)(Object)this).getItem();
        if (item == Items.GOLDEN_AXE || item == Items.GOLDEN_PICKAXE || item == Items.GOLDEN_HOE
                || item == Items.GOLDEN_SHOVEL || item == Items.GOLDEN_SWORD) {
            callback.setReturnValue(ToolMaterial.STONE.durability());
        } else {
            ArmorType armor = item == Items.GOLDEN_HELMET ? ArmorType.HELMET
                    : item == Items.GOLDEN_CHESTPLATE ? ArmorType.CHESTPLATE
                    : item == Items.GOLDEN_LEGGINGS ? ArmorType.LEGGINGS
                    : item == Items.GOLDEN_BOOTS ? ArmorType.BOOTS : null;
            if (armor != null) callback.setReturnValue(armor.getDurability(BasicArmorMaterial.STONE.durability()));
        }
    }
}
