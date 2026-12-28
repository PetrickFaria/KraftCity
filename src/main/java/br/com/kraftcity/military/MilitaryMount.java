package br.com.kraftcity.military;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.ResidentialLadderRoute;
import br.com.residenciasaldeoes.ResidentialMeals;
import br.com.residenciasaldeoes.ResidentHunger;
import br.com.residenciasaldeoes.data.ResidenceData;
import br.com.residenciasaldeoes.mixin.MobGoalsAccessor;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** A linked horse and rider share the rider's health. Ordinary horse navigation moves both. */
public final class MilitaryMount {
    private static final String STATION = "KraftCityMountStation";
    private static final String HORSE = "horse";
    private static final String PENDING_HEALTH = "mount_pending_health";
    private static final Map<Horse, Long> NEXT_ROUTE = new WeakHashMap<>();
    private static final Map<Horse, Kick> KICKS = new WeakHashMap<>();
    private static final Map<Horse, Boolean> PREPARED = new WeakHashMap<>();
    private static final Map<Villager, DamageInTick> DAMAGE = new WeakHashMap<>();
    private static final Map<Villager, Boolean> REDIRECTING = new WeakHashMap<>();

    private record Kick(LivingEntity target, long impactAt) {}

    private record Hit(Entity source, Entity direct, Object type, Vec3 origin) {}
    private record DamageInTick(long tick, Map<Hit, Boolean> origins) {}

    private MilitaryMount() {}

    static boolean knight(EmploymentData.Station station) {
        return Military.military(station) && MilitaryRole.stored(station) == MilitaryRole.KNIGHT;
    }

    static Horse ridden(Villager rider) {
        return rider.getVehicle() instanceof Horse horse && bound(horse) ? horse : null;
    }

    static boolean bound(Entity entity) {
        return entity instanceof Horse && entity.getPersistentData().read(STATION, UUIDUtil.CODEC).isPresent();
    }

    private static EmploymentData.Station station(ServerLevel level, Horse horse) {
        return horse.getPersistentData().read(STATION, UUIDUtil.CODEC)
                .map(EmploymentData.get(level)::station)
                .filter(s -> knight(s) && s.active && s.worker != null && s.dimension.equals(level.dimension())
                        && s.military.read(HORSE, UUIDUtil.CODEC).filter(horse.getUUID()::equals).isPresent())
                .orElse(null);
    }

    private static Horse linked(ServerLevel level, EmploymentData.Station station) {
        return station.military.read(HORSE, UUIDUtil.CODEC).map(level::getEntity)
                .filter(entity -> entity instanceof Horse horse && MilitaryMount.station(level, horse) == station)
                .map(Horse.class::cast).orElse(null);
    }

    static void prepare(Horse horse) {
        if (PREPARED.putIfAbsent(horse, true) != null) return;
        var goals = ((MobGoalsAccessor) horse).kraftcity$goals();
        for (var goal : List.copyOf(goals.getAvailableGoals())) goals.removeGoal(goal.getGoal());
        horse.setPersistenceRequired();
    }

    static void joined(ServerLevel level, Horse horse) {
        if (!bound(horse)) return;
        if (station(level, horse) == null) {
            horse.discard();
            return;
        }
        prepare(horse);
    }

    public static boolean canHire(ServerLevel level, BlockPos post) {
        return landing(level, post, 4) != null;
    }

    private static BlockPos landing(ServerLevel level, BlockPos post, int radius) {
        var surface = post.above();
        for (int delta = 0; delta <= 9; delta++) {
            for (int distance = 1; distance <= radius; distance++) {
                for (var direction : Direction.Plane.HORIZONTAL) {
                    var feet = surface.below(delta).relative(direction, distance);
                    if (supported(level, feet)) return feet;
                }
            }
        }
        return null;
    }

    private static boolean supported(ServerLevel level, BlockPos feet) {
        if (!level.hasChunkAt(feet) || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                || !level.getFluidState(feet).isEmpty()) return false;
        var center = Vec3.atBottomCenterOf(feet);
        var space = new net.minecraft.world.phys.AABB(center.add(-.71,0,-.71), center.add(.71,2.6,.71));
        return level.noCollision(space);
    }

