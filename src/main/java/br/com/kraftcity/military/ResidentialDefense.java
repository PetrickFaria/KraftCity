package br.com.kraftcity.military;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.ResidentialLadderRoute;
import br.com.residenciasaldeoes.ResidentialMeals;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;

/** Shares the survey of loaded residences across soldiers, including those off duty. */
final class ResidentialDefense {
    private static final long SCAN_INTERVAL = 5;
    private static final String INTERRUPTED_MEAL = "KCResidentialDefenseMeal";
    private static final Map<ServerLevel, Survey> SURVEYS = new WeakHashMap<>();
    private static final Map<Villager, Response> RESPONSES = new WeakHashMap<>();

    private record Incursion(ResidenceData.Home home, Mob attacker) {}
    private record Survey(long nextScan, List<Incursion> incursions) {}
    private record Response(Incursion incursion, MilitaryArea routeArea) {}

    private ResidentialDefense() {}

    private static boolean available(ServerLevel level, ResidenceData.Home home) {
        return home.dimension.equals(level.dimension()) && level.hasChunkAt(home.pos)
            && level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity;
    }

    private static List<Incursion> survey(ServerLevel level) {
        var survey = SURVEYS.get(level);
        if (survey != null && level.getGameTime() < survey.nextScan()) return survey.incursions();
        var incursions = new ArrayList<Incursion>();
        for (var home : ResidenceData.get(level).homes()) {
            if (!available(level, home)) continue;
            var bounds = home.bounds();
            for (var mob : level.getEntitiesOfClass(Mob.class, bounds,
                    candidate -> candidate.isAlive() && bounds.contains(candidate.position())
                        && (MilitaryHostility.automaticallyHostile(candidate) || MilitaryHostility.creeper(candidate))))
                incursions.add(new Incursion(home, mob));
        }
        SURVEYS.put(level, new Survey(level.getGameTime() + SCAN_INTERVAL, incursions));
        return incursions;
    }

    static Incursion find(ServerLevel level, EmploymentData.Station station, Villager soldier) {
        if (soldier.isNoAi() || soldier.isPassenger() || !soldier.isAlive()) return null;
        var existing = RESPONSES.get(soldier);
        if (existing != null && eligible(level, station, soldier, existing.incursion())) return existing.incursion();
        Incursion closest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (var candidate : survey(level)) {
            double next = soldier.distanceToSqr(candidate.attacker());
            if (next < distance && eligible(level, station, soldier, candidate)) {
                closest = candidate;
                distance = next;
            }
        }
        return closest;
    }

    private static boolean eligible(ServerLevel level, EmploymentData.Station station, Villager soldier, Incursion incursion) {
        var home = incursion.home();
        var bounds = home.bounds();
        return station.dimension.equals(level.dimension()) && available(level, home)
            && Military.areaBounds(station.pos).intersects(bounds) && bounds.contains(incursion.attacker().position())
            && Military.defenseAttacker(level, station, soldier, incursion.attacker());
    }

    static boolean tick(ServerLevel level, EmploymentData.Station station, Villager soldier) {
        var previous = RESPONSES.get(soldier);
        var incursion = find(level, station, soldier);
        var data = soldier.getPersistentData();
        if (incursion == null) {
            if (previous != null) {
                RESPONSES.remove(soldier);
                Military.finishTravelDefense(level, station, soldier);
            }
            if (data.getBooleanOr(INTERRUPTED_MEAL, false)) {
                data.remove(INTERRUPTED_MEAL);
                ResidentialMeals.resumeInterruptedMeal(level, soldier);
            }
            return false;
        }
        if (previous == null || !previous.incursion().equals(incursion)) {
            if (ResidentialMeals.mealInProgress(level, soldier)) data.putBoolean(INTERRUPTED_MEAL, true);
            ResidentialMeals.pause(soldier);
            VillagerResidenceEvents.interruptFragmentDelivery(level, soldier);
            if (soldier.isSleeping()) soldier.stopSleeping();
            Military.clearTask(soldier, station);
            VillagerResidenceEvents.finishMilitaryRest(soldier);
            ResidentialLadderRoute.cancelCommute(soldier);
            var bounds = Military.areaBounds(station.pos).minmax(incursion.home().bounds().inflate(2));
            previous = new Response(incursion, new MilitaryArea(bounds));
            RESPONSES.put(soldier, previous);
        }
        Military.combat(level, station, soldier, incursion.attacker(), previous.routeArea(), true);
        return true;
    }

    static boolean active(Villager soldier) { return RESPONSES.containsKey(soldier); }

    static Vec3 limit(Villager soldier, Vec3 movement) {
        var response = RESPONSES.get(soldier);
        return response == null ? movement : response.routeArea().limit(soldier, movement);
    }

    static boolean authorizes(ServerLevel level, EmploymentData.Station station, Villager soldier, LivingEntity target) {
        var response = RESPONSES.get(soldier);
        return response != null && response.incursion().attacker() == target && eligible(level, station, soldier, response.incursion());
    }

    static LivingEntity target(Villager soldier) {
        var response = RESPONSES.get(soldier);
        return response == null ? null : response.incursion().attacker();
    }

    static void remove(Villager soldier) { RESPONSES.remove(soldier); }

    static void release(Villager soldier) {
        remove(soldier);
        soldier.getPersistentData().remove(INTERRUPTED_MEAL);
    }

    static void unload(ServerLevel level) {
        SURVEYS.remove(level);
        RESPONSES.keySet().removeIf(soldier -> soldier.level() == level);
    }
}
