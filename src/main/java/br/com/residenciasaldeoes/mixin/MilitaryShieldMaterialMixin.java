package br.com.residenciasaldeoes.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.renderer.special.ShieldSpecialRenderer;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ShieldSpecialRenderer.class)
public abstract class MilitaryShieldMaterialMixin {
    @Unique private static final Map<String, Material> KRAFTCITY_SHIELDS =
            Stream.of("stone", "iron", "gold", "emerald", "diamond", "netherite").collect(Collectors.toUnmodifiableMap(
                material -> material + "_shield",
                material -> new Material(net.minecraft.client.renderer.Sheets.SHIELD_SHEET,
                        net.minecraft.resources.Identifier.withDefaultNamespace("entity/shield_base_nopattern_kraftcity_" + material))));

    @ModifyExpressionValue(method = "submit", at = @At(value = "FIELD", target =
            "Lnet/minecraft/client/resources/model/ModelBakery;NO_PATTERN_SHIELD:Lnet/minecraft/client/resources/model/Material;"))
    private Material kraftcity$recolorWood(Material vanilla, @Local(argsOnly = true) DataComponentMap components) {
        if (components == null) return vanilla;
        var itemModel = components.get(DataComponents.ITEM_MODEL);
        return itemModel == null || !itemModel.getNamespace().equals("residenciasaldeoes")
                ? vanilla : KRAFTCITY_SHIELDS.getOrDefault(itemModel.getPath(), vanilla);
    }
}