    private static Horse create(ServerLevel level, EmploymentData.Station station, Villager rider) {
        var feet = landing(level, station.pos, 4);
        if (feet == null) return null;
        var horse = EntityType.HORSE.create(level, EntitySpawnReason.MOB_SUMMONED);
        if (horse == null) return null;
        horse.setPos(Vec3.atBottomCenterOf(feet));
        horse.setOwner(rider);
        horse.setTamed(true);
        horse.setAge(0);
        horse.getPersistentData().store(STATION, UUIDUtil.CODEC, station.id);
        synchronize(horse, rider);
        station.military.store(HORSE, UUIDUtil.CODEC, horse.getUUID());
        if (!level.addFreshEntity(horse)) {
            station.military.remove(HORSE);
            return null;
        }
        prepare(horse);
        station.setChanged();
        return horse;
    }

    static void remove(ServerLevel level, EmploymentData.Station station) {
        var horse = linked(level, station);
        station.military.remove(HORSE);
        station.military.remove(PENDING_HEALTH);
        if (horse != null) horse.discard();
        station.setChanged();
    }

    static void stop(Villager rider) {
        var horse = ridden(rider);
        if (horse == null) return;
        horse.getNavigation().stop();
        NEXT_ROUTE.remove(horse);
        if (KICKS.remove(horse) != null) horse.clearStanding();
    }

    static void dismount(Villager rider) {
        if (ridden(rider) == null) return;
        stop(rider);
        rider.stopRiding();
    }

    static void died(ServerLevel level, Horse horse) {
        var station = station(level, horse);
        if (station == null) return;
        if (level.getEntity(station.worker) instanceof Villager rider && rider.isAlive()) {
            rider.kill(level);
        } else {
            station.military.putFloat(PENDING_HEALTH, 0);
            station.setChanged();
        }
    }

    static boolean beforeDuty(ServerLevel level, EmploymentData.Station station, Villager rider) {
        if (!knight(station)) return false;
        var horse = linked(level, station);
        if (station.military.contains(PENDING_HEALTH)) {
            float health = station.military.getFloatOr(PENDING_HEALTH, rider.getHealth());
            station.military.remove(PENDING_HEALTH);
            station.setChanged();
            if (health <= 0) {
                rider.kill(level);
                return true;
            }
            rider.setHealth(Math.min(rider.getMaxHealth(), health));
        }
        if (horse != null) synchronize(horse, rider);
        boolean rest = !Military.onDuty(level, station) || Military.recovering(station, rider)
                || ResidentialMeals.ownsNavigation(rider) || rider.isSleeping() || rider.isInWater()
                || Employment.fleeing(rider) || rider.getHealth() <= 0;
        if (!rest && ridden(rider) != null && ResidenceData.get(level).residentHunger(rider.getUUID()) < ResidentHunger.MEAL_THRESHOLD)
            rest = ResidentialMeals.hasMealToApproach(level, rider);
        if (rest) {
            dismount(rider);
            return false;
        }
        if (horse == null && !station.military.contains(HORSE) && rider.tickCount % 20 == 0) horse = create(level, station, rider);
        if (horse == null) return true;
        if (rider.getVehicle() == horse) return false;
        if (rider.distanceToSqr(horse) <= 4 && rider.hasLineOfSight(horse)) {
            rider.getNavigation().stop();
            rider.startRiding(horse, true, false);
        } else if (!ResidentialLadderRoute.tick(level, rider, MilitaryArea.WALK)
                && (rider.getNavigation().isDone() || rider.tickCount % 20 == 0)
                && !rider.getNavigation().moveTo(horse, MilitaryArea.WALK)) {
            ResidentialLadderRoute.leaveForMilitaryDuty(level, rider, horse.blockPosition(), MilitaryArea.WALK);
        }
        return true;
    }

    private static void synchronize(Horse horse, Villager rider) {
        var maximum = horse.getAttribute(Attributes.MAX_HEALTH);
        if (maximum != null && maximum.getBaseValue() != rider.getMaxHealth()) maximum.setBaseValue(rider.getMaxHealth());
        if (horse.getHealth() != rider.getHealth()) horse.setHealth(rider.getHealth());
    }

