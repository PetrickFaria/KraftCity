package br.com.kraftcity.aquarium;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.workforce.WorkforceData;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.squid.Squid;
import net.minecraft.world.entity.animal.Bucketable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;

public final class AquariumAnimals {
    static final int RANGE = 25;
    private static final String POST = "KraftCityAquariumPost";
    private static final String SLOT = "KraftCityAquariumSlot";
    private static final String NURSERY = "KraftCityAquariumBirthPost";
    private static final String NURSERY_UNTIL = "KraftCityAquariumBirthUntil";

    private static CompoundTag slots(EmploymentData.Station station) {
        return AquaristWork.state(station).getCompoundOrEmpty("links");
    }

    static CompoundTag link(EmploymentData.Station station, int slot) {
        return slots(station).getCompoundOrEmpty(Integer.toString(slot));
    }

    static void bind(EmploymentData.Station station, int slot, AquaticSpecies species, Mob animal, ItemStack receipt) {
        var entries = slots(station);
        var link = new CompoundTag();
        link.store("animal", net.minecraft.core.UUIDUtil.CODEC, animal.getUUID());
        link.putInt("species", species==null?-1:species.ordinal());
        if(species==null) link.put("receipt",br.com.kraftcity.persistence.ItemStackNbt.write(receipt));
        entries.put(Integer.toString(slot), link);
        AquaristWork.state(station).put("links", entries);
        animal.getPersistentData().store(POST, net.minecraft.core.UUIDUtil.CODEC, station.id);
        animal.getPersistentData().putInt(SLOT, slot);
        station.setChanged();
    }

    static void protectNewborn(EmploymentData.Station station, Mob child, long now) {
        child.setPersistenceRequired();
        child.getPersistentData().store(NURSERY, net.minecraft.core.UUIDUtil.CODEC, station.id);
        child.getPersistentData().putLong(NURSERY_UNTIL, now + 200);
    }

    static void clearTags(CompoundTag tag) {
        tag.remove(POST);
        tag.remove(SLOT);
        tag.remove(NURSERY);
        tag.remove(NURSERY_UNTIL);
    }

