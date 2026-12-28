package br.com.kraftcity.military;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;

/** Mirrors a completed server attack attempt for renderers that do not advance the vanilla player swing. */
public final class MilitaryStrike {
    public static final byte MAIN_HAND = 104;
    public static final int DURATION = 8;

    private MilitaryStrike() {}

    static void swing(ServerLevel level, Villager soldier) {
        soldier.swing(InteractionHand.MAIN_HAND);
        level.broadcastEntityEvent(soldier, MAIN_HAND);
    }

    public interface Visual {
        float kraftcity$militaryStrikeAge(float partialTick);
    }
}
