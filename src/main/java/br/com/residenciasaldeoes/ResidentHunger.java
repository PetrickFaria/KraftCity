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
    private static final int POINT_COST = 36_000;
    private static final int DAMAGE_INTERVAL = 200;
    private static final String LEGACY_ELAPSED = "kraftcity_resident_hunger_progress";
    private static final String PREVIOUS_ELAPSED = "kraftcity_resident_hunger_progress_24000";
    private static final String ELAPSED = "kraftcity_resident_hunger_progress_36000";

    static void tick(ServerLevel level, Villager resident) {
        if (!resident.isAlive()) return;
        var data = ResidenceData.get(level);
        if (data.owner(resident.getUUID()) == null) return;
        int hunger = data.residentHunger(resident.getUUID());
        CompoundTag tag = resident.getPersistentData();
        if (tag.contains(PREVIOUS_ELAPSED) || tag.contains(LEGACY_ELAPSED)) {
            if (!tag.contains(ELAPSED)) {
                boolean previous = tag.contains(PREVIOUS_ELAPSED);
                int oldCost = previous ? 24_000 : 18_000;
                int oldProgress = net.minecraft.util.Mth.clamp(tag.getInt(previous ? PREVIOUS_ELAPSED : LEGACY_ELAPSED), 0, oldCost - 1);
                tag.putInt(ELAPSED, hunger == 0 ? 0 : oldProgress * POINT_COST / oldCost);
            }
            tag.remove(PREVIOUS_ELAPSED);
            tag.remove(LEGACY_ELAPSED);
        }
        if (hunger > 0) {
            // Four units per server tick yields 9,000 ticks per point, five yields 7,200.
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

    public static boolean showsFed(int hunger) {
        return hunger >= MEAL_THRESHOLD;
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
            resident.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 300));
        }
    }

    private ResidentHunger() {}
}