    static boolean move(ServerLevel level, Horse horse, MilitaryArea area, Vec3 goal, double speed, Predicate<Vec3> allowed) {
        if (!area.contains(goal) || !allowed.test(goal)) return false;
        var feet = BlockPos.containing(goal);
        var nav = horse.getNavigation();
        var current = nav.getPath();
        if (current != null && !current.isDone() && current.getTarget().equals(feet)) return true;
        if (!level.hasChunkAt(feet) || level.getGameTime() < NEXT_ROUTE.getOrDefault(horse, Long.MIN_VALUE)) return false;
        var path = nav.createPath(feet, 0);
        if (path != null && path.canReach() && area.permits(path) && safeNodes(level, horse, path, allowed)
                && nav.moveTo(path,speed)) return true;
        return false;
    }

    private static boolean safeNodes(ServerLevel level, Horse horse, Path path, Predicate<Vec3> allowed) {
        for (int index = path.getNextNodeIndex(); index < path.getNodeCount(); index++) {
            var feet = path.getNode(index).asBlockPos();
            var point = Vec3.atBottomCenterOf(feet);
            if (!allowed.test(point) || !level.hasChunkAt(feet) || !level.getFluidState(feet).isEmpty()
                    || !level.noCollision(horse, horse.getBoundingBox().move(point.subtract(horse.position())))) return false;
        }
        return true;
    }

    static double weaponReach(boolean armed) { return armed ? 3.8 : 2.2; }

    static boolean canApproach(Horse horse, MilitaryArea area, LivingEntity target) {
        var level = (ServerLevel) horse.level();
        if (!area.contains(target.position()) || !level.hasChunkAt(target.blockPosition())) return false;
        var path = horse.getNavigation().createPath(target.blockPosition(),1);
        return path != null && path.canReach() && area.permits(path);
    }

    static void patrol(ServerLevel level, EmploymentData.Station station, Villager rider, Horse horse, MilitaryArea area) {
        if (KICKS.remove(horse) != null) horse.clearStanding();
        if (horse.isStanding() || !horse.getNavigation().isDone()) return;
        long now = level.getGameTime();
        if (now < NEXT_ROUTE.getOrDefault(horse, Long.MIN_VALUE)) return;
        var mode = Military.mode(station);
        if (mode == Military.Mode.FOLLOW) {
            var player = Military.linkedPlayer(level, station);
            if (player != null && horse.distanceToSqr(player) > 49)
                move(level, horse, area, area.nearest(player.position()), .85, point -> true);
        } else if (mode == Military.Mode.GUARD) {
            var positions = new ArrayList<BlockPos>();
            for (var direction : Direction.Plane.HORIZONTAL) {
                for (int y = 0; y <= 9; y++) {
                    var feet = station.pos.atY(horse.getBlockY()-y).relative(direction, 2);
                    if (supported(level, feet)) positions.add(feet);
                }
            }
            positions.sort(Comparator.comparingDouble(feet -> feet.distSqr(station.pos)));
            for (var feet : positions) {
                var point = Vec3.atBottomCenterOf(feet);
                if (horse.distanceToSqr(point) < 1 || move(level, horse, area, point, .8, position -> true)) break;
            }
        } else {
            for (int attempt=0; attempt<6; attempt++) {
                var point = horse.blockPosition().offset(horse.getRandom().nextInt(19)-9, horse.getRandom().nextInt(3)-1,
                        horse.getRandom().nextInt(19)-9);
                if (move(level, horse, area, area.nearest(Vec3.atBottomCenterOf(point)), .8, position -> true)) break;
            }
        }
        NEXT_ROUTE.put(horse, now + 25);
    }

