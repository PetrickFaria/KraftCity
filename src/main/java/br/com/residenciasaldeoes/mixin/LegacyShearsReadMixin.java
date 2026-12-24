package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.IndustrialTools;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Converts the wear of historical shears as their registry alias is decoded. */
@Mixin(ItemStack.class)
abstract class LegacyShearsReadMixin {
    @ModifyExpressionValue(method = "<clinit>", at = @At(value = "INVOKE",
        target = "Lcom/mojang/serialization/MapCodec;recursive(Ljava/lang/String;Ljava/util/function/Function;)Lcom/mojang/serialization/MapCodec;"))
    private static MapCodec<ItemStack> kraftcity$convertLegacyShears(MapCodec<ItemStack> codec) {
        return codec.mapResult(new MapCodec.ResultFunction<>() {
            @Override
            public <T> DataResult<ItemStack> apply(DynamicOps<T> ops, MapLike<T> input, DataResult<ItemStack> decoded) {
                T value = input.get("id");
                if (value == null) return decoded;
                int oldMaximum = IndustrialTools.legacyShearsDurability(ops.getStringValue(value).result().orElse(""));
                if (oldMaximum == 0) return decoded;
                return decoded.map(stack -> {
                    int newMaximum = Items.SHEARS.getDefaultInstance().getMaxDamage();
                    var storedMaximum = stack.getComponentsPatch().get(DataComponents.MAX_DAMAGE);
                    int originalMaximum = storedMaximum != null && storedMaximum.orElse(null) instanceof Integer maximum ? maximum : oldMaximum;
                    int wear = Math.round((float) stack.getOrDefault(DataComponents.DAMAGE, 0) * newMaximum / Math.max(1, originalMaximum));
                    stack.set(DataComponents.MAX_DAMAGE, newMaximum);
                    stack.setDamageValue(Math.min(newMaximum - 1, wear));
                    return stack;
                });
            }

            @Override
            public <T> RecordBuilder<T> coApply(DynamicOps<T> ops, ItemStack stack, RecordBuilder<T> encoded) {
                return encoded;
            }
        });
    }
}
