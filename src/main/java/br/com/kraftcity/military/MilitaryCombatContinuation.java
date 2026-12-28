package br.com.kraftcity.military;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;

/** Holds the combat position while the dying entity can still spawn its successors. */
final class MilitaryCombatContinuation {
    private static final int SPAWN_WINDOW = 32;
    private static final Map<Villager, EndOfFight> ENDINGS = new WeakHashMap<>();
    private record EndOfFight(UUID defeated, long expires) {}

    private MilitaryCombatContinuation() {}

    static void defeated(ServerLevel level, Villager soldier, Entity enemy) {
        if (!(enemy instanceof Mob mob) || mob.isAlive()) return;
        var previous=ENDINGS.get(soldier);
        if (previous==null || !previous.defeated().equals(enemy.getUUID()))
            ENDINGS.put(soldier,new EndOfFight(enemy.getUUID(),level.getGameTime()+SPAWN_WINDOW));
    }

    static boolean waiting(ServerLevel level, Villager soldier) {
        var ending=ENDINGS.get(soldier);
        return ending!=null && level.getGameTime()<ending.expires();
    }

    static void hold(Villager soldier) {
        soldier.getNavigation().stop();
        MilitaryMount.stop(soldier);
        soldier.stopUsingItem();
    }

    static void clear(Villager soldier) { ENDINGS.remove(soldier); }
}
