package br.com.kraftcity.military;

import br.com.kraftcity.builder.BuilderData;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.industry.IndustrialWork;
import br.com.kraftcity.employment.ResidentialLadderRoute;
import br.com.kraftcity.workforce.WorkerRecord;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.ResidentialMeals;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Shares one survey per level across soldiers, including those off duty. */
final class ResidentialDefense {
    private static final long SCAN_INTERVAL = 5;
    private static final String INTERRUPTED_MEAL = "KCResidentialDefenseMeal";
    private static final Map<ServerLevel, Survey> SURVEYS = new WeakHashMap<>();
    private static final Map<Villager, Response> RESPONSES = new WeakHashMap<>();

    private record Site(ResidenceData.Home home, EmploymentData.Station work, BuilderData.Job construction, AABB bounds) {
        boolean valid(ServerLevel level) {
            if (home != null) return available(level, home);
            if (work != null) return workplaceAvailable(level, work);
            return constructionBounds(BuilderData.get(level), construction) != null;
        }
    }

    private record Incursion(Site site, Mob attacker) {}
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
            if (available(level, home)) scan(level, new Site(home, null, null, home.bounds()), incursions);
        }
        for (var work : EmploymentData.get(level).stations()) {
            if (!workplaceAvailable(level, work)) continue;
            var bounds = work.sector == Profession.Sector.INDUSTRIAL
                    ? IndustrialWork.area(level, work)
                    : AABB.unitCubeFromLowerCorner(Vec3.atLowerCornerOf(work.pos)).inflate(1, 2, 1);
            var protectedAreas = new LinkedHashSet<AABB>();
            protectedAreas.add(bounds);
            for (var worker : work.workers()) {
                WorkforceData.get(level).worker(worker).flatMap(WorkerRecord::area)
                    .filter(region -> region.dimension().equals(level.dimension()))
                    .map(region -> new AABB(Vec3.atLowerCornerOf(region.min()), Vec3.atLowerCornerOf(region.max().offset(1,1,1))))
                    .filter(region -> !region.equals(bounds)).ifPresent(protectedAreas::add);
            }
            for (var region : protectedAreas) scan(level, new Site(null, work, null, region), incursions);
        }
        var construction = BuilderData.get(level);
        for (var job : construction.jobs.values()) {
            if (!job.dimension.equals(level.dimension())) continue;
            var bounds = constructionBounds(construction, job);
            if (bounds != null) scan(level, new Site(null, null, job, bounds), incursions);
        }
        SURVEYS.put(level, new Survey(level.getGameTime() + SCAN_INTERVAL, incursions));
        return incursions;
    }

    private static AABB constructionBounds(BuilderData data, BuilderData.Job job) {
        if (job.cancelled || job.paused || job.workers.isEmpty()) return null;
        var paper = data.papers.get(job.paper);
        var blueprint = paper == null ? null : data.library.get(paper.schema);
        if (blueprint == null || job.done.cardinality() >= blueprint.cells.size()) return null;
        return new AABB(Vec3.atLowerCornerOf(job.origin),
                Vec3.atLowerCornerOf(job.origin.offset(blueprint.transformedSize(job.rotation))));
    }

    private static boolean workplaceAvailable(ServerLevel level, EmploymentData.Station work) {
        return work.active && work.profession != null && work.sector != Profession.Sector.MILITARY
                && !work.workers().isEmpty()
                && work.dimension.equals(level.dimension()) && level.hasChunkAt(work.pos)
                && level.getBlockEntity(work.pos) instanceof WorkBlockEntity block && work.id.equals(block.identity());
    }

    private static void scan(ServerLevel level, Site site, List<Incursion> incursions) {
        for (var mob : level.getEntitiesOfClass(Mob.class, site.bounds(),
                candidate -> candidate.isAlive() && site.bounds().contains(candidate.position())
                    && (MilitaryHostility.automaticallyHostile(candidate) || MilitaryHostility.creeper(candidate))))
            incursions.add(new Incursion(site, mob));
    }

    static Incursion find(ServerLevel level, EmploymentData.Station station, Villager soldier) {
        if (soldier.isNoAi() || soldier.isPassenger() && MilitaryMount.ridden(soldier) == null || !soldier.isAlive()) return null;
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
        var site = incursion.site();
        var attacker = incursion.attacker();
        var area = Military.areaBounds(station.pos);
        return station.dimension.equals(level.dimension()) && site.valid(level)
            && site.bounds().contains(attacker.position())
            && (site.home() != null ? area.intersects(site.bounds()) : area.contains(attacker.position()))
            && Military.defenseAttacker(level, station, soldier, attacker);
    }

    static boolean tick(ServerLevel level, EmploymentData.Station station, Villager soldier) {
        var previous = RESPONSES.get(soldier);
        var incursion = find(level, station, soldier);
        var data = soldier.getPersistentData();
        if (incursion == null) {
            if (previous != null) {
                MilitaryCombatContinuation.defeated(level,soldier,previous.incursion().attacker());
                if (MilitaryCombatContinuation.waiting(level,soldier)) {
                    MilitaryCombatContinuation.hold(soldier);
                    return true;
                }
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
            var bounds = Military.areaBounds(station.pos).minmax(incursion.site().bounds().inflate(2));
            previous = new Response(incursion, new MilitaryArea(bounds));
            RESPONSES.put(soldier, previous);
        }
        var target = incursion.attacker();
        var area = previous.routeArea();
        if (MilitaryMount.ridden(soldier) != null
                && MilitaryMount.fight(level,station,soldier,target,area)) return true;
        if (ResidentialLadderRoute.tick(level, soldier, MilitaryArea.CHASE)) return true;
        if (Math.abs(soldier.getY() - target.getY()) >= 2 && soldier.getNavigation().isDone()
                && ResidentialLadderRoute.start(level, soldier, target.blockPosition(), MilitaryArea.CHASE)) return true;
        Military.combat(level, station, soldier, target, area, true);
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