    private static EmploymentData.Station owner(ServerLevel level, Entity animal) {
        if (!(animal instanceof Bucketable || animal instanceof Squid || animal instanceof net.minecraft.world.entity.animal.nautilus.Nautilus)) return null;
        var data = animal.getPersistentData();
        if (!data.read(POST, net.minecraft.core.UUIDUtil.CODEC).isPresent()) return null;
        var station = EmploymentData.get(level).station(data.read(POST, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        if (station != null && station.active && station.worker != null && station.profession == Profession.AQUARIST
                && station.dimension.equals(level.dimension())) {
            var entry = link(station, data.getIntOr(SLOT, 0));
            if (entry.read("animal", net.minecraft.core.UUIDUtil.CODEC).isPresent() && entry.read("animal", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(animal.getUUID())) return station;
        }
        clearTags(data);
        return null;
    }

    public static AABB territory(BlockPos post) {
        return new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(post.offset(-RANGE, -RANGE, -RANGE)), net.minecraft.world.phys.Vec3.atLowerCornerOf(post.offset(RANGE + 1, RANGE + 1, RANGE + 1)));
    }

    public static boolean protectedFromWolves(ServerLevel level, Mob animal) {
        var station = owner(level, animal);
        return station != null && AquaristWork.bounds(station.pos).intersects(animal.getBoundingBox());
    }

    static boolean contains(BlockPos post, BlockPos pos) {
        return Math.abs(pos.getX() - post.getX()) <= RANGE && Math.abs(pos.getY() - post.getY()) <= RANGE
                && Math.abs(pos.getZ() - post.getZ()) <= RANGE;
    }

    static Mob linked(ServerLevel level, EmploymentData.Station station, CompoundTag entry) {
        if (!entry.read("animal", net.minecraft.core.UUIDUtil.CODEC).isPresent() || !(level.getEntity(entry.read("animal", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()) instanceof Mob mob)
                || !mob.isAlive() || owner(level, mob) != station) return null;
        return mob;
    }

    static List<Mob> adults(ServerLevel level, EmploymentData.Station station, AquaticSpecies species, boolean ready) {
        var result = new ArrayList<Mob>();
        var links = slots(station);
        for (var key : links.keySet()) {
            var link = links.getCompoundOrEmpty(key);
            if (link.getIntOr("species", 0) != species.ordinal()) continue;
            Mob animal = linked(level, station, link);
            if (animal == null || animal.isBaby()) continue;
            if (ready && (!care(level, station, animal) || animal instanceof net.minecraft.world.entity.AgeableMob ageable
                    && ageable.getAge() != 0)) continue;
            result.add(animal);
        }
        return result;
    }

    static boolean care(ServerLevel level, EmploymentData.Station station, Mob animal) {
        return contains(station.pos, animal.blockPosition()) && AquariumWater.wet(level, animal.blockPosition());
    }

    static int caredFor(ServerLevel level, EmploymentData.Station station) {
        int count = 0;
        var links = slots(station);
        for (var key : links.keySet()) {
            Mob animal = linked(level, station, links.getCompoundOrEmpty(key));
            if (animal != null && care(level, station, animal)) count++;
        }
        return count;
    }

    // The original four species keep their old display codes for existing clients and saves.
    public static boolean displayLiving(int value) {
        return value>0&&value<5||value==17;
    }

    public static int display(ServerLevel level, EmploymentData.Station station, int slot) {
        var entry = link(station, slot);
        if (entry.isEmpty()) return 0;
        int species = entry.getIntOr("species", 0);
        if(species<0||species>=4) {
            if(entry.read("animal", net.minecraft.core.UUIDUtil.CODEC).isPresent()) return linked(level,station,entry)!=null?17:18;
            return entry.getBooleanOr("dead", false)?19:20;
        }
        if (entry.read("animal", net.minecraft.core.UUIDUtil.CODEC).isPresent()) return (linked(level, station, entry) != null ? 1 : 5) + species;
        return (entry.getBooleanOr("dead", false) ? 9 : 13) + species;
    }

    static void unlink(ServerLevel level, EmploymentData.Station station, int slot) {
        unlink(level, station, slot, false);
    }

    private static void unlink(ServerLevel level, EmploymentData.Station station, int slot, boolean dead) {
        if (slot < 0 || slot >= AquaristWork.MAX_ANIMALS) return;
        var entry = link(station, slot);
        if (!entry.read("animal", net.minecraft.core.UUIDUtil.CODEC).isPresent()) return;
        var id = entry.read("animal", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
        if (AquariumBuckets.represents(station.getItem(slot), id)) station.setItem(slot, net.minecraft.world.item.ItemStack.EMPTY);
        if (dead) {
            entry.remove("animal");
            entry.putBoolean("dead", true);
        } else {
            slots(station).remove(Integer.toString(slot));
        }
        if (level.getEntity(id) instanceof Mob animal) clearTags(animal.getPersistentData());
        if (dead && station.worker != null) {
            var workforce = WorkforceData.get(level);
            var old = workforce.progress(station.worker, Profession.AQUARIST.id());
            long floor = AquaristWork.experienceGoal(old.level() - 1);
            long lost = Math.max(0, old.xp() - floor);
            workforce.setProgress(station.worker, Profession.AQUARIST.id(), old.level(), old.xp() - lost / 2 - lost % 2);
        }
        station.setChanged();
    }

    static void releaseAll(ServerLevel level, EmploymentData.Station station) {
        for (int slot = 0; slot < AquaristWork.MAX_ANIMALS; slot++) {
            unlink(level, station, slot);
            if (AquariumBuckets.isBound(station.getItem(slot))) station.setItem(slot, net.minecraft.world.item.ItemStack.EMPTY);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void transferred(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Mob animal)
                || !(animal instanceof Bucketable || animal instanceof Squid || animal instanceof net.minecraft.world.entity.animal.nautilus.Nautilus)) return;
        var tag = animal.getPersistentData();
        if (!tag.read(POST, net.minecraft.core.UUIDUtil.CODEC).isPresent()) return;
        var station = EmploymentData.get(level).station(tag.read(POST, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        if (station == null || station.dimension.equals(level.dimension())) return;
        var previousWorld = level.getServer().getLevel(station.dimension);
        if (previousWorld != null) {
            int slot = tag.getIntOr(SLOT, 0);
            var entry = link(station, slot);
            if (entry.read("animal", net.minecraft.core.UUIDUtil.CODEC).isPresent() && animal.getUUID().equals(entry.read("animal", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()))
                unlink(previousWorld, station, slot);
        }
        clearTags(tag);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void removed(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Mob animal)
                || animal.getRemovalReason() == null || !animal.getRemovalReason().shouldDestroy()) return;
        var station = owner(level, animal);
        if (station != null) {
            unlink(level, station, animal.getPersistentData().getIntOr(SLOT, 0), animal.getRemovalReason() == Entity.RemovalReason.KILLED);
            clearTags(animal.getPersistentData());
        }
    }

    public static boolean protects(LivingEntity attacker, LivingEntity target) {
        if (target == null || !(attacker.level() instanceof ServerLevel level)) return false;
        var station = owner(level, attacker);
        if (station == null) return false;
        if (target instanceof net.minecraft.world.entity.player.Player || target.getUUID().equals(station.worker)) return true;
        if (owner(level, target) == station) return true;
        var tag = target.getPersistentData();
        return tag.read(NURSERY, net.minecraft.core.UUIDUtil.CODEC).isPresent() && tag.read(NURSERY, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(station.id)
                && tag.getLongOr(NURSERY_UNTIL, 0L) > level.getGameTime() && contains(station.pos, target.blockPosition());
    }

    @SubscribeEvent
    public static void target(LivingChangeTargetEvent event) {
        if (protects(event.getEntity(), event.getNewAboutToBeSetTarget())) event.setNewAboutToBeSetTarget(null);
    }

    @SubscribeEvent
    public static void onNeoAttack(LivingIncomingDamageEvent event) {
        if (attack(event)) event.setCanceled(true);
    }

    public static boolean attack(LivingIncomingDamageEvent event) {
        return event.getSource().getEntity() instanceof LivingEntity attacker && protects(attacker, event.getEntity());
    }

    @SubscribeEvent
    public static void tick(net.neoforged.neoforge.event.tick.EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Mob animal) || !(animal.level() instanceof ServerLevel level)) return;
        var station = owner(level, animal);
        if (station == null) return;
        if (protects(animal, animal.getTarget())) animal.setTarget(null);
        if (animal.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                && animal.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).filter(target -> protects(animal, target)).isPresent()) {
            animal.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
            animal.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            animal.getNavigation().stop();
        }
        if (protects(animal, animal.getLastHurtByMob())) animal.setLastHurtByMob(null);
        if (animal.tickCount % 10 == 0) {
            var inner = territory(station.pos).deflate(1);
            if (!inner.contains(animal.position()) || !AquariumWater.wet(level, animal.blockPosition())) {
                guide(level, station, animal);
            }
        }
    }

    private static void guide(ServerLevel level, EmploymentData.Station station, Mob animal) {
        var cell = animal.blockPosition();
        var candidates = new ArrayList<BlockPos>();
        for (var direction : Direction.values()) {
            var target = cell.relative(direction);
            if (AquariumWater.wet(level, target)
                    && AquariumWater.passage(level, animal, animal.position(), Vec3.atCenterOf(target), false))
                candidates.add(target);
        }
        var next = candidates.stream().filter(pos -> pos.distSqr(station.pos) < cell.distSqr(station.pos)
                        || !contains(station.pos, cell) && contains(station.pos, pos))
                .min(java.util.Comparator.comparingDouble(pos -> pos.distSqr(station.pos))).orElse(null);
        if (next == null) return;
        var point = Vec3.atCenterOf(next);
        if (animal instanceof Squid squid) {
            var velocity = point.subtract(animal.position()).normalize().scale(.2);
            ((br.com.residenciasaldeoes.mixin.SquidMovementAccessor) squid).kraftcity$setMovementVector(velocity);
        } else {
            animal.getNavigation().moveTo(point.x, point.y, point.z, 1);
        }
    }

    public static Vec3 keepInWater(Entity entity, Vec3 motion) {
        if (!(entity.level() instanceof ServerLevel level) || motion.lengthSqr() < 1.0E-8) return motion;
        var station = owner(level, entity);
        if (station == null) return motion;
        var point = entity.position();
        var destination = point.add(motion);
        var bounds = territory(station.pos).deflate(.04);
        Vec3 bounded = new Vec3(
                clamp(point.x, destination.x, bounds.minX, bounds.maxX) - point.x,
                clamp(point.y, destination.y, bounds.minY, bounds.maxY) - point.y,
                clamp(point.z, destination.z, bounds.minZ, bounds.maxZ) - point.z);
        // Keep vanilla collision response and currents within the water. Permit a natural return if already stranded.
        if (AquariumWater.inWater(level, point) && !AquariumWater.inWater(level, point.add(bounded))) {
            var horizontal = new Vec3(bounded.x, 0, bounded.z);
            if (AquariumWater.inWater(level, point.add(horizontal))) return horizontal;
            var vertical = new Vec3(0, bounded.y, 0);
            return AquariumWater.inWater(level, point.add(vertical)) ? vertical : Vec3.ZERO;
        }
        return bounded;
    }

    public static Vec3 keepResolvedMovementInAquarium(Entity entity, Vec3 movement) {
        if (!(entity.level() instanceof ServerLevel level) || movement.lengthSqr() < 1.0E-8) return movement;
        var station = owner(level, entity);
        if (station == null) return movement;
        var start = entity.position();
        var destination = start.add(movement);
        // Vanilla can add a step up after calculating the requested horizontal movement.
        if (AquariumWater.inWater(level, start) && !AquariumWater.inWater(level, destination)
                || contains(station.pos, BlockPos.containing(start)) && !contains(station.pos, BlockPos.containing(destination))) {
            return Vec3.ZERO;
        }
        return movement;
    }

    private static double clamp(double current, double target, double low, double high) {
        return Math.max(Math.min(low, current), Math.min(Math.max(high, current), target));
    }

    private AquariumAnimals() {}
}
