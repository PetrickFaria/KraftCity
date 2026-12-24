package br.com.kraftcity.industry;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.cow.AbstractCow;
import net.minecraft.world.entity.animal.cow.MushroomCow;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.animal.panda.Panda;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;

public final class ButcherWork {
    public static ItemStack remainingFencePieces(ServerLevel level,EmploymentData.Station station){
        return ButcherFence.remainingPieces(level,station);
    }

    public static List<ItemStack> reservedFencePieces(EmploymentData.Station station){
        return ButcherFence.reservedPieces(station);
    }

    private static final String OWNER = "KCIndustryStation";
    public static int recordedAnimalCount(EmploymentData.Station station) {
        int total=0;
        for(var entry:station.industry.getListOrEmpty(HERD))
            if(!((CompoundTag)entry).getBooleanOr("excess", false))total++;
        return total;
    }

    private static final String WORKER = "KCHerdWorker";
    private static final String CANDIDATES = "KCHerdCandidates";
    private static final String SINCE = "KCHerdSince";
    private static final String PAIR = "KCHerdPair";
    private static final String HERD = "butcher_herd";
    private static final String CYCLES = "butcher_cycles";
    private static final int STAY = 60;
    private static final int GRACE = 100;
    private static final java.util.Map<Animal, Long> RECOVERY_RETRY = new java.util.WeakHashMap<>();

    private ButcherWork() {}

