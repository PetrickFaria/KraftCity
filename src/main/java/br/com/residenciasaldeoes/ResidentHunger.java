package br.com.residenciasaldeoes;

import br.com.kraftcity.employment.EmploymentData;
import br.com.residenciasaldeoes.data.ResidenceData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.npc.Villager;

public final class ResidentHunger {
    public static final int MAX = 20;
    static final int MEAL_THRESHOLD = 12;
    private static final int PORTION = 4;
    private static final int CRITICAL = 1;
    private static final int SAMPLE_TICKS = 20;
    private static final int EXERTION_PER_POINT = 6000;
    private static final int DAMAGE_INTERVAL = 200;
    private static final String EXERTION = "kraftcity_resident_exertion";

    static void tick(ServerLevel level, Villager resident) {
        if (!resident.isAlive() || resident.tickCount % SAMPLE_TICKS != 0) return;
        var data = ResidenceData.get(level);
        if (data.owner(resident.getUUID()) == null) return;
        int hunger = data.residentHunger(resident.getUUID());
        if (hunger > 0) {
            CompoundTag tag = resident.getPersistentData();
            int accumulated = tag.getInt(EXERTION) + SAMPLE_TICKS * activity(level, resident);
            if (accumulated >= EXERTION_PER_POINT) {
                data.setResidentHunger(resident.getUUID(), --hunger);
                accumulated -= EXERTION_PER_POINT;
            }
            tag.putInt(EXERTION, accumulated);
        }
        if (hunger <= CRITICAL && resident.tickCount % DAMAGE_INTERVAL == 0 && resident.getHealth() > 1) {
            resident.hurt(DamageSource.STARVE, Math.min(1, resident.getHealth() - 1));
        }
    }

    private static int activity(ServerLevel level, Villager resident) {
        if (resident.isSleeping()) return 1;
        if (resident.isSprinting()) return 5;
        if (!resident.getNavigation().isDone()) return 3;
        return EmploymentData.get(level).assigned(resident.getUUID()) != null
                && VillagerResidenceEvents.civilianWorkHours(level.getDayTime()) ? 3 : 2;
    }

    public static boolean critical(ServerLevel level, Villager resident) {
        var data = ResidenceData.get(level);
        return data.owner(resident.getUUID()) != null && data.residentHunger(resident.getUUID()) <= CRITICAL;
    }

    static void feed(ResidenceData data, Villager resident) {
        var id = resident.getUUID();
        data.setResidentHunger(id, data.residentHunger(id) + PORTION);
    }

    private ResidentHunger() {}
}
