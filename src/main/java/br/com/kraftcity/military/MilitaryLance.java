package br.com.kraftcity.military;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

final class MilitaryLance {
    private static final Identifier SWORD_DAMAGE =
            Identifier.fromNamespaceAndPath("residenciasaldeoes","knight_lance_damage");

    private MilitaryLance() {}

    static boolean hit(ServerLevel level,Villager knight,LivingEntity target,ItemStack lance) {
        var attack=knight.getAttribute(Attributes.ATTACK_DAMAGE);
        double correction=matchingSwordDamage(lance.getItem());
        if (attack!=null && correction!=0)
            attack.addTransientModifier(new AttributeModifier(SWORD_DAMAGE,correction,AttributeModifier.Operation.ADD_VALUE));
        try {
            int wear=lance.getDamageValue();
            boolean hit=knight.doHurtTarget(level,target);
            if (hit && !lance.isEmpty() && lance.getDamageValue()==wear)
                lance.hurtAndBreak(1,knight,EquipmentSlot.MAINHAND);
            return hit;
        } finally {
            if (attack!=null && correction!=0) attack.removeModifier(SWORD_DAMAGE);
        }
    }

    private static double matchingSwordDamage(Item lance) {
        var name=BuiltInRegistries.ITEM.getKey(lance);
        if (name==null) return 0;
        var material=name.getPath();
        if (!material.endsWith("_spear") && !material.endsWith("_lance")) return 0;
        var swordId=name.withPath(material.substring(0,material.length()-6)+"_sword");
        var sword=BuiltInRegistries.ITEM.getOptional(swordId).orElse(null);
        if (sword==null || !sword.getDefaultInstance().is(ItemTags.SWORDS)) return 0;
        return baseWeaponDamage(sword)-baseWeaponDamage(lance);
    }

    private static double baseWeaponDamage(Item item) {
        var modifiers=item.getDefaultInstance().get(DataComponents.ATTRIBUTE_MODIFIERS);
        if (modifiers==null) return 0;
        for (var entry:modifiers.modifiers()) {
            if (entry.attribute().equals(Attributes.ATTACK_DAMAGE)
                    && entry.modifier().is(Item.BASE_ATTACK_DAMAGE_ID)
                    && entry.slot().test(EquipmentSlot.MAINHAND)) return entry.modifier().amount();
        }
        return 0;
    }
}
