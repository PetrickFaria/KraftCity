package br.com.residenciasaldeoes;

import br.com.kraftcity.employment.EmploymentData;
import br.com.residenciasaldeoes.data.ResidenceData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.npc.Villager;

public final class ResidentHunger {
    public static final int MAX = 16;
    static final int MEAL_THRESHOLD = MAX / 2;
    private static final int CRITICAL = 1;
    private static final int POINT_COST = 18_000;
    private static final int DAMAGE_INTERVAL = 200;
    private static final String ELAPSED = "kraftcity_resident_hunger_progress";

    static void tick(ServerLevel level, Villager resident) {
        if (!resident.isAlive()) return;
        var data = ResidenceData.get(level);
        if (data.owner(resident.getUUID()) == null) return;
        int hunger = data.residentHunger(resident.getUUID());
        if (hunger > 0) {
            CompoundTag tag = resident.getPersistentData();
            // Four units per simulated tick yields 4,500 ticks per point, five yields 3,600.
            int accumulated = tag.getInt(ELAPSED) + (EmploymentData.get(level).assigned(resident.getUUID()) == null ? 4 : 5);
            if (accumulated >= POINT_COST) {
                data.setResidentHunger(resident.getUUID(), --hunger);
                accumulated -= POINT_COST;
            }
            tag.putInt(ELAPSED, hunger == 0 ? 0 : accumulated);
        }
        if (hunger <= CRITICAL && resident.tickCount % DAMAGE_INTERVAL == 0 && resident.getHealth() > 1
                && !ResidentialMeals.eating(resident)) {
            resident.hurt(DamageSource.STARVE, Math.min(1, resident.getHealth() - 1));
        }
    }

    public static boolean critical(ServerLevel level, Villager resident) {
        var data = ResidenceData.get(level);
        return data.owner(resident.getUUID()) != null && data.residentHunger(resident.getUUID()) <= CRITICAL;
    }

    static void feed(ResidenceData data, Villager resident, int points) {
        var id = resident.getUUID();
        int before = data.residentHunger(id);
        data.setResidentHunger(id, before + points);
        if (before < MAX && data.residentHunger(id) == MAX) {
            resident.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100));
        }
    }

    private ResidentHunger() {}
}
