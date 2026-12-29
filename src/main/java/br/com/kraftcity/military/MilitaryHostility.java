package br.com.kraftcity.military;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;

public final class MilitaryHostility {
    private static final TagKey<EntityType<?>> HOSTILE = tag("military_hostile");
    private static final TagKey<EntityType<?>> NEUTRAL = tag("military_neutral");
    private static final TagKey<EntityType<?>> CREEPERS = tag("military_creepers");

    private MilitaryHostility() {}

    private static TagKey<EntityType<?>> tag(String path) {
        return TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath("kraftcity", path));
    }

    static TagKey<EntityType<?>> creeperTag() { return CREEPERS; }

    public static boolean creeper(LivingEntity entity) {
        return entity instanceof Creeper || entity.getType().is(CREEPERS);
    }

    static boolean neutral(EntityType<?> type, LivingEntity entity) {
        return type.is(NEUTRAL) || entity instanceof NeutralMob
                || MilitaryNetwork.vanillaNeutral(BuiltInRegistries.ENTITY_TYPE.getKey(type));
    }

    static boolean hostileType(EntityType<?> type) {
        return type.is(HOSTILE) || type.getCategory() == MobCategory.MONSTER;
    }

    public static boolean automaticallyHostile(LivingEntity entity) {
        if (!(entity instanceof Mob mob) || entity instanceof Villager || creeper(entity)) return false;
        if (neutral(mob.getType(), mob)) {
            var target = mob.getTarget();
            return target != null && target.isAlive() && !mob.isAlliedTo(target)
                    && (target instanceof Villager || target instanceof Player);
        }
        return mob instanceof Enemy || hostileType(mob.getType());
    }
}