    static boolean attack(ServerLevel level, EmploymentData.Station station, Villager rider, LivingEntity target,
                       MilitaryArea area) {
        var horse = ridden(rider);
        if (horse == null) return false;
        var lance = rider.getMainHandItem();
        boolean armed = lance.is(ItemTags.SPEARS);
        long now = level.getGameTime();
        var kick = KICKS.get(horse);
        if (kick != null) {
            if (armed || kick.target() != target) {
                KICKS.remove(horse);
                horse.clearStanding();
            } else {
                if (now >= kick.impactAt()) {
                    KICKS.remove(horse);
                    if (horse.distanceToSqr(target) <= 7.29 && horse.hasLineOfSight(target)
                            && rider.hasLineOfSight(target) && Military.authorized(level, station, rider, target))
                        target.hurtServer(level, level.damageSources().mobAttack(rider), 3.0F);
                }
                return true;
            }
        }
        if (horse.isStanding()) return true;
        double reach = weaponReach(armed);
        double distance = horse.distanceToSqr(target);
        horse.getLookControl().setLookAt(target);
        if (distance > reach * reach || !rider.hasLineOfSight(target) || !horse.hasLineOfSight(target)) {
            if (level.getGameTime() >= NEXT_ROUTE.getOrDefault(horse, Long.MIN_VALUE)) {
                var approaches = new ArrayList<BlockPos>();
                for (var direction : Direction.Plane.HORIZONTAL)
                    approaches.add(target.blockPosition().relative(direction, armed ? 3 : 2));
                approaches.sort(Comparator.comparingDouble(cell -> cell.distToCenterSqr(horse.position())));
                for (var cell : approaches) {
                    if (move(level,horse,area,Vec3.atBottomCenterOf(cell),1.0, point -> true)) {
                        NEXT_ROUTE.put(horse, level.getGameTime()+12);
                        return true;
                    }
                }
                NEXT_ROUTE.put(horse, level.getGameTime()+12);
                return false;
            }
            return !horse.getNavigation().isDone();

        }
        horse.getNavigation().stop();
        if (now < station.military.getLongOr("attackAt", 0L)) return true;
        if (armed) {
            MilitaryStrike.swing(level, rider);
            if (rider.doHurtTarget(level, target)) lance.hurtAndBreak(1, rider, EquipmentSlot.MAINHAND);
        } else {
            var step = target.position().subtract(horse.position());
            float facing = (float) Math.toDegrees(Math.atan2(step.z,step.x)) - 90;
            horse.setYRot(facing);
            horse.setYBodyRot(facing);
            horse.getLookControl().setLookAt(target);
            horse.setStanding(HorseStrike.DURATION);
            KICKS.put(horse, new Kick(target, now + HorseStrike.IMPACT));
            level.broadcastEntityEvent(horse, HorseStrike.START);
        }
        station.military.putLong("attackAt", now+26);
        station.setChanged();
        return true;
    }

    static boolean incoming(ServerLevel level, LivingEntity target, DamageSource source, float amount) {
        if (amount <= 0) return false;
        if (target instanceof Horse horse && bound(horse)) {
            var station = station(level, horse);
            if (station == null) return false;
            if (level.getEntity(station.worker) instanceof Villager rider && rider.isAlive()) {
                if (!duplicate(level,rider,source,true)) {
                    REDIRECTING.put(rider,true);
                    try {
                        rider.hurtServer(level,source,amount);
                    } finally {
                        REDIRECTING.remove(rider);
                    }
                    if (horse.isAlive()) synchronize(horse,rider);
                }
            } else {
                float health = Math.max(0, horse.getHealth()-amount);
                station.military.putFloat(PENDING_HEALTH,health);
                horse.setHealth(Math.max(.001F,health));
                station.setChanged();
            }
            return true;
        }
        return target instanceof Villager rider && knight(Military.station(rider)) && !REDIRECTING.containsKey(rider)
                && duplicate(level,rider,source,false);
    }

    private static boolean duplicate(ServerLevel level, Villager rider, DamageSource source, boolean horse) {
        var damage = DAMAGE.get(rider);
        if (damage == null || damage.tick() != level.getGameTime()) {
            damage = new DamageInTick(level.getGameTime(), new HashMap<>());
            DAMAGE.put(rider,damage);
        }
        var key = new Hit(source.getEntity(),source.getDirectEntity(),source.typeHolder(),source.getSourcePosition());
        var previous = damage.origins().putIfAbsent(key,horse);
        return previous != null && previous != horse;
    }

    static boolean heal(ServerLevel level, Horse horse, float amount) {
        var station = station(level, horse);
        if (station == null) return false;
        if (level.getEntity(station.worker) instanceof Villager rider && rider.isAlive()) {
            rider.heal(amount);
            synchronize(horse,rider);
        } else if (station.military.getFloatOr(PENDING_HEALTH, horse.getHealth()) > 0) {
            float health = Math.min(horse.getMaxHealth(), horse.getHealth()+amount);
            station.military.putFloat(PENDING_HEALTH,health);
            horse.setHealth(health);
            station.setChanged();
        }
        return true;
    }
}