    private static boolean livestock(EmploymentData.Station station, Animal animal) {
        if(station.profession==Profession.SHEPHERD)return animal instanceof Sheep;
        if (HerdQuotas.applies(station.profession)) {
            var species = HerdQuotas.identify(animal);
            return species != null && HerdQuotas.species(station.profession).contains(species);
        }
        if(station.profession==Profession.WOLF_TRAINER)return animal instanceof Wolf wolf&&wolf.getOwnerReference()==null
                &&(!wolf.isTame()||wolf.getPersistentData().read("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC).isPresent()
                    &&station.worker.equals(wolf.getPersistentData().read("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()));

        return false;
    }

    static boolean owns(EmploymentData.Station station, Animal animal) {
        var data = animal.getPersistentData();
        return data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent() && station.id.equals(data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow())
                && (!data.read(WORKER, net.minecraft.core.UUIDUtil.CODEC).isPresent() || station.worker != null && station.worker.equals(data.read(WORKER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow())
                        && data.getLongOr("KCHerdEpoch", 0L) == Employment.epoch(station));
    }

    static boolean protectedAnimal(ServerLevel level,Animal animal){
        var data=animal.getPersistentData();
        if (animal instanceof Wolf wolf && WolfTrainerWork.managed(level, wolf)) return true;
        if(!data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent())return false;
        var station=EmploymentData.get(level).station(data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        return station!=null&&station.worker!=null&&station.at(level,station.pos)
            &&livestock(station,animal)&&owns(station,animal)&&registered(station,animal);
    }

    static boolean protectedFromWolves(ServerLevel level, Animal animal) {
        if (protectedAnimal(level, animal)) return true;
        var position = animal.blockPosition();
        for (var station : EmploymentData.get(level).stations()) {
            if (station.profession != Profession.BUTCHER && station.profession != Profession.BREEDER
                    && station.profession != Profession.SHEPHERD) continue;
            if (station.worker == null || !station.at(level, station.pos)
                    || Math.abs(position.getX() - station.pos.getX()) > 8
                    || Math.abs(position.getZ() - station.pos.getZ()) > 8 || !livestock(station, animal)) continue;
            if (IndustrialWork.area(level, station).intersects(animal.getBoundingBox())) return true;
        }
        return false;
    }

    private static boolean linkedWolf(EmploymentData.Station station,Animal animal){
        return animal instanceof Wolf wolf && WolfTrainerWork.linkedTo(station,wolf);
    }

    static int linkedWolfCount(ServerLevel level, EmploymentData.Station station) {
        ensureHerdOwner(station);
        // Registration happens on the wolf's own tick. Its saved slot remains while unloaded.
        return (int) records(station, HERD).stream().map(tag -> (CompoundTag) tag)
                .filter(record -> record.getBooleanOr("linked_wolf", false) && !record.getBooleanOr("wolf_orphan", false)).count();
    }

    static List<UUID> recordedWolfIds(EmploymentData.Station station) {
        return records(station, HERD).stream().map(tag -> (CompoundTag) tag)
                .filter(record -> record.getBooleanOr("linked_wolf", false) && record.read("id", net.minecraft.core.UUIDUtil.CODEC).isPresent())
                .map(record -> record.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()).sorted().toList();
    }

    static boolean hasLinkedWolves(EmploymentData.Station station) {
        for(var tag:records(station,HERD)){
            var record=(CompoundTag)tag;
            if(record.getBooleanOr("linked_wolf", false)&&!record.getBooleanOr("wolf_orphan", false))return true;
        }
        return false;
    }

    static int orphanWolfCount(EmploymentData.Station station) {
        int count = 0;
        for (var tag : records(station, HERD)) {
            var record = (CompoundTag) tag;
            if (record.getBooleanOr("linked_wolf", false) && record.getBooleanOr("wolf_orphan", false)) count++;
        }
        return count;
    }

    static boolean wolfOrphan(EmploymentData.Station station, UUID wolf) {
        var record = wolfRecord(station, wolf);
        return record != null && record.getBooleanOr("wolf_orphan", false);
    }

    private static CompoundTag wolfRecord(EmploymentData.Station station, UUID wolf) {
        for (var tag : records(station, HERD)) {
            var record = (CompoundTag) tag;
            if (record.read("id", net.minecraft.core.UUIDUtil.CODEC).isPresent() && wolf.equals(record.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())) return record;
        }
        return null;
    }

    static void recordLinkedWolf(ServerLevel level, EmploymentData.Station station, Wolf wolf) {
        if (!linkedWolf(station, wolf)) return;
        ensureHerdOwner(station);
        var record = wolfRecord(station, wolf.getUUID());
        if (record == null && linkedWolfCount(level, station) >= IndustrialRules.husbandryCapacity(level, station)) {
            recordOrphanWolf(station, wolf);
            return;
        }
        if (record == null) {
            admit(station, wolf, level.getGameTime());
            return;
        }
        if (!record.getBooleanOr("linked_wolf", false) || !owns(station, wolf)) {
            claim(station, wolf);
            record.putBoolean("linked_wolf", true);
            station.setChanged();
        }
        trimWolfPack(level, station);
    }

    static void recordOrphanWolf(EmploymentData.Station station, Wolf wolf) {
        if (!wolf.getPersistentData().read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()) wolf.getPersistentData().store(OWNER, net.minecraft.core.UUIDUtil.CODEC, station.id);
        var record = wolfRecord(station, wolf.getUUID());
        if (record == null) {
            record = new CompoundTag();
            record.store("id", net.minecraft.core.UUIDUtil.CODEC, wolf.getUUID());
            records(station, HERD).add(record);
        }
        if (!record.getBooleanOr("wolf_orphan", false) || !record.getBooleanOr("linked_wolf", false)) {
            record.putBoolean("wolf_orphan", true);
            record.putBoolean("linked_wolf", true);
            station.setChanged();
        }
    }

    static void reassociateWolf(ServerLevel level, EmploymentData.Station station, Wolf wolf) {
        var record = wolfRecord(station, wolf.getUUID());
        if (record != null) record.remove("wolf_orphan");
        recordLinkedWolf(level, station, wolf);
        station.setChanged();
    }

    static void trimWolfPack(ServerLevel level, EmploymentData.Station station) {
        int remaining = IndustrialRules.husbandryCapacity(level, station);
        for (var tag : records(station, HERD)) {
            var record = (CompoundTag) tag;
            if (!record.getBooleanOr("linked_wolf", false) || record.getBooleanOr("wolf_orphan", false)) continue;
            if (remaining-- > 0) continue;
            record.putBoolean("wolf_orphan", true);
            station.setChanged();
        }
    }

    static void orphanWolfRecords(EmploymentData.Station station) {
        for (var tag : records(station, HERD)) {
            var record = (CompoundTag) tag;
            if (record.getBooleanOr("linked_wolf", false)) record.putBoolean("wolf_orphan", true);
        }
        station.setChanged();
    }

    static List<BlockPos> assignWolfColumns(EmploymentData.Station station, List<UUID> wolves, List<BlockPos> columns) {
        var assignments = new ArrayList<BlockPos>(java.util.Collections.nCopies(wolves.size(), null));
        var free = new java.util.LinkedHashSet<>(columns);
        // Keep occupied blue cells shared by the old and new formations.
        for (int i = 0; i < wolves.size(); i++) {
            var record = wolfRecord(station, wolves.get(i));
            if (!br.com.kraftcity.persistence.NbtTypes.contains(record, "wolf_rest_cell", Tag.TAG_LONG)) continue;
            var saved = BlockPos.of(record.getLongOr("wolf_rest_cell", 0L));
            if (free.remove(saved)) assignments.set(i, saved);
        }
        for (int i = 0; i < wolves.size(); i++) {
            var record = wolfRecord(station, wolves.get(i));
            if (assignments.get(i) != null) continue;
            if (free.isEmpty()) {
                if (record.contains("wolf_rest_cell")) {
                    record.remove("wolf_rest_cell");
                    station.setChanged();
                }
                continue;
            }
            var column = free.iterator().next();
            free.remove(column);
            assignments.set(i, column);
            record.putLong("wolf_rest_cell", column.asLong());
            station.setChanged();
        }
        return assignments;
    }

    private static boolean legacy(EmploymentData.Station station, Animal animal) {
        return owns(station, animal) && !animal.getPersistentData().read(WORKER, net.minecraft.core.UUIDUtil.CODEC).isPresent();
    }

    private static void claim(EmploymentData.Station station, Animal animal) {
        var data = animal.getPersistentData();
        data.store(OWNER, net.minecraft.core.UUIDUtil.CODEC, station.id);
        data.store(WORKER, net.minecraft.core.UUIDUtil.CODEC, station.worker);
        data.putLong("KCHerdEpoch", Employment.epoch(station));
        data.remove(CANDIDATES);
    }

    private static void release(EmploymentData.Station station, Animal animal) {
        if (!owns(station, animal)) return;
        var data = animal.getPersistentData();
        for (String key : List.of(OWNER, WORKER, PAIR, CANDIDATES)) data.remove(key);
    }

    private static void releaseAsExcess(EmploymentData.Station station, Animal animal) {
        if (!owns(station, animal)) return;
        release(station, animal);
        animal.getPersistentData().store("KCHerdReleasedBy", net.minecraft.core.UUIDUtil.CODEC, station.id);
    }

    private static ListTag records(EmploymentData.Station station, String key) {
        if (!br.com.kraftcity.persistence.NbtTypes.contains(station.industry, key, Tag.TAG_LIST)) station.industry.put(key, new ListTag());
        return (ListTag) station.industry.get(key);
    }

    public static void markEgg(Chicken chicken, net.minecraft.world.entity.item.ItemEntity item) {
        if (item == null || !(chicken.level() instanceof ServerLevel level)) return;
        markDrop(level,chicken,item,Profession.BREEDER);
        markDrop(level,chicken,item,Profession.BUTCHER);
    }

    public static void markPassiveResource(Animal animal, net.minecraft.world.entity.item.ItemEntity item) {
        if (item == null || !(animal.level() instanceof ServerLevel level)) return;
        var stack = item.getItem();
        var species = HerdQuotas.identify(animal);
        if (species == null) return;
        boolean resource = switch (species) {
            case ARMADILLO -> stack.is(Items.ARMADILLO_SCUTE);
            case GOAT -> stack.is(Items.GOAT_HORN);
            case SNIFFER -> stack.is(Items.TORCHFLOWER_SEEDS) || stack.is(Items.PITCHER_POD);
            case TURTLE -> stack.is(Items.TURTLE_SCUTE);
            case PANDA -> stack.is(Items.SLIME_BALL);
            default -> false;
        };
        if (resource) markDrop(level, animal, item, Profession.BREEDER);
    }

    private static void markDrop(ServerLevel level, Animal animal, net.minecraft.world.entity.item.ItemEntity item, Profession profession) {
        var data = animal.getPersistentData();
        if (!data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent() || !data.read(WORKER, net.minecraft.core.UUIDUtil.CODEC).isPresent()) return;
        var station = EmploymentData.get(level).station(data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        if (ProfessionalLoot.active(level, station) && station.profession == profession
                && owns(station, animal) && ProfessionalLoot.collectionFootprint(level, station).contains(animal.position())) {
            item.getPersistentData().store(FarmerLogistics.HARVEST_STATION, net.minecraft.core.UUIDUtil.CODEC, station.id);
        }
    }

    static boolean tick(ServerLevel level, EmploymentData.Station station, Villager worker) {
        if (worker.isNoAi()) return false;
        var adults = regularAnimals(level, station);
        boolean resizing = station.industry.contains("husbandry_pending_width");
        if (!resizing && ButcherFoodSupply.returnToPost(level, station, worker)) return true;
        if (!resizing && returnBreeders(level, station, worker)) return true;
        if (!resizing && breed(level, station, worker, adults)) return true;
        if (FarmerLogistics.collect(level, station, worker)) return true;
        if (FarmerLogistics.relieveStockPressure(level, station, worker)) return true;
        if (!resizing && finishOffspring(level, station, worker, adults)) return true;
        if (manageConfigured(level,station,worker)) return true;
        if (!resizing) {
            for (var pair : readyPairs(level, station, adults)) {
                int missing = 2 - foodCount(station, pair.first(), pair.second());
                if (missing <= 0) continue;
                java.util.function.Predicate<ItemStack> feed = stack -> pair.first().isFood(stack) && pair.second().isFood(stack);
                if (ButcherFoodSupply.replenish(level, station, worker, feed, "butcher_breeding_reserve:" + species(pair.first()))
                        || ButcherFoodSupply.collectAlternative(level, station, worker, feed, missing,
                            "butcher_supply:" + species(pair.first()))) return true;
            }
            if (ButcherFoodSupply.replenish(level, station, worker, stack -> true, "butcher_reserve")) return true;
        }
        return FarmerLogistics.deliverCollected(level,station,worker)||ButcherFence.returnInside(level,station,worker);
    }

    public static ItemStack reservedFoodInTransit(EmploymentData.Station station) {
        return br.com.kraftcity.persistence.ItemStackNbt.read(station.industry.getCompoundOrEmpty(ButcherFoodSupply.CARGO));
    }

    public static boolean blocksGateEntry(ServerLevel level, BlockPos gate, Animal animal) {
        var eviction=ButcherFence.evictionBlocked(level,gate,animal);
        if(eviction!=null)return eviction;
        for(var station:EmploymentData.get(level).stations()){
            if(!IndustrialRules.husbandry(station.profession)||station.worker==null||!station.at(level,station.pos))continue;
            var state=level.getBlockState(gate);
            if(!(state.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock))continue;
            net.minecraft.core.Direction inward;
            var inside=IndustrialWork.area(level,station);
            if(ButcherFence.builds(station.profession)){
                int floor=station.industry.contains("butcher_fence_y")?station.industry.getIntOr("butcher_fence_y", 0):station.pos.getY()+1;
                if(gate.getY()!=floor)continue;
                int dx=gate.getX()-station.pos.getX(),dz=gate.getZ()-station.pos.getZ();
                int radius=Math.max(Math.abs(dx),Math.abs(dz));
                int requested=IndustrialRules.size(level,station)/2+1;
                int previous=station.industry.getIntOr("husbandry_previous_radius", 0);
                if((radius!=requested&&radius!=previous)||Math.abs(dx)==Math.abs(dz))continue;
                inward=Math.abs(dx)==radius?(dx>0?net.minecraft.core.Direction.WEST:net.minecraft.core.Direction.EAST)
                        :(dz>0?net.minecraft.core.Direction.NORTH:net.minecraft.core.Direction.SOUTH);
                var center=station.pos.atY(gate.getY());
                inside=new net.minecraft.world.phys.AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(center.offset(1-radius,0,1-radius)),net.minecraft.world.phys.Vec3.atLowerCornerOf(center.offset(radius,5,radius)));
            }else inward=ButcherFence.manualGateInward(station,gate,state,inside);
            if(inward==null)continue;
            var offset=animal.position().subtract(Vec3.atBottomCenterOf(gate));
            double side=offset.x*inward.getStepX()+offset.z*inward.getStepZ();
            if (side >= 0 && (station.profession == Profession.BREEDER || station.profession == Profession.BUTCHER)
                    && br.com.kraftcity.employment.WorkerGates.leased(level, gate)) return true;
            if(side>0||registered(station,animal))continue;
            var records=station.industry.getListOrEmpty(HERD);
            if(HerdQuotas.applies(station.profession)){
                var species=HerdQuotas.identify(animal);
                if(species==null||configuredOccupancy(station,species)>=HerdQuotas.configured(station,species))
                    return true;
                continue;
            }
            int capacity=IndustrialRules.husbandryCapacity(level,station);
            if(records.size()>=capacity)return true;
            // Count adults already through a gate while their admission observation is pending.
            var area=inside;
            if(level.getEntitiesOfClass(Animal.class,area,other->other!=animal&&other.isAlive()
                    &&!other.isBaby()&&!isCycleChild(station,other)&&livestock(station,other)
                    &&area.contains(other.position())).size()>=capacity)return true;
        }
        return false;
    }

    public static void trackBreederGate(ServerLevel level,EmploymentData.Station station,BlockPos gate){
        ButcherFence.trackBreederGate(level,station,gate);
    }

    static boolean canReduce(ServerLevel level, EmploymentData.Station station, net.minecraft.world.phys.AABB target) {
        if((station.profession==Profession.BUTCHER||station.profession==Profession.BREEDER)
                &&records(station,HERD).size()>IndustrialRules.husbandryCapacity((int)target.getXsize()))return false;
        for(String key:List.of(HERD,CYCLES)){
            var list=station.industry.getListOrEmpty(key);
            String identity=key.equals(HERD)?"id":"child";
            for(int i=0;i<list.size();i++){
                var record=list.getCompoundOrEmpty(i);
                if(!record.read(identity, net.minecraft.core.UUIDUtil.CODEC).isPresent()||record.getBooleanOr("dead", false))continue;
                var entity=level.getEntity(record.read(identity, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
                if(entity==null||entity.isAlive()&&!target.contains(entity.position()))return false;
            }
        }
        return true;
    }

    static boolean resizeHerd(ServerLevel level, EmploymentData.Station station, Villager worker){
        int pending=station.industry.getIntOr("husbandry_pending_width", 0);
        if(pending==0||worker.isNoAi())return false;
        var target=IndustrialRules.butcherBounds(station.pos,pending);
        regularAnimals(level,station);
        if(HerdQuotas.applies(station.profession)){
            HerdQuotas.fit(station,IndustrialRules.husbandryCapacity(pending));
            if(manageConfigured(level,station,worker))return true;
        }
        if(canReduce(level,station,target)){
            IndustrialRules.selectSize(level,station,pending);
            return false;
        }
        for(String key:List.of(HERD,CYCLES)){
            var list=station.industry.getListOrEmpty(key);
            String identity=key.equals(HERD)?"id":"child";
            for(int i=0;i<list.size();i++){
                var record=list.getCompoundOrEmpty(i);
                if(key.equals(HERD)&&record.getBooleanOr("excess", false))continue;
                if(!record.read(identity, net.minecraft.core.UUIDUtil.CODEC).isPresent()||!(level.getEntity(record.read(identity, net.minecraft.core.UUIDUtil.CODEC).orElseThrow()) instanceof Animal animal)
                        ||!animal.isAlive()||target.contains(animal.position()))continue;
                int travel=approach(worker,animal);
                if(travel==0)return true;
                if(travel<0||!IndustrialWork.allowed(level,station,worker,animal.blockPosition(),animal,"guide_herd"))continue;
                if(guideInto(level,animal,target))return true;
            }
        }
        return false;
    }

    private static boolean protectedAnimal(Animal animal){
        return animal.hasCustomName() || animal.isLeashed() || animal.isVehicle() || animal.isPassenger()
                || animal instanceof net.minecraft.world.entity.TamableAnimal pet && pet.isTame()
                || animal instanceof AbstractHorse horse && horse.isTamed();
    }

    static final String GOLD_SLAUGHTER = "KraftCityGoldSlaughter";
    private static final String SLAUGHTER_STATION = "KraftCitySlaughterStation";

    private static boolean slaughter(ServerLevel level, EmploymentData.Station station, Villager worker,
                                     Animal animal, ItemStack axe) {
        if (animal.isBaby() || !IndustrialWork.allowed(level,station,worker,animal.blockPosition(),animal,"slaughter")
                || net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new AttackEntityEvent(IndustrialWork.actor(level,station,worker),animal)).isCanceled())
            return false;
        var data = animal.getPersistentData();
        data.store(SLAUGHTER_STATION, net.minecraft.core.UUIDUtil.CODEC,station.id);
        if (ProfessionalToolOutput.capacityMultiplier(axe) == 2) data.putBoolean(GOLD_SLAUGHTER, true);
        try {
            return animal.hurtServer(level,worker.damageSources().mobAttack(worker),
                animal.getHealth() + animal.getAbsorptionAmount()) && !animal.isAlive();
        } finally {
            data.remove(GOLD_SLAUGHTER);
            data.remove(SLAUGHTER_STATION);
        }
    }

    static EmploymentData.Station slaughterStation(ServerLevel level,Animal animal,Villager worker){
        var data=animal.getPersistentData();
        if(!data.read(SLAUGHTER_STATION, net.minecraft.core.UUIDUtil.CODEC).isPresent())return null;
        var station=EmploymentData.get(level).station(data.read(SLAUGHTER_STATION, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        return ProfessionalLoot.active(level,station)&&station.profession==Profession.BUTCHER
            &&worker.getUUID().equals(station.worker)&&ProfessionalLoot.collectionFootprint(level,station).contains(animal.position())
            ?station:null;
    }

    private static boolean guideInto(ServerLevel level,Animal animal,
                                     net.minecraft.world.phys.AABB target){
        var navigation=animal.getNavigation();
        if(!navigation.isDone()&&navigation.getTargetPos()!=null
                &&target.contains(net.minecraft.world.phys.Vec3.atCenterOf(navigation.getTargetPos())))return true;
        var candidates=new ArrayList<BlockPos>();
        var min=BlockPos.containing(target.minX,target.minY,target.minZ);
        var max=BlockPos.containing(target.maxX-1,target.maxY-1,target.maxZ-1);
        for(var pos:BlockPos.betweenClosed(min,max)){
            if(level.hasChunkAt(pos)&&level.isEmptyBlock(pos)&&level.isEmptyBlock(pos.above())
                    &&level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),net.minecraft.core.Direction.UP)){
                candidates.add(pos.immutable());
            }
        }
        candidates.sort(Comparator.comparingDouble(pos->pos.distToCenterSqr(animal.position())));
        for(var pos:candidates.stream().limit(8).toList()){
            var path=navigation.createPath(pos,0);
            if(path!=null&&path.canReach()&&navigation.moveTo(path,1.0))return true;
        }
        return false;
    }

    private static void ensureHerdOwner(EmploymentData.Station station) {
        if (!station.industry.read("butcher_worker", net.minecraft.core.UUIDUtil.CODEC).isPresent()
                || !station.worker.equals(station.industry.read("butcher_worker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())
                || station.industry.getLongOr("butcher_epoch", 0L) != Employment.epoch(station)) {
            if (station.profession == Profession.WOLF_TRAINER) {
                if (station.industry.read("butcher_worker", net.minecraft.core.UUIDUtil.CODEC).isPresent()
                        && !station.worker.equals(station.industry.read("butcher_worker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())) orphanWolfRecords(station);
            } else if(station.profession!=Profession.BREEDER){
                station.industry.remove(HERD);
            }
            station.industry.remove(CYCLES);
            station.industry.store("butcher_worker", net.minecraft.core.UUIDUtil.CODEC, station.worker);
            station.industry.putLong("butcher_epoch", Employment.epoch(station));
            station.setChanged();
        }
    }

    static List<Animal> regularAnimals(ServerLevel level, EmploymentData.Station station) {
        ensureHerdOwner(station);
        var area = IndustrialWork.area(level, station);
        if (station.profession == Profession.WOLF_TRAINER) {
            trimWolfPack(level, station);
            var wolves = level.getEntitiesOfClass(Wolf.class, area, wolf ->
                    wolf.isAlive() && WolfTrainerWork.availableForWork(level, station, wolf) && area.contains(wolf.position()));
            for (var wolf : wolves)
                if (WolfTrainerWork.liveAssignment(level, wolf) == station) recordLinkedWolf(level, station, wolf);
            return new ArrayList<>(wolves);
        }
        var herd = records(station, HERD);
        var adults = new ArrayList<Animal>();
        long now = level.getGameTime();
        int capacity = IndustrialRules.husbandryCapacity(level,station);
        if(HerdQuotas.applies(station.profession))return configuredAnimals(level,station,area,herd,now,capacity);
        boolean shrinking=station.industry.contains("husbandry_pending_width");
        for (int i = 0; i < herd.size();) {
            var record = herd.getCompoundOrEmpty(i);
            var entity = level.getEntity(record.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
            boolean inside = entity instanceof Animal animal && animal.isAlive() && owns(station, animal)
                    && area.contains(animal.position());
            boolean linked=entity instanceof Animal animal&&animal.isAlive()&&owns(station,animal)&&linkedWolf(station,animal);
            if(linked&&!record.getBooleanOr("linked_wolf", false)){
                record.putBoolean("linked_wolf",true);
                station.setChanged();
            }
            if (inside||linked) {
                record.putLong("seen", now);
                record.putLong("pos", entity.blockPosition().asLong());
            }
            if (station.profession!=Profession.BUTCHER&&i>=capacity&&!record.getBooleanOr("linked_wolf", false) || entity != null && !entity.isAlive()
                    || !shrinking&&(entity != null && !inside && !linked && now - record.getLongOr("seen", 0L) >= GRACE
                    || entity == null && record.contains("pos") && level.isPositionEntityTicking(BlockPos.of(record.getLongOr("pos", 0L)))
                        && now - record.getLongOr("seen", 0L) >= 2 * GRACE)) {
                if (entity instanceof Animal animal) release(station, animal);
                herd.remove(i);
                station.setChanged();
                continue;
            }
            if (inside && entity instanceof Animal animal && !animal.isBaby()) adults.add(animal);
            i++;
        }

        var animals = level.getEntitiesOfClass(Animal.class, area,
                a -> a.isAlive() && livestock(station, a) && !a.isBaby() && area.contains(a.position()));
        var candidates = new ArrayList<Animal>();
        for (var animal : animals) {
            if (adults.contains(animal) || isCycleChild(station, animal)) continue;
            var data = animal.getPersistentData();
            if (data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent() && !owns(station, animal)) {
                var previous = EmploymentData.get(level).station(data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
                if (previous != null && IndustrialRules.husbandry(previous.profession)
                        && previous.at(level, previous.pos) && previous.worker != null && owns(previous, animal)
                        && (!data.read(WORKER, net.minecraft.core.UUIDUtil.CODEC).isPresent() || registered(previous, animal))) continue;
                data.remove(OWNER);
                data.remove(WORKER);
            }
            if (legacy(station, animal)) {
                candidates.add(animal);
                continue;
            }
            var observations = data.getCompoundOrEmpty(CANDIDATES);
            String key = station.id.toString();
            var observation = observations.getCompoundOrEmpty(key);
            if (!observation.contains(SINCE) || observation.getLongOr("epoch", 0L) != Employment.epoch(station)) {
                observation.putLong(SINCE, now);
                observation.putLong("epoch", Employment.epoch(station));
            }
            observation.store("station", net.minecraft.core.UUIDUtil.CODEC,station.id);
            observations.put(key, observation);
            data.put(CANDIDATES, observations);
            if (now - observation.getLongOr(SINCE, 0L) >= STAY) candidates.add(animal);
        }
        candidates.sort(Comparator.<Animal>comparingInt(a -> legacy(station, a) ? 0 : 1)
                .thenComparingLong(a -> {
                    var data = a.getPersistentData();
                    return legacy(station, a) ? data.getLongOr("KCIndustryBorn", 0L)
                            : data.getCompoundOrEmpty(CANDIDATES).getCompoundOrEmpty(station.id.toString()).getLongOr(SINCE, 0L);
                }).thenComparingInt(Animal::getId));
        for (var animal : candidates) {
            if (herd.size() >= capacity) break;
            admit(station, animal, now);
            adults.add(animal);
        }
        if (!herd.isEmpty() && now - station.industry.getLongOr("butcher_last_snapshot", 0L) >= 100) {
            station.industry.putLong("butcher_last_snapshot",now);
            station.setChanged();
        }
        return adults;
    }

    static boolean hasUnadmittedOffspring(ServerLevel level, EmploymentData.Station station) {
        return !level.getEntitiesOfClass(Animal.class,IndustrialWork.area(level,station),
            animal->animal.isAlive()&&livestock(station,animal)&&owns(station,animal)&&!registered(station,animal)).isEmpty();
    }

    static void admit(EmploymentData.Station station, Animal animal, long now) {
        claim(station, animal);
        var record = new CompoundTag();
        record.store("id", net.minecraft.core.UUIDUtil.CODEC, animal.getUUID());
        record.putLong("seen", now);
        record.putLong("admitted", now);
        record.putLong("pos", animal.blockPosition().asLong());
        var species=HerdQuotas.identify(animal);
        if(species!=null){
            record.putString("species",species.name());
            record.putBoolean("quota_accounted",true);
        }
        if(linkedWolf(station,animal))record.putBoolean("linked_wolf",true);
        records(station, HERD).add(record);
        station.setChanged();
    }

    private static String species(Animal animal) {
        return net.minecraft.world.entity.EntityType.getKey(animal.getType()).toString();
    }

    private static boolean registered(EmploymentData.Station station, Animal animal) {
        if (isCycleChild(station, animal)) return true;
        var list = station.industry.getListOrEmpty(HERD);
        for (int i = 0; i < list.size(); i++) {
            if (animal.getUUID().equals(list.getCompoundOrEmpty(i).read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())) return !list.getCompoundOrEmpty(i).getBooleanOr("excess", false);
        }
        return false;
    }

    private static boolean isCycleChild(EmploymentData.Station station, Animal animal) {
        var list = records(station, CYCLES);
        for (int i = 0; i < list.size(); i++) {
            var cycle = list.getCompoundOrEmpty(i);
            if (cycle.read("child", net.minecraft.core.UUIDUtil.CODEC).isPresent() && animal.getUUID().equals(cycle.read("child", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())) return true;
        }
        return false;
    }

    private static HerdQuotas.Species recordSpecies(CompoundTag record) {
        for(var species:HerdQuotas.Species.values())if(species.name().equals(record.getStringOr("species", "")))return species;
        return null;
    }

    static int configuredOccupancy(EmploymentData.Station station,HerdQuotas.Species species) {
        int count=0;
        for(var tag:records(station,HERD)){
            var record=(CompoundTag)tag;
            if(!record.getBooleanOr("excess", false)&&recordSpecies(record)==species)count++;
        }
        return count;
    }

    private static List<Animal> configuredAnimals(ServerLevel level,EmploymentData.Station station,
            net.minecraft.world.phys.AABB area,ListTag herd,long now,int capacity){
        if(station.profession==Profession.BUTCHER||station.profession==Profession.BREEDER)
            reconcileBreeders(level,station,herd);
        var slots=new java.util.EnumMap<HerdQuotas.Species,Integer>(HerdQuotas.Species.class);
        for(var tag:herd){
            var record=(CompoundTag)tag;
            if(level.getEntity(record.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()) instanceof Animal animal){
                var species=HerdQuotas.identify(animal);
                if(species!=null&&recordSpecies(record)==null){
                    record.putString("species",species.name());
                    station.setChanged();
                }
            }
            var species=recordSpecies(record);
            if(species!=null&&!record.getBooleanOr("quota_accounted", false)){
                HerdQuotas.adoptLegacy(station,species,capacity);
                record.putBoolean("quota_accounted",true);
                station.setChanged();
            }
        }
        if(!station.industry.getBooleanOr("herd_configured", false)&&HerdQuotas.total(station)<capacity){
            var existing=herd.stream().map(tag->((CompoundTag)tag).read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())
                .collect(java.util.stream.Collectors.toSet());
            var legacyAnimals=level.getEntitiesOfClass(Animal.class,area,animal->animal.isAlive()&&!animal.isBaby()
                &&area.contains(animal.position())&&legacy(station,animal)&&!existing.contains(animal.getUUID())
                &&!isCycleChild(station,animal)&&HerdQuotas.species(station.profession).contains(HerdQuotas.identify(animal)));
            legacyAnimals.sort(Comparator.comparingInt(Animal::getId));
            for(var animal:legacyAnimals){
                if(HerdQuotas.total(station)>=capacity)break;
                HerdQuotas.adoptLegacy(station,HerdQuotas.identify(animal),capacity);
                admit(station,animal,now);
            }
        }
        var adults=new ArrayList<Animal>();
        for(int i=0;i<herd.size();){
            var record=herd.getCompoundOrEmpty(i);
            var entity=level.getEntity(record.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
            var species=recordSpecies(record);
            var animal=entity instanceof Animal a?a:null;
            if(animal!=null&&(!animal.isAlive()||!owns(station,animal))){
                if(!animal.isAlive())cancelAnimalWork(level,station,animal);
                herd.remove(i);
                station.setChanged();
                continue;
            }
            // Old records for unloaded animals can be identified when they load.
            boolean excess=species!=null?slots.getOrDefault(species,0)>=HerdQuotas.configured(station,species):animal!=null;
            if(excess!=record.getBooleanOr("excess", false)){
                record.putBoolean("excess",excess);
                station.setChanged();
            }
            if(excess&&animal!=null&&!area.inflate(1,0,1).contains(animal.position())){
                releaseAsExcess(station, animal);
                herd.remove(i);
                station.setChanged();
                continue;
            }
            if(!excess&&species!=null)slots.merge(species,1,Integer::sum);
            if(!excess&&animal!=null&&area.contains(animal.position())&&!animal.isBaby())adults.add(animal);
            i++;
        }
        return adults;
    }

    private static void reconcileBreeders(ServerLevel level,EmploymentData.Station station,ListTag herd){
        var seen=new HashSet<UUID>();
        if(herd.removeIf(tag->{
            var record=(CompoundTag)tag;
            return !record.read("id", net.minecraft.core.UUIDUtil.CODEC).isPresent()||!seen.add(record.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        }))station.setChanged();
        for(var tag:herd){
            var record=(CompoundTag)tag;
            if(!(level.getEntity(record.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()) instanceof Animal animal)||!animal.isAlive()
                    ||protectedAnimal(animal)||ownedElsewhere(level,station,animal)||isCycleChild(station,animal))continue;
            var actual=HerdQuotas.identify(animal);
            if(actual==null||recordSpecies(record)!=null&&recordSpecies(record)!=actual)continue;
            var tags=animal.getPersistentData();
            if(!owns(station,animal)&&(!tags.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()&&!tags.read(WORKER, net.minecraft.core.UUIDUtil.CODEC).isPresent()
                    ||station.profession==Profession.BREEDER&&tags.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()&&station.id.equals(tags.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow())))
                claim(station,animal);
        }
    }

    static boolean manageConfigured(ServerLevel level,EmploymentData.Station station,Villager worker){
        if(!HerdQuotas.applies(station.profession)||worker.isNoAi())return false;
        var area=IndustrialWork.area(level,station);
        var search=station.profession==Profession.BREEDER?area:area.inflate(1,0,1);
        var candidates=level.getEntitiesOfClass(Animal.class,search,animal->animal.isAlive()
            &&!protectedAnimal(animal)&&!protectedAnimal(level,animal)
            &&!ownedElsewhere(level,station,animal)&&search.contains(animal.position()));
        candidates.sort(Comparator.<Animal>comparingInt(animal->ButcherFence.guiding(level,worker,animal)?0:1)
            .thenComparingDouble(worker::distanceToSqr).thenComparingInt(Animal::getId));
        boolean shrinking=station.industry.contains("husbandry_pending_width");
        boolean approachingPen = station.profession==Profession.BREEDER && !area.contains(worker.position());
        boolean observing = false;
        for(var animal:candidates){
            var species=HerdQuotas.identify(animal);
            if (animal.getPersistentData().read("KCHerdReleasedBy", net.minecraft.core.UUIDUtil.CODEC)
                    .filter(station.id::equals).isPresent()) continue;
            if(shrinking||species==null||!HerdQuotas.species(station.profession).contains(species)
                ||configuredOccupancy(station,species)>=HerdQuotas.configured(station,species)
                ||!area.contains(animal.position())||animal.isBaby())continue;
            if(!observedInPen(level,station,animal)){
                observing = true;
                continue;
            }
            if(approachingPen&&ButcherFence.enterSupplyPen(level,station,worker))return true;
            int travel=approach(worker,animal);
            if(travel==0)return true;
            if(travel>0&&IndustrialWork.allowed(level,station,worker,animal.blockPosition(),animal,"admit_herd")){
                records(station,HERD).removeIf(tag->animal.getUUID().equals(((CompoundTag)tag).read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()));
                admit(station,animal,level.getGameTime());
                return true;
            }
        }
        if(observing&&approachingPen&&ButcherFence.enterSupplyPen(level,station,worker))return true;
        if(station.profession==Profession.BUTCHER)
            return manageButcherSurplus(level,station,worker,area,candidates);
        return false;
    }

    private static boolean manageButcherSurplus(ServerLevel level,EmploymentData.Station station,Villager worker,
            AABB area,List<Animal> candidates){
        var configured=HerdQuotas.species(station.profession);
        var inside=new java.util.EnumMap<HerdQuotas.Species,Integer>(HerdQuotas.Species.class);
        var herd=station.industry.getListOrEmpty(HERD);
        var excess=new HashSet<UUID>();
        for(var tag:herd){
            var record=(CompoundTag)tag;
            var species=recordSpecies(record);
            if(record.getBooleanOr("excess", false)){
                excess.add(record.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
                continue;
            }
            if(species!=null&&level.getEntity(record.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()) instanceof Animal breeder
                    &&breeder.isAlive()&&!breeder.isBaby()&&owns(station,breeder)&&area.contains(breeder.position()))
                inside.merge(species,1,Integer::sum);
        }
        for(var animal:candidates){
            var species=HerdQuotas.identify(animal);
            if(species==null||!configured.contains(species)||animal.isBaby()||!area.contains(animal.position())
                    ||isCycleChild(station,animal))continue;
            int quota=HerdQuotas.configured(station,species);
            if(quota>0&&inside.getOrDefault(species,0)>=quota&&finish(level,station,worker,animal))return true;
        }
        for(var animal:candidates){
            var species=HerdQuotas.identify(animal);
            if(isCycleChild(station,animal)||species!=null&&HerdQuotas.configured(station,species)>0)continue;
            if((area.contains(animal.position())||excess.contains(animal.getUUID())||ButcherFence.guiding(level,worker,animal))
                    &&ButcherFence.evict(level,station,worker,animal))return true;
        }
        return false;
    }

    private static boolean ownedElsewhere(ServerLevel level,EmploymentData.Station station,Animal animal){
        var data=animal.getPersistentData();
        if(data.read("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&!station.worker.equals(data.read("KraftCityCaretaker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()))return true;
        if(!data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()||station.id.equals(data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow()))return false;
        var other=EmploymentData.get(level).station(data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        return other!=null&&other.active&&other.worker!=null&&owns(other,animal);
    }

    private static boolean observedInPen(ServerLevel level, EmploymentData.Station station, Animal animal) {
        if (owns(station, animal)) return true;
        var data = animal.getPersistentData();
        var observations = data.getCompoundOrEmpty(CANDIDATES);
        String id = station.id.toString();
        var observation = observations.getCompoundOrEmpty(id);
        long now = level.getGameTime();
        long epoch = Employment.epoch(station);
        if (!observation.contains(SINCE) || observation.getLongOr("epoch", 0L) != epoch) {
            observation.putLong(SINCE, now);
            observation.putLong("epoch", epoch);
            observation.store("station", net.minecraft.core.UUIDUtil.CODEC, station.id);
            observations.put(id, observation);
            data.put(CANDIDATES, observations);
        }
        return now - observation.getLongOr(SINCE, 0L) >= STAY;
    }

    static boolean milk(ServerLevel level, EmploymentData.Station station, Villager worker,
                                List<Animal> adults) {
        long now = level.getGameTime();
        if (station.industry.contains("milk") && now - station.industry.getLongOr("milk", 0L) < 1200) return false;
        int bucket = IndustrialWork.find(station, stack -> stack.is(Items.BUCKET), 0, EmploymentData.COMMON);
        var result = List.of(new ItemStack(Items.MILK_BUCKET));
        if (bucket < 0) return false;
        for (var animal : adults) {
            if (!(animal instanceof AbstractCow || animal instanceof Goat) || animal.isBaby()) continue;
            var data = animal.getPersistentData();
            if (data.contains("KCIndustryMilk") && now - data.getLongOr("KCIndustryMilk", 0L) < 1200) continue;
            if(!IndustrialWork.exchange(station,bucket,1,result,false)){
                FarmerLogistics.blockedOutput(station,bucket,1,result);
                return false;
            }
            int travel = approach(worker, animal);
            if (travel == 0) return true;
            if (travel < 0 || !IndustrialWork.allowed(level, station, worker, animal.blockPosition(), animal, "milk")) continue;
            if (!station.getItem(bucket).is(Items.BUCKET)||!IndustrialWork.exchange(station, bucket, 1, result, true)) return false;
            data.putLong("KCIndustryMilk", now);
            station.industry.putLong("milk", now);
            IndustrialRules.progress(level, station);
            return true;
        }
        return false;
    }

    static boolean collectStew(ServerLevel level, EmploymentData.Station station, Villager worker, List<Animal> adults) {
        int bowl = IndustrialWork.find(station, stack -> stack.is(Items.BOWL), 0, EmploymentData.COMMON);
        if (bowl < 0) return false;
        long now = level.getGameTime();
        for (var animal : adults) {
            if (!(animal instanceof MushroomCow cow) || animal.isBaby()
                    || now < animal.getPersistentData().getLongOr("KCNextStew", 0L)) continue;
            var state = (br.com.residenciasaldeoes.mixin.MushroomStewAccessor) cow;
            var effects = state.kraftCity$getStewEffects();
            var stew = new ItemStack(effects == null ? Items.MUSHROOM_STEW : Items.SUSPICIOUS_STEW);
            if (effects != null) stew.set(net.minecraft.core.component.DataComponents.SUSPICIOUS_STEW_EFFECTS, effects);
            var output = List.of(stew);
            if (!IndustrialWork.exchange(station, bowl, 1, output, false)) {
                FarmerLogistics.blockedOutput(station, bowl, 1, output);
                return false;
            }
            int travel = approach(worker, cow);
            if (travel == 0) return true;
            if (travel < 0 || !IndustrialWork.allowed(level, station, worker, cow.blockPosition(), cow, "bowl_stew")) continue;
            if (!station.getItem(bowl).is(Items.BOWL) || state.kraftCity$getStewEffects() != effects
                    || !IndustrialWork.exchange(station, bowl, 1, output, true)) return false;
            if (effects != null) state.kraftCity$setStewEffects(null);
            cow.playSound(effects == null ? net.minecraft.sounds.SoundEvents.MOOSHROOM_MILK
                    : net.minecraft.sounds.SoundEvents.MOOSHROOM_MILK_SUSPICIOUSLY, 1, 1);
            cow.getPersistentData().putLong("KCNextStew", now + 1200);
            IndustrialRules.progress(level, station);
            return true;
        }
        return false;
    }

    private static int approach(Villager worker, Animal animal) {
        if (worker.distanceToSqr(animal) <= 6.25 && worker.hasLineOfSight(animal)) {
            FarmerLogistics.stopRoute(worker);
            worker.getLookControl().setLookAt(animal);
            return 1;
        }
        return FarmerLogistics.approachLivestock((ServerLevel)worker.level(),worker,animal)==0?0:-1;
    }

    private static boolean finishOffspring(ServerLevel level, EmploymentData.Station station, Villager worker, List<Animal> adults) {
        var list = records(station, CYCLES);
        long now = level.getGameTime();
        var area = IndustrialWork.area(level, station);
        for (int i = 0; i < list.size();) {
            var cycle = list.getCompoundOrEmpty(i);
            if (!cycle.read("child", net.minecraft.core.UUIDUtil.CODEC).isPresent()) {
                i++;
                continue;
            }
            var entity = level.getEntity(cycle.read("child", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
            if (cycle.getBooleanOr("dead", false) || entity != null && !entity.isAlive()) {
                list.remove(i);
                station.setChanged();
                continue;
            }
            if (entity instanceof Animal child && station.profession==Profession.BUTCHER
                    && !reconcileOffspring(level,station,child,cycle)) {
                list.remove(i);
                station.setChanged();
                continue;
            }
            if (entity instanceof Animal child && validChild(station, child, cycle)) {
                long position = child.blockPosition().asLong();
                if (position != cycle.getLongOr("pos", 0L) || now - cycle.getLongOr("seen", 0L) >= GRACE) {
                    cycle.putLong("seen", now);
                    cycle.putLong("pos", position);
                    station.setChanged();
                }
                var kind=HerdQuotas.identify(child);
                int minimum=kind==null?0:HerdQuotas.configured(station,kind);
                if(!child.isBaby()&&minimum==0&&!protectedAnimal(child)){
                    if(area.contains(child.position())||ButcherFence.guiding(level,worker,child)){
                        if(ButcherFence.evict(level,station,worker,child))return true;
                    }else{
                        releaseAsExcess(station, child);
                        list.remove(i);
                        station.setChanged();
                        continue;
                    }
                }
                if (!child.isBaby() && minimum>0 && area.contains(child.position())) {
                    if (kind!=null && configuredOccupancy(station,kind)<minimum) {
                        admit(station,child,now);
                        child.getPersistentData().remove(PAIR);
                        list.remove(i);
                        return true;
                    }
                    long inside=adults.stream().filter(animal->animal.isAlive()&&animal.getType()==child.getType()
                            &&area.contains(animal.position())).count();
                    if (inside>=minimum && finish(level,station,worker,child)) {
                        if (!child.isAlive()) {
                            list.remove(i);
                            station.setChanged();
                        }
                        return true;
                    }
                }
            }
            i++;
        }
        return false;
    }

    private static boolean reconcileOffspring(ServerLevel level,EmploymentData.Station station,Animal child,CompoundTag cycle){
        if(validChild(station,child,cycle))return true;
        if(!cycle.read("pair", net.minecraft.core.UUIDUtil.CODEC).isPresent()||!species(child).equals(cycle.getStringOr("species", ""))
                ||cycle.read("worker", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&!station.worker.equals(cycle.read("worker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())
                ||protectedAnimal(child)||ownedElsewhere(level,station,child))return false;
        var tags=child.getPersistentData();
        if(tags.read(PAIR, net.minecraft.core.UUIDUtil.CODEC).isPresent()&&!tags.read(PAIR, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(cycle.read("pair", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()))return false;
        if(!owns(station,child)){
            if(tags.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()||tags.read(WORKER, net.minecraft.core.UUIDUtil.CODEC).isPresent())return false;
            claim(station,child);
        }
        tags.store(PAIR, net.minecraft.core.UUIDUtil.CODEC,cycle.read("pair", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        return true;
    }

    static boolean returnBreeders(ServerLevel level,EmploymentData.Station station,Villager worker){
        var area=IndustrialWork.area(level,station);
        var escaped = new ArrayList<Animal>();
        long now = level.getGameTime();
        for (var entry : records(station, HERD)) {
            var record = (CompoundTag) entry;
            if (!record.getBooleanOr("excess", false)) addEscape(level, station, area, record, "id", now, escaped);
        }
        for (var entry : records(station, CYCLES)) {
            var cycle = (CompoundTag) entry;
            var id = cycle.read("child", net.minecraft.core.UUIDUtil.CODEC).orElse(null);
            if (id != null && level.getEntity(id) instanceof Animal child) {
                var species = HerdQuotas.identify(child);
                if (species != null && HerdQuotas.configured(station, species) > 0)
                    addEscape(level, station, area, cycle, "child", now, escaped);
            }
        }
        if (escaped.isEmpty()) return false;
        var gates = ButcherFence.manualGates(level, station, area);
        escaped.sort(Comparator.<Animal>comparingInt(animal -> ButcherFence.crossingGate(level, animal) ? 0 : 1)
                .thenComparing(Animal::isBaby)
                .thenComparingDouble(animal -> gates.stream().mapToDouble(gate -> gate.distToCenterSqr(animal.position()))
                        .min().orElseGet(() -> worker.distanceToSqr(animal))));
        for (var animal : escaped) {
            if (ButcherFence.returnBreeder(level, station, worker, animal, area, gates)) return true;
            int travel = approach(worker, animal);
            if (travel == 0) return true;
            if (travel > 0 && IndustrialWork.allowed(level, station, worker, animal.blockPosition(), animal, "guide_herd")
                    && guideInto(level, animal, area)) return true;
            RECOVERY_RETRY.put(animal, now + 100);
        }
        return false;
    }

    private static void addEscape(ServerLevel level, EmploymentData.Station station, AABB area,
                                  CompoundTag record, String key, long now, List<Animal> escaped) {
        var id = record.read(key, net.minecraft.core.UUIDUtil.CODEC).orElse(null);
        if (id == null || !(level.getEntity(id) instanceof Animal animal) || !animal.isAlive()
                || !livestock(station, animal) || !owns(station, animal)
                || RECOVERY_RETRY.getOrDefault(animal, Long.MIN_VALUE) > now) return;
        var bounds = animal.getBoundingBox();
        if (area.contains(animal.position()) && bounds.minX >= area.minX && bounds.maxX <= area.maxX
                && bounds.minZ >= area.minZ && bounds.maxZ <= area.maxZ) return;
        if (!escaped.contains(animal)) escaped.add(animal);
    }

    private static boolean breed(ServerLevel level, EmploymentData.Station station, Villager worker, List<Animal> adults) {
        var list=records(station,CYCLES);
        long now=level.getGameTime();
        for (int i = 0; i < list.size();) {
            var cycle = list.getCompoundOrEmpty(i);
            if(cycle.read("child", net.minecraft.core.UUIDUtil.CODEC).isPresent()){
                i++;
                continue;
            }
            if (now >= cycle.getLongOr("until", 0L)) {
                for (String parent : List.of("first", "second")) {
                    if (level.getEntity(cycle.read(parent, net.minecraft.core.UUIDUtil.CODEC).orElseThrow()) instanceof Animal animal
                            && animal.getPersistentData().read(PAIR, net.minecraft.core.UUIDUtil.CODEC).isPresent()
                            && cycle.read("pair", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(animal.getPersistentData().read(PAIR, net.minecraft.core.UUIDUtil.CODEC).orElseThrow())) {
                        animal.resetLove();
                        animal.getPersistentData().remove(PAIR);
                    }
                }
                list.remove(i);
                station.setChanged();
                continue;
            } else if (feed(level, station, worker, adults, cycle)) {
                return true;
            }
            i++;
        }
        var area=IndustrialWork.area(level,station);
        for (var pair : readyPairs(level, station, adults)) {
            if (foodCount(station, pair.first(), pair.second()) < 2) continue;
            if (pair.first().distanceToSqr(pair.second()) > 64) {
                var breedingArea = pair.first().getBoundingBox().inflate(3, 1, 3)
                        .intersect(area);
                if (guideInto(level, pair.second(), breedingArea)) return true;
                continue;
            }
            if (!hasBirthSpace(level, area, pair.first()) && !hasBirthSpace(level, area, pair.second())) continue;
            var cycle = new CompoundTag();
            cycle.putString("species", species(pair.first()));
            cycle.store("worker", net.minecraft.core.UUIDUtil.CODEC, worker.getUUID());
            cycle.store("pair", net.minecraft.core.UUIDUtil.CODEC, UUID.randomUUID());
            cycle.store("first", net.minecraft.core.UUIDUtil.CODEC, pair.first().getUUID());
            cycle.store("second", net.minecraft.core.UUIDUtil.CODEC, pair.second().getUUID());
            cycle.putLong("until", now + 600);
            list.add(cycle);
            if (feed(level, station, worker, adults, cycle)) {
                station.setChanged();
                return true;
            }
            list.remove(list.size() - 1);
        }
        return false;
    }

    private static boolean hasBirthSpace(ServerLevel level, AABB area, Animal parent) {
        var center = parent.blockPosition();
        var size = parent.getDimensions(Pose.STANDING).scale(0.5F);
        for (var pos : BlockPos.betweenClosed(center.offset(-1, 0, -1), center.offset(1, 0, 1))) {
            var feet = new Vec3(pos.getX() + .5, parent.getY(), pos.getZ() + .5);
            var box = size.makeBoundingBox(feet);
            if (area.contains(feet) && level.hasChunkAt(pos)
                    && level.getFluidState(pos).isEmpty() && level.noCollision(parent, box)
                    && level.getEntitiesOfClass(Animal.class, box, Animal::isAlive).isEmpty()
                    && level.getBlockCollisions(parent, box.move(0, -.125, 0)).iterator().hasNext()) return true;
        }
        return false;
    }

    private record BreedingPair(Animal first, Animal second) {}

    private static List<BreedingPair> readyPairs(ServerLevel level,EmploymentData.Station station,List<Animal> adults) {
        var pairs = new ArrayList<BreedingPair>();
        var pending=new HashSet<UUID>();
        for(var entry:records(station,CYCLES)){
            var cycle=(CompoundTag)entry;
            if(cycle.read("child", net.minecraft.core.UUIDUtil.CODEC).isPresent())continue;
            pending.add(cycle.read("first", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
            pending.add(cycle.read("second", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        }
        var courting=pending.stream().map(level::getEntity).filter(Animal.class::isInstance).map(Animal.class::cast).toList();
        // Nearby vanilla BreedGoals scan up to eight blocks for a mate. Separate pairs can court in parallel.
        var available=adults.stream().filter(animal -> readyToBreed(level, animal) && !pending.contains(animal.getUUID()))
                .filter(animal->courting.stream().noneMatch(other->other.getType()==animal.getType()
                        &&animal.getBoundingBox().inflate(8).intersects(other.getBoundingBox()))).toList();
        for (int i = 0; i < available.size(); i++) {
            var first = available.get(i);
            if(pending.contains(first.getUUID()))continue;
            Animal closest = null;
            for (int j = i + 1; j < available.size(); j++) {
                var second = available.get(j);
                if (second.getType() != first.getType() || pending.contains(second.getUUID())) continue;
                if (closest == null || first.distanceToSqr(second) < first.distanceToSqr(closest)) closest = second;
            }
            if (closest != null) {
                pairs.add(new BreedingPair(first, closest));
                pending.add(first.getUUID());
                pending.add(closest.getUUID());
            }
        }
        return pairs;
    }

    static boolean readyToBreed(ServerLevel level, Animal animal) {
        if (animal.getAge() != 0 || animal.isInLove() || !animal.canFallInLove()) return false;
        if (animal instanceof AbstractHorse && !(animal instanceof net.minecraft.world.entity.animal.equine.Llama)) return false;
        if (!(animal instanceof Panda panda)) return true;
        if (panda.getUnhappyCounter() != 0) return false;
        var base = panda.blockPosition();
        for (var pos : BlockPos.betweenClosed(base.offset(-7, 0, -7), base.offset(7, 2, 7))) {
            if (level.hasChunkAt(pos) && level.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.BAMBOO)) return true;
        }
        return false;
    }

    private static int foodCount(EmploymentData.Station station, Animal first, Animal second) {
        int total = 0;
        for (int slot = 0; slot < 31; slot++) {
            var stack = station.getItem(slot);
            if (slot != 27 && first.isFood(stack) && second.isFood(stack)) total += stack.getCount();
        }
        return total;
    }

    private static boolean feed(ServerLevel level, EmploymentData.Station station, Villager worker,
                                List<Animal> adults, CompoundTag cycle) {
        for (String parent : List.of("first", "second")) {
            if (cycle.getBooleanOr(parent + "_fed", false)) continue;
            var animal = level.getEntity(cycle.read(parent, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
            if (!(animal instanceof Animal adult) || !adults.contains(adult) || !readyToBreed(level, adult)) return false;
            int slot = IndustrialWork.find(station, adult::isFood, 28, 31);
            if (slot < 0) slot = IndustrialWork.find(station, adult::isFood, 0, EmploymentData.COMMON);
            if (slot < 0) return false;
            int travel = approach(worker, adult);
            if (travel <= 0) return travel == 0;
            if (!IndustrialWork.allowed(level, station, worker, adult.blockPosition(), adult, "breed")) return false;
            station.removeItem(slot, 1);
            adult.getPersistentData().store(PAIR, net.minecraft.core.UUIDUtil.CODEC, cycle.read("pair", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
            adult.setInLove(null);
            cycle.putBoolean(parent + "_fed", true);
            cycle.putLong("until",level.getGameTime()+600);
            station.setChanged();
            return true;
        }
        return false;
    }

    static boolean birth(BabyEntitySpawnEvent event) {
        if (!(event.getParentA() instanceof Animal first)
                || !(event.getParentB() instanceof Animal second) || !(event.getChild() instanceof Animal child)
                || !(first.level() instanceof ServerLevel level)) return false;
        var firstCycle=feedingCycle(level,first);
        var secondCycle=feedingCycle(level,second);
        if(firstCycle==null&&secondCycle==null)return false;
        if(firstCycle==null||secondCycle==null
                ||!firstCycle.read("pair", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(secondCycle.read("pair", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())
                ||first==second||child.getType()!=first.getType()){
            return true;
        }
        var station=EmploymentData.get(level).station(first.getPersistentData().read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        claim(station,child);
        child.getPersistentData().store(PAIR, net.minecraft.core.UUIDUtil.CODEC,firstCycle.read("pair", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        return false;
    }

    private static CompoundTag feedingCycle(ServerLevel level,Animal animal){
        var data=animal.getPersistentData();
        if(!data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()||!data.read(PAIR, net.minecraft.core.UUIDUtil.CODEC).isPresent())return null;
        var station=EmploymentData.get(level).station(data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        if(station==null||!station.active||station.worker==null||!owns(station,animal))return null;
        var cycles=records(station,CYCLES);
        for(int i=0;i<cycles.size();i++){
            var cycle=cycles.getCompoundOrEmpty(i);
            if (cycle.read("child", net.minecraft.core.UUIDUtil.CODEC).isPresent() || !data.read(PAIR, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(cycle.read("pair", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())) continue;
            for (String parent : List.of("first", "second")) {
                if (cycle.getBooleanOr(parent + "_fed", false) && animal.getUUID().equals(cycle.read(parent, net.minecraft.core.UUIDUtil.CODEC).orElseThrow())) return cycle;
            }
        }
        return null;
    }

    static void joined(ServerLevel level, Animal child) {
        var data = child.getPersistentData();
        if (!data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent() || !data.read(PAIR, net.minecraft.core.UUIDUtil.CODEC).isPresent()) return;
        var station = EmploymentData.get(level).station(data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        if (station == null || station.profession != Profession.BUTCHER || station.worker == null
                || !owns(station, child) || !child.isBaby()) return;
        var cycles = records(station, CYCLES);
        for (int i = 0; i < cycles.size(); i++) {
            var cycle = cycles.getCompoundOrEmpty(i);
            if (cycle.read("child", net.minecraft.core.UUIDUtil.CODEC).isPresent() || !data.read(PAIR, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(cycle.read("pair", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())
                    || !species(child).equals(cycle.getStringOr("species", ""))
                    || child.getUUID().equals(cycle.read("first", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()) || child.getUUID().equals(cycle.read("second", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())) continue;
            cycle.store("child", net.minecraft.core.UUIDUtil.CODEC, child.getUUID());
            cycle.store("worker", net.minecraft.core.UUIDUtil.CODEC, station.worker);
            cycle.putLong("born", level.getGameTime());
            cycle.putLong("seen", level.getGameTime());
            cycle.putLong("pos", child.blockPosition().asLong());
            station.setChanged();
            return;
        }
    }

    static void observeMovement(ServerLevel level, Animal animal) {
        var data = animal.getPersistentData();
        if (!br.com.kraftcity.persistence.NbtTypes.contains(data, CANDIDATES, Tag.TAG_COMPOUND)) return;
        var observations = data.getCompoundOrEmpty(CANDIDATES);
        for (var id : List.copyOf(observations.keySet())) {
            var observation = observations.getCompoundOrEmpty(id);
            var station = observation.read("station", net.minecraft.core.UUIDUtil.CODEC).isPresent() ? EmploymentData.get(level).station(observation.read("station", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()) : null;
            if (station == null || !IndustrialRules.husbandry(station.profession) || station.worker == null
                    || !station.at(level, station.pos) || !IndustrialWork.area(level, station).contains(animal.position())) {
                observations.remove(id);
            }
        }
        if (observations.isEmpty()) data.remove(CANDIDATES);
    }

    static void removeAnimal(ServerLevel level, Animal animal) {
        var data = animal.getPersistentData();
        ButcherFence.cancelGuide(level,animal);
        if (!data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()) return;
        var station = EmploymentData.get(level).station(data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        if (station == null || !IndustrialRules.husbandry(station.profession)
                || station.profession!=Profession.BREEDER && !(animal instanceof Wolf && station.profession == Profession.WOLF_TRAINER)
                    && (station.worker == null || !owns(station, animal))) return;
        var slots = records(station, HERD);
        for (int i = slots.size() - 1; i >= 0; i--) {
            if (animal.getUUID().equals(slots.getCompoundOrEmpty(i).read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())) slots.remove(i);
        }
        cancelAnimalWork(level,station,animal);
        station.setChanged();
        if(animal instanceof Wolf)WolfTerritory.policyChanged();
    }

    private static void cancelAnimalWork(ServerLevel level,EmploymentData.Station station,Animal animal){
        var cycles=records(station,CYCLES);
        UUID id=animal.getUUID();
        for(int i=cycles.size()-1;i>=0;i--){
            var cycle = cycles.getCompoundOrEmpty(i);
            if(cycle.read("child", net.minecraft.core.UUIDUtil.CODEC).isPresent()){
                if(id.equals(cycle.read("child", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()))cycle.putBoolean("dead",true);
                continue;
            }
            if(!cycle.read("pair", net.minecraft.core.UUIDUtil.CODEC).isPresent()||!cycle.read("first", net.minecraft.core.UUIDUtil.CODEC).isPresent()||!cycle.read("second", net.minecraft.core.UUIDUtil.CODEC).isPresent())continue;
            if(!id.equals(cycle.read("first", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())&&!id.equals(cycle.read("second", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()))continue;
            UUID partner=id.equals(cycle.read("first", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())?cycle.read("second", net.minecraft.core.UUIDUtil.CODEC).orElseThrow():cycle.read("first", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
            if(level.getEntity(partner) instanceof Animal survivor){
                var data=survivor.getPersistentData();
                if(data.read(PAIR, net.minecraft.core.UUIDUtil.CODEC).isPresent()&&cycle.read("pair", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(data.read(PAIR, net.minecraft.core.UUIDUtil.CODEC).orElseThrow())){
                    survivor.resetLove();
                    data.remove(PAIR);
                }
            }
            cycles.remove(i);
        }
        if(station.profession==Profession.BREEDER&&station.worker!=null
                &&level.getEntity(station.worker) instanceof Villager worker)
            FarmerLogistics.stopLivestockRoute(worker,animal);
    }

    private static boolean validChild(EmploymentData.Station station, Animal child, CompoundTag cycle) {
        var data = child.getPersistentData();
        return child.getUUID().equals(cycle.read("child", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()) && owns(station, child)
                && (!cycle.read("worker", net.minecraft.core.UUIDUtil.CODEC).isPresent() || station.worker.equals(cycle.read("worker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()))
                && data.read(PAIR, net.minecraft.core.UUIDUtil.CODEC).isPresent() && data.read(PAIR, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(cycle.read("pair", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())
                && species(child).equals(cycle.getStringOr("species", ""));
    }

    private static boolean finish(ServerLevel level, EmploymentData.Station station, Villager worker, Animal child) {
        if (child.isBaby() || protectedAnimal(child)) return false;
        for (var entry : records(station, HERD)) {
            var record=(CompoundTag)entry;
            if(child.getUUID().equals(record.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())&&!record.getBooleanOr("excess", false))return false;
        }
        if (!FarmerLogistics.roomForUnpredictableLoot(station)) return false;
        var result = WorkerTools.obtain(level, station, worker, WorkerTools.Tool.AXE,
                stack -> stack.is(net.minecraft.tags.ItemTags.AXES), "butcher_craft_axe");
        if (result != WorkerTools.Result.READY) return result == WorkerTools.Result.WORKING;
        var tool = station.getItem(EmploymentData.TOOL);
        int travel = approach(worker, child);
        if (travel <= 0) return travel == 0;
        if (!slaughter(level, station, worker, child, tool)) return false;
        IndustrialRules.wear(level, station, tool);
        IndustrialRules.progress(level, station);
        return true;
    }
}
