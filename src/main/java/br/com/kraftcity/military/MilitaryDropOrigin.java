package br.com.kraftcity.military;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.WorkBlockEntity;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

public final class MilitaryDropOrigin {
    private static final String HOSTILE = "KraftCityHostileDrop";
    private static final String PASSIVE = "KraftCityNonHostileDrop";
    private static final String COMBAT = "KraftCityCombatLoot";
    private static final String PERSONAL = "KraftCityPlayerToss";
    private static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> COMMON =
            net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                    net.minecraft.resources.Identifier.fromNamespaceAndPath("kraftcity", "military_common_drops"));
    private static final String ORIGIN = "KraftCityMilitaryDropWorker";

    static void record(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Mob) || !(event.getEntity().level() instanceof ServerLevel level)) return;
        boolean hostile = MilitaryHostility.automaticallyHostile(event.getEntity()) || MilitaryHostility.creeper(event.getEntity());
        Villager soldier = event.getSource().getEntity() instanceof Villager v && Military.isSoldier(v) ? v : null;
        var station = soldier == null ? null : Military.station(soldier);
        for (var drop : event.getDrops()) {
            boolean killedInCombat = (hostile || station != null)
                    && drop.distanceToSqr(event.getEntity()) <= 9;
            if (killedInCombat) drop.getPersistentData().putBoolean(COMBAT, true);
            if (station != null && Military.insideArea(station, event.getEntity().position()))
                drop.getPersistentData().store(ORIGIN, net.minecraft.core.UUIDUtil.CODEC, soldier.getUUID());
            drop.getPersistentData().putBoolean(hostile ? HOSTILE : PASSIVE, true);
        }
    }

    static void playerToss(ItemEntity item) {
        item.getPersistentData().putBoolean(PERSONAL, true);
    }

    private static UUID worker(ItemEntity item) {
        var data = item.getPersistentData();
        return data.read(ORIGIN, net.minecraft.core.UUIDUtil.CODEC).isPresent() ? data.read(ORIGIN, net.minecraft.core.UUIDUtil.CODEC).orElseThrow() : null;
    }

    static boolean combatLoot(ItemEntity item) {
        return item.getPersistentData().getBooleanOr(COMBAT, false);
    }

    static boolean within(EmploymentData.Station station, ItemEntity item) {
        return Military.insideArea(station, item.position())
                && (combatLoot(item) || Military.mode(station) != Military.Mode.GUARD
                    || Vec3.atCenterOf(station.pos).distanceToSqr(item.position()) <= 625);
    }

    static boolean belongsTo(ItemEntity item, Villager soldier) {
        if (item.getOwner() != null) return false;
        return combatLoot(item) || item.getItem().is(COMMON) || item.getPersistentData().getBooleanOr(HOSTILE, false)
                || soldier.getUUID().equals(worker(item))
                || br.com.kraftcity.employment.WorkerPickup.allows(soldier, item.getItem());
    }

    public static boolean same(ItemEntity a, ItemEntity b) {
        return combatLoot(a) == combatLoot(b) && Objects.equals(worker(a), worker(b))
                && a.getPersistentData().getBooleanOr(HOSTILE, false) == b.getPersistentData().getBooleanOr(HOSTILE, false)
                && a.getPersistentData().getBooleanOr(PASSIVE, false) == b.getPersistentData().getBooleanOr(PASSIVE, false)
                && a.getPersistentData().getBooleanOr(PERSONAL, false) == b.getPersistentData().getBooleanOr(PERSONAL, false);
    }

    public static boolean reserved(ServerLevel level, ItemEntity item) {
        if (item.getOwner() != null) return false;
        for(var station : EmploymentData.get(level).stations()){
            if(!Military.military(station)||!station.active||station.worker==null
                    ||!station.dimension.equals(level.dimension())||!within(station,item)
                    ||!Military.onDuty(level,station)||!level.hasChunkAt(station.pos)
                    ||!(level.getBlockEntity(station.pos) instanceof WorkBlockEntity post)
                    ||!station.id.equals(post.identity())
                    ||!(level.getEntity(station.worker) instanceof Villager soldier)||!soldier.isAlive()
                    ||soldier.isSleeping()||soldier.isNoAi()
                    ||!belongsTo(item,soldier)||MilitaryLoot.capacity(station,item.getItem())==0
                    ||MilitaryRole.of(station)==MilitaryRole.ARCHER && MilitaryAmmo.arrow(item.getItem())
                        && MilitaryAmmo.count(station)>=MilitaryAmmo.LIMIT
                    ||!combatLoot(item)&&MilitaryLoot.blocked(MilitaryLoot.residentialAreas(level,new MilitaryArea(station)),item.position())
                    ||soldier.getPersistentData().getBooleanOr("residenciasaldeoes_home_return_forced", false))continue;
            if (Military.mode(station)!=Military.Mode.FOLLOW) return true;
            var owner=Military.linkedPlayer(level,station);
            if (owner==null || soldier.distanceToSqr(owner)>49) continue;
            var horse=MilitaryMount.ridden(soldier);
            if (horse==null ? soldier.distanceToSqr(item)<=1.44 : MilitaryMount.reachesLoot(horse,soldier,item))
                return true;
        }
        return false;
    }

}
