package br.com.kraftcity.aquarium;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.ResidentialLadderRoute;
import br.com.kraftcity.employment.ResidentWaterEscape;
import br.com.kraftcity.employment.WorkBlock;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkplaceVisits;
import br.com.kraftcity.industry.IndustrialRules;
import br.com.kraftcity.industry.IndustrialWork;
import br.com.kraftcity.industry.ProfessionalReturn;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.ResidentialMeals;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class AquaristWork {
    public static final int MAX_ANIMALS = 15;
    public static final int KELP = 15;

    public static boolean feedItem(ItemStack stack) {
        return stack.is(Items.KELP) || stack.is(Items.PUFFERFISH);
    }
    public static final int PHASE_TICKS = 3000;
    public static final int BREED_INTERVAL = 6000;
    public static final int MAX_QUEUE = 64;
    private static final int XP_UNITS_PER_TICK = 315;
    private static final int SHIFT_TICKS = 13000;
    private static final int XP_PER_LEVEL = 5 * SHIFT_TICKS * XP_UNITS_PER_TICK;
    private static final int MEAL_CHECK_INTERVAL = 100;
    private static final int MEAL_EXIT_TICKS = 600;
    private static final WeakHashMap<Villager, Swim> SWIMMERS = new WeakHashMap<>();
    private static final Set<UUID> TRANSACTIONS = new HashSet<>();

    private static final class Swim {
        final UUID post;
        final ArrayDeque<Vec3> route = new ArrayDeque<>();
        AquariumWater.Tank tank;
        BlockPos bank;
        Vec3 desired;
        long scanAt;
        long pathAt;
        long actionAt;
        long bankSearchAt;
        long mealCheckAt;
        long mealBreakUntil;
        long lastCare = Long.MIN_VALUE;
        int nextBank;
        boolean scannedForShore;
        boolean surface;
        boolean moving;
        boolean floating;

        Swim(UUID post) {
            this.post = post;
        }
    }

    public static int capacity(int level) {
        return switch (level) {
            case 1 -> 3;
            case 2 -> 5;
            case 3 -> 7;
            case 4 -> 9;
            default -> level >= 5 ? MAX_ANIMALS : 0;
        };
    }

    public static int experienceGoal(int level) {
        return Math.max(0, Math.min(5, level)) * XP_PER_LEVEL;
    }

    public static String experienceText(int rank, long experience) {
        long work = Math.max(0, experience - experienceGoal(rank - 1)) / XP_UNITS_PER_TICK;
        return "Cuidado " + Math.min(100, work * 100 / (5 * SHIFT_TICKS)) + "%";
    }

    public static String experienceRequirement(int rank, long experience) {
        long total = Math.max(0, experience - experienceGoal(rank - 1));
        long hundredths = Math.min(XP_PER_LEVEL, total) * 100 / (SHIFT_TICKS * XP_UNITS_PER_TICK);
        double days = hundredths / 100.0;
        return String.format(java.util.Locale.forLanguageTag("pt-BR"), "Cuidado: %.2f/5 dias equivalentes", days);
    }

    public static AABB bounds(BlockPos post) {
        return new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(post.offset(-1, 1, -1)), net.minecraft.world.phys.Vec3.atLowerCornerOf(post.offset(2, 4, 2)));
    }

    static CompoundTag state(EmploymentData.Station station) {
        if (!station.industry.contains("aquarium")) station.industry.put("aquarium", new CompoundTag());
        return station.industry.getCompoundOrEmpty("aquarium");
    }

    public static String status(EmploymentData.Station station) {
        return station.industry.getCompoundOrEmpty("aquarium").getStringOr("status", "");
    }

    static void status(EmploymentData.Station station, String message) {
        var data = state(station);
        if (message.equals(data.getStringOr("status", ""))) return;
        data.putString("status", message);
        station.setChanged();
    }

    static boolean current(ServerLevel level, EmploymentData.Station post, Villager worker) {
        return worker.isAlive() && post.at(level, post.pos) && post.profession == Profession.AQUARIST
                && worker.getUUID().equals(post.worker) && level.getEntity(post.worker) == worker
                && level.hasChunkAt(post.pos) && level.getBlockEntity(post.pos) instanceof WorkBlockEntity block
                && post.id.equals(block.identity());
    }

    public static boolean tick(ServerLevel level, EmploymentData.Station station, Villager worker) {
        if (!current(level, station, worker)
                || !IndustrialWork.ownsNavigation(worker) || WorkplaceVisits.leaving(worker)
                || worker.isPassenger() || worker.isNoAi()) {
            if (SWIMMERS.containsKey(worker)) pause(worker);
            status(station, "Pausa residencial ou fora do expediente.");
            return false;
        }
        long now = level.getGameTime();
        var swim = SWIMMERS.get(worker);
        if (swim == null || !station.id.equals(swim.post)) {
            swim = new Swim(station.id);
            SWIMMERS.put(worker, swim);
        }
        if (mealBreak(level, worker, swim, now)) {
            stopSteering(worker, swim);
            status(station, "Saindo da água para a refeição.");
            return false;
        }
        var at = worker.blockPosition();
        boolean feetInWater = AquariumWater.inWater(level, worker.position());
        boolean needsShore = !feetInWater || Math.abs(at.getX() - station.pos.getX()) > 1
                || Math.abs(at.getZ() - station.pos.getZ()) > 1;
        if (now >= swim.scanAt || needsShore && !swim.scannedForShore) {
            swim.tank = AquariumWater.scan(level, worker, station.pos, needsShore);
            swim.scannedForShore = needsShore;
            swim.scanAt = now + (needsShore ? 60 : 20);
        }
        if (swim.tank == null || swim.tank.surfaces().isEmpty()) {
            boolean water = swim.tank != null;
            stopSteering(worker, swim);
            status(station, water ? "Superfície aquática inacessível até 25 blocos." : "Falta água acessível na área 3×3×3.");
            return false;
        }
        var data = state(station);
        boolean surface = data.getBooleanOr("surface", false);
        Vec3 destination = surface ? nearbySurface(swim.tank, worker) : swim.tank.bottom();
        if (destination != null && worker.position().distanceToSqr(destination) <= .018
                && AquariumWater.inWater(level, destination) && AquariumWater.clear(level, worker, destination)
                && (surface || worker.isEyeInFluid(FluidTags.WATER))) {
            swim.route.clear();
            Vec3 target = surface ? destination.add(0, AquariumWater.FLOAT_AMPLITUDE * Math.sin(now * .12), 0)
                    : destination;
            steer(level, station, worker, swim, target, false, surface);
            ProfessionalReturn.complete(worker);
            if (swim.lastCare != now) {
                swim.lastCare = now;
                advanceCare(level, station, worker);
            }
            if (!surface && worker.tickCount % 16 == 0) bubbles(level, worker);
            if (now >= swim.actionAt) {
                swim.actionAt = now + 20;
                maintain(level, station, worker);
            }
            return true;
        }
        // Start the next swim segment on the same tick as a completed entry.
        // Yielding navigation at the rim would let the normal water rescue turn the worker back.
        boolean finishedSegment = !swim.route.isEmpty() && discardReachedWaypoints(worker, swim);
        if (now >= swim.pathAt || swim.surface != surface || finishedSegment) {
            swim.route.clear();
            swim.route.addAll(swim.tank.route(level, worker, surface));
            swim.surface = surface;
            swim.pathAt = now + 10;
            discardReachedWaypoints(worker, swim);
        }
        var waypoint = swim.route.peekFirst();
        if (waypoint != null && AquariumWater.passage(level, worker, worker.position(), waypoint, feetInWater)) {
            steer(level, station, worker, swim, waypoint, true, false);
            status(station, surface ? "Subindo à superfície." : "Nadando até o posto.");
            return true;
        }
        stopSteering(worker, swim);
        if (!feetInWater) {
            return walkToWater(level, station, worker, swim, now);
        } else {
            status(station, "Aguardando passagem aquática livre.");
        }
        return false;
    }

    private static boolean discardReachedWaypoints(Villager worker, Swim swim) {
        while (!swim.route.isEmpty() && worker.position().distanceToSqr(swim.route.peekFirst()) <= .016)
            swim.route.removeFirst();
        return swim.route.isEmpty();
    }

    private static boolean mealBreak(ServerLevel level, Villager worker, Swim swim, long now) {
        boolean inWater = worker.isInWater();
        if (now < swim.mealBreakUntil) {
            if (!inWater && !ResidentWaterEscape.active(worker)) {
                // Let residential navigation make a fresh search from the dry bank.
                swim.mealBreakUntil = Math.min(swim.mealBreakUntil, now + MEAL_CHECK_INTERVAL);
            }
            return true;
        }
        if (!inWater || now < swim.mealCheckAt) return false;
        swim.mealCheckAt = now + MEAL_CHECK_INTERVAL;
        if (!ResidentialMeals.hasMealToApproach(level, worker)) return false;
        swim.mealBreakUntil = now + MEAL_EXIT_TICKS;
        swim.mealCheckAt = swim.mealBreakUntil + MEAL_CHECK_INTERVAL;
        swim.route.clear();
        swim.pathAt = now;
        return true;
    }

    private static Vec3 nearbySurface(AquariumWater.Tank tank, Villager worker) {
        return tank.surfaces().values().stream().filter(point -> point.distanceToSqr(worker.position()) <= .018)
                .findFirst().orElse(null);
    }

    private static boolean walkToWater(ServerLevel level, EmploymentData.Station station, Villager worker, Swim swim, long now) {
        var navigation = worker.getNavigation();
        if (swim.bank != null && (ResidentialLadderRoute.tick(level, worker, Employment.WORK_SPEED)
                || swim.bank.equals(navigation.getTargetPos()) && !navigation.isDone())) return true;
        if (now < swim.bankSearchAt) return false;
        swim.bankSearchAt = now + 20;
        swim.bank = null;
        var banks = swim.tank.banks(level, worker).stream().distinct()
                .sorted(Comparator.comparingDouble(pos -> pos.distToCenterSqr(worker.position()))).toList();
        for (int attempt = 0; attempt < Math.min(12, banks.size()); attempt++) {
            var bank = banks.get(swim.nextBank % banks.size());
            swim.nextBank = (swim.nextBank + 1) % banks.size();
            if (!ResidentialLadderRoute.leaveForWorkViaGround(level, worker, bank, Employment.WORK_SPEED)) {
                var path = navigation.createPath(bank, 0);
                if (path == null || !path.canReach() || !navigation.moveTo(path, Employment.WORK_SPEED)) continue;
            }
            swim.bank = bank;
            status(station, "Caminhando até a entrada do aquário.");
            return true;
        }
        status(station, banks.isEmpty() ? "Água válida, mas sem margem livre para entrar."
                : "Sem caminho por terra até a entrada do aquário.");
        return false;
    }

    private static void steer(ServerLevel level, EmploymentData.Station station, Villager worker,
                              Swim swim, Vec3 target, boolean moving, boolean floating) {
        worker.getNavigation().stop();
        worker.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        swim.bank = null;
        worker.setSwimming(moving);
        swim.moving = moving;
        swim.floating = floating;
        swim.desired = target;
        if (!moving && !floating) {
            float yaw = level.getBlockState(station.pos).getValue(WorkBlock.FACING).toYRot();
            worker.setYRot(yaw);
            worker.setYHeadRot(yaw);
            worker.yBodyRot = yaw;
            worker.setXRot(0);
        } else if (worker.position().distanceToSqr(target) > .04) {
            var direction = target.subtract(worker.position());
            if (direction.horizontalDistanceSqr() > .01) {
                float yaw = (float)Math.toDegrees(Math.atan2(-direction.x, direction.z));
                worker.setYRot(yaw);
                worker.setYHeadRot(yaw);
                worker.yBodyRot = yaw;
            }
        }
        if (worker.isEyeInFluid(FluidTags.WATER)) worker.setAirSupply(worker.getMaxAirSupply());
    }

    private static void stopSteering(Villager worker, Swim swim) {
        if (swim.desired != null) worker.setSwimming(false);
        swim.desired = null;
    }

    private static void pause(Villager worker) {
        var swim = SWIMMERS.remove(worker);
        if (swim != null) stopSteering(worker, swim);
    }

    public static boolean swimming(Villager worker) {
        var swim = SWIMMERS.get(worker);
        return swim != null && swim.desired != null && swim.moving;
    }

    public static boolean floating(Villager worker) {
        var swim = SWIMMERS.get(worker);
        return swim != null && swim.desired != null && swim.floating;
    }

    public static boolean travel(Villager worker) {
        if (!(worker.level() instanceof ServerLevel level)) return false;
        var swim = SWIMMERS.get(worker);
        if (swim == null || swim.desired == null) return false;
        if (!IndustrialWork.ownsNavigation(worker)) {
            pause(worker);
            return false;
        }
        Vec3 motion = swim.desired.subtract(worker.position());
        if (motion.lengthSqr() > .16 * .16) motion = motion.normalize().scale(.16);
        // A body touching the water at the rim still needs to cross above that rim before sinking.
        boolean feetInWater = AquariumWater.inWater(level, worker.position());
        if (AquariumWater.passage(level, worker, worker.position(), worker.position().add(motion), feetInWater)) {
            worker.move(MoverType.SELF, motion);
        }
        worker.setDeltaMovement(Vec3.ZERO);
        worker.setSwimming(swim.moving);
        return true;
    }

    private static void bubbles(ServerLevel level, Villager worker) {
        var face = worker.getEyePosition().add(worker.getLookAngle().scale(.30)).add(0, -.12, 0);
        level.sendParticles(ParticleTypes.BUBBLE, face.x, face.y, face.z, 2, .035, .025, .035, .012);
    }

    static void advanceCare(ServerLevel level, EmploymentData.Station station, Villager worker) {
        var data = state(station);
        int elapsed = data.getIntOr("phase_elapsed", 0) + 1;
        if (elapsed >= PHASE_TICKS) {
            data.putBoolean("surface", !data.getBooleanOr("surface", false));
            elapsed = 0;
        }
        data.putInt("phase_elapsed", elapsed);
        station.setChanged();
        var workforce = WorkforceData.get(level);
        var profession = Profession.AQUARIST.id();
        var old = workforce.progress(worker.getUUID(), profession);
        int rank = Math.max(1, old.level());
        int animals = Math.min(capacity(rank), AquariumAnimals.caredFor(level, station));
        if (animals == 0) return;
        long earned = animals * (XP_UNITS_PER_TICK / capacity(rank));
        if(rank==IndustrialRules.MAX_LEVEL)earned=Math.min(earned,experienceGoal(rank)-old.xp());
        if(earned>0)workforce.awardExperience(worker.getUUID(),Profession.AQUARIST,earned);
    }

    public static int pending(EmploymentData.Station post, AquaticSpecies species) {
        return Math.max(0, Math.min(MAX_QUEUE, state(post).getCompoundOrEmpty("breeding").getIntOr(species.key, 0)));
    }

    public static boolean canQueue(ServerLevel level, EmploymentData.Station post, AquaticSpecies species) {
        return post.worker != null && breedingParents(level, post, species, false).size() >= 2;
    }

    public static boolean adjustQueue(ServerLevel level, EmploymentData.Station post, AquaticSpecies species, int change) {
        if (!post.at(level, post.pos) || post.profession != Profession.AQUARIST || !canQueue(level, post, species)
                || !Employment.valid(level, post.worker)) return false;
        setPending(post, species, Math.max(0, Math.min(MAX_QUEUE, pending(post, species) + change)));
        return true;
    }

    private static void setPending(EmploymentData.Station post, AquaticSpecies species, int count) {
        var data = state(post);
        var queue = data.getCompoundOrEmpty("breeding");
        queue.putInt(species.key, count);
        data.put("breeding", queue);
        post.setChanged();
    }

    static void maintain(ServerLevel level, EmploymentData.Station post, Villager worker) {
        if (!current(level, post, worker) || !TRANSACTIONS.add(post.id)) return;
        try {
            AquariumStock.prepare(level, post);
            if (AquariumStock.stock(level, post)) return;
            status(post, breed(level, post, worker));
        } finally {
            TRANSACTIONS.remove(post.id);
        }
    }

    private static boolean permitted(ServerLevel level, EmploymentData.Station post, Villager worker, Vec3 point, String action) {
        return IndustrialWork.allowed(level, post, worker, BlockPos.containing(point), null, action)
                && current(level, post, worker) && IndustrialWork.ownsNavigation(worker)
                && AquariumWater.wet(level, BlockPos.containing(point));
    }

    private static String breed(ServerLevel level, EmploymentData.Station post, Villager worker) {
        var data = state(post);
        var next = data.getCompoundOrEmpty("next_birth");
        var list = AquaticSpecies.values();
        int cursor = Math.floorMod(data.getIntOr("breeding_cursor", 0), list.length);
        String status = data.getBooleanOr("surface", false) ? "Cuidando na superfície." : "Cuidando no fundo do aquário.";
        for (int offset = 0; offset < list.length; offset++) {
            var species = list[(cursor + offset) % list.length];
            int count = pending(post, species);
            if (count == 0) continue;
            var parents = breedingParents(level, post, species, true);
            if (parents.size() < 2 || level.getGameTime() < next.getLongOr(species.key, 0L)) {
                status = "Fila de " + species.label + " aguardando reprodutores.";
                continue;
            }
            var feed = post.getItem(KELP);
            var food = species == AquaticSpecies.NAUTILUS ? Items.PUFFERFISH : Items.KELP;
            int required = species == AquaticSpecies.NAUTILUS ? 2 : 1;
            if (!feed.is(food) || feed.getCount() < required) {
                status = species == AquaticSpecies.NAUTILUS ? "Reprodução de náutilos aguarda dois baiacus." : "Reprodução aguarda alga marinha.";
                continue;
            }
            Mob first = parents.get(0), second = parents.get(1);
            var child = species.offspring(level, first, second);
            if (child == null) continue;
            var point = AquariumWater.birthSite(level, child, post.pos, first.blockPosition());
            if (point == null) {
                status = "Aguardando espaço aquático para reprodução.";
                continue;
            }
            if (!permitted(level, post, worker, point, "aquarium_breed")) continue;
            child.setPos(point);
            AquariumAnimals.protectNewborn(post, child, level.getGameTime());
            if (!level.addFreshEntity(child)) continue;
            if (!current(level, post, worker) || post.getItem(KELP) != feed || !feed.is(food) || feed.getCount() < required
                    || pending(post, species) != count || !parentsValid(level, post, species, first, second)) {
                child.discard();
                continue;
            }
            post.removeItem(KELP, required);
            setPending(post, species, count - 1);
            next.putLong(species.key, level.getGameTime() + BREED_INTERVAL);
            data.put("next_birth", next);
            data.putInt("breeding_cursor", species.ordinal() + 1);
            if (first instanceof AgeableMob parent) parent.setAge(BREED_INTERVAL);
            if (second instanceof AgeableMob parent) parent.setAge(BREED_INTERVAL);
            post.setChanged();
            return species.label + " nasceu.";
        }
        return status;
    }

    private static java.util.List<Mob> breedingParents(ServerLevel level, EmploymentData.Station post, AquaticSpecies species, boolean ready) {
        var adults = AquariumAnimals.adults(level, post, species, ready);
        if (species != AquaticSpecies.NAUTILUS) return adults;
        var owners = new java.util.HashMap<UUID, Mob>();
        for (var adult : adults) {
            if (!(adult instanceof net.minecraft.world.entity.animal.nautilus.Nautilus nautilus)
                    || !nautilus.isTame() || nautilus.getOwnerReference() == null) continue;
            var mate = owners.putIfAbsent(nautilus.getOwnerReference().getUUID(), adult);
            if (mate != null) return java.util.List.of(mate, adult);
        }
        return java.util.List.of();
    }

    private static boolean parentsValid(ServerLevel level, EmploymentData.Station post, AquaticSpecies species, Mob first, Mob second) {
        var parents = AquariumAnimals.adults(level, post, species, true);
        return parents.contains(first) && parents.contains(second);
    }

    public static void release(ServerLevel level, EmploymentData.Station post) {
        var world = level.getServer().getLevel(post.dimension);
        if (world != null) {
            AquariumAnimals.releaseAll(world, post);
            if (world.getEntity(post.worker) instanceof Villager worker) pause(worker);
        }
        post.industry.remove("aquarium");
        post.setChanged();
    }

    private AquaristWork() {}
}
