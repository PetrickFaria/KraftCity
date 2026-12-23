package br.com.kraftcity.equipment;

import br.com.residenciasaldeoes.mixin.ArrowBaseDamageAccessor;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.BowItem;

public final class MaterialBow extends BowItem {
    private final double arrowDamageBonus;

    MaterialBow(Properties properties, double arrowDamageBonus) {
        super(properties);
        this.arrowDamageBonus = arrowDamageBonus;
    }

    @Override
    public AbstractArrow customArrow(AbstractArrow arrow, net.minecraft.world.item.ItemStack projectile, net.minecraft.world.item.ItemStack weapon) {
        arrow.setBaseDamage(((ArrowBaseDamageAccessor) arrow).kraftcity$baseDamage() + arrowDamageBonus);
        return arrow;
    }
}
