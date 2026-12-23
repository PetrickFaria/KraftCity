package br.com.kraftcity.industry;

import br.com.kraftcity.persistence.KraftEntityMetadata;
import net.neoforged.fml.common.EventBusSubscriber;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.ResidentialLadderRoute;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;

@EventBusSubscriber(modid="residenciasaldeoes")
public final class ApiaryWork {
    private static final String HIVES="apiary_hives";
    static final String BEES="apiary_bees", ARCHIVED_BEES="apiary_retired_bees";
    static final String OWNER="KCApiary", ID="KCApiaryBee";
    private static final String WORKER="KCApiaryWorker", COLONY="apiary_colony_worker";
    public static final String POLLINATE_AFTER="KCApiaryPollinateAfter";
    private static final String ATTEMPT="KCApiaryAttempt", BREED="KCApiaryBreed";
    private static final TagKey<net.minecraft.world.item.Item> EMPTY_BOTTLES=
        TagKey.create(net.minecraft.core.registries.Registries.ITEM,Identifier.fromNamespaceAndPath("residenciasaldeoes","apiary_bottles"));
    private static final boolean TRACE = Boolean.getBoolean("kraftcity.debugApiaryTaming");
    private record Candidate(Bee bee,boolean canFeed,boolean lured,boolean visible,double distance){}
    private record Scan(String task,int found,int eligible,int flowers,int population,int capacity,UUID target){}
    private record LoggedScan(Scan state,long tick){}
    private static final Map<Villager,LoggedScan> LAST_SCAN=new WeakHashMap<>();
    private static final Map<Villager,Long> FLOWER_SWINGS=new WeakHashMap<>();
    private static final int SHEARS=EmploymentData.TOOL, BOTTLES=EmploymentData.INPUT_A, FLOWERS=EmploymentData.INPUT_B;

    public static boolean validInput(int slot,ItemStack stack){
        return switch(slot){
            case 0->stack.canPerformAction(ItemAbilities.SHEARS_HARVEST);
            case 1->stack.is(Items.GLASS_BOTTLE)||stack.is(EMPTY_BOTTLES);
            case 2->stack.is(ItemTags.BEE_FOOD);
            default->false;
        };
    }

    static void migrateInputs(EmploymentData.Station station){
        var tool=station.getItem(SHEARS);
        var previousFlowers=station.getItem(BOTTLES);
        if(validInput(2,previousFlowers)){
            if(station.getItem(FLOWERS).isEmpty())station.setItem(FLOWERS,previousFlowers);
            else if(!IndustrialWork.insert(station,previousFlowers,false))return;
            else IndustrialWork.insert(station,previousFlowers,true);
            station.setItem(BOTTLES,ItemStack.EMPTY);
        }
        if(validInput(1,tool)){
            var bottles=station.getItem(BOTTLES);
            if(bottles.isEmpty())station.setItem(BOTTLES,tool);
            else if(ItemStack.isSameItemSameComponents(bottles,tool)&&bottles.getCount()+tool.getCount()<=bottles.getMaxStackSize()){
                bottles.grow(tool.getCount());
            }else if(!IndustrialWork.insert(station,tool,true))return;
            station.setItem(SHEARS,ItemStack.EMPTY);
        }
        var legacy=station.getItem(EmploymentData.EQUIPMENT);
        if(!legacy.isEmpty()&&IndustrialWork.insert(station,legacy,true))
            station.setItem(EmploymentData.EQUIPMENT,ItemStack.EMPTY);
    }

    static boolean tick(ServerLevel level,EmploymentData.Station station,Villager worker,boolean mobGriefing){
        prepareColony(station);
        var work=IndustrialWork.area(level,station);
        if(!work.expandTowards(0,-1,0).contains(worker.position().add(0,.125,0))&&!worker.isNoAi()){
            if(mobGriefing&&ApiaryHiveStock.fetchingWood(worker)
                    &&ApiaryHiveStock.work(level,station,worker,work,registeredHives(level,station,work)))return true;
            if(commuteFromHome(level,station,worker))return true;
            FarmerLogistics.stayInField(level,station,worker);
            return true;
        }
        if(FLOWER_SWINGS.getOrDefault(worker,0L)<=level.getGameTime())show(worker,collectionItem(station));
        var hives=registeredHives(level,station,work);
        var roster=station.industry.getCompoundOrEmpty(BEES);
        for(var id:roster.keySet()){
            if(!br.com.kraftcity.persistence.NbtTypes.contains(roster, id, Tag.TAG_LONG))continue;
            var home=BlockPos.of(roster.getLongOr(id, 0L));
            if(!work.contains(Vec3.atCenterOf(home))||level.hasChunkAt(home)&&!(level.getBlockEntity(home) instanceof BeehiveBlockEntity)){
                roster.putBoolean(id,true);
                station.setChanged();
            }
        }
        var bees=level.getEntitiesOfClass(Bee.class,work,bee->work.contains(bee.position())&&bee.isAlive());
        for(var bee:bees)syncBond(level,bee);
        var pending=new java.util.HashSet<BlockPos>();
        if(mobGriefing)for(var pos:hives){
            if(!level.hasChunkAt(pos)||!(level.getBlockEntity(pos) instanceof BeehiveBlockEntity hive))continue;
            if(hive.getBlockState().getValue(BeehiveBlock.HONEY_LEVEL)!=5)continue;
            if(!safeToHarvest(level,station,hive)){
                pending.add(pos);
                continue;
            }
            if(harvest(level,station,worker,hive))return true;
        }
        if(pending.isEmpty()&&otherWork(level,station,worker,work,hives,mobGriefing))return true;
        var flowers=station.getItem(FLOWERS);
        int population=beeCount(station)+reservedBirth(level,station);
        int capacity=capacity(level,station);
        if(!validInput(2,flowers)||population>=capacity){
            if(TRACE){
                var observed=level.getEntitiesOfClass(Bee.class,worker.getBoundingBox().inflate(10),
                    bee->bee.distanceToSqr(worker)<=100);
                int eligible=(int)observed.stream().filter(ApiaryWork::wildCandidate).count();
                scan(worker,population>=capacity?"capacity":"no_flowers",
                    observed.size(),eligible,flowers,population,capacity,null);
            }
        }else{
            var nearby=level.getEntitiesOfClass(Bee.class,worker.getBoundingBox().inflate(12),
                bee->bee.distanceToSqr(worker)<=100||ApiaryBeeFlight.luredBy(bee,worker));
            for(var bee:nearby)syncBond(level,bee);
            var eligible=nearby.stream().filter(bee->wildCandidate(bee)&&ApiaryBeeFlight.available(bee,worker)).toList();
            var candidates=eligible.stream()
                .map(bee->new Candidate(bee,canFeed(level,worker,bee,work),
                    ApiaryBeeFlight.luredBy(bee,worker),worker.hasLineOfSight(bee),bee.distanceToSqr(worker)))
                .filter(candidate->!level.isRaining()||candidate.canFeed())
                .sorted(Comparator.comparing((Candidate candidate)->!pending.contains(candidate.bee().getHivePos()))
                    .thenComparing(candidate->!candidate.canFeed())
                    .thenComparing(candidate->!candidate.lured())
                    .thenComparing(candidate->!candidate.visible())
                    .thenComparingDouble(Candidate::distance))
                .limit(capacity-population).map(Candidate::bee).toList();
            if(!candidates.isEmpty()){
                var wild=candidates.get(0);
                scan(worker,"taming",nearby.size(),eligible.size(),flowers,population,capacity,wild);
                if(!level.isRaining()&&work.expandTowards(0,-1,0).contains(worker.position())){
                    // Keep the colony candidates nearby while the worker feeds them one at a time.
                    for(var candidate:candidates)ApiaryBeeFlight.lure(candidate,worker,work);
                }
                domesticate(level,station,worker,wild,flowers,work);
                return true;
            }
            scan(worker,level.isRaining()?"rain":"no_eligible_bee",nearby.size(),eligible.size(),flowers,population,capacity,null);
            if(mobGriefing&&breed(level,station,worker,bees,flowers,hives))return true;
        }
        return !pending.isEmpty()&&otherWork(level,station,worker,work,hives,mobGriefing);
    }

    static boolean commuteFromHome(ServerLevel level,EmploymentData.Station station,Villager worker){
        var home=ResidenceData.get(level).owner(worker.getUUID());
        if(home==null||!home.dimension.equals(level.dimension()))return false;
        var feet=station.pos.above();
        return ResidentialLadderRoute.walkingOut(worker,feet)
                ||Math.abs(worker.getBlockY()-feet.getY())>=3
                    &&Math.abs(worker.getX()-home.pos.getX()-.5)<=home.size/2+6
                    &&Math.abs(worker.getZ()-home.pos.getZ()-.5)<=home.size/2+6
                    &&ResidentialLadderRoute.leaveForWork(level,worker,feet,Employment.WALK_SPEED);
    }

    private static boolean otherWork(ServerLevel level,EmploymentData.Station station,Villager worker,
                                     AABB area,List<BlockPos> hives,boolean mobGriefing) {
        return mobGriefing&&(FarmerLogistics.collect(level,station,worker)
                ||ApiaryHiveStock.work(level,station,worker,area,hives));
    }

    static void blocked(ServerLevel level,EmploymentData.Station station,Villager worker,String reason){
        if(TRACE)scan(worker,reason,0,0,station.getItem(FLOWERS),beeCount(station)+reservedBirth(level,station),capacity(level,station),null);
    }

    private static void scan(Villager worker,String task,int found,int eligible,ItemStack flowers,int population,int capacity,Bee target){
        if(!TRACE)return;
        var state=new Scan(task,found,eligible,flowers.getCount(),population,capacity,target==null?null:target.getUUID());
        long now=worker.level().getGameTime();
        var last=LAST_SCAN.get(worker);
        if(last!=null&&(state.equals(last.state())||state.task().equals(last.state().task())&&now-last.tick()<20))return;
        LAST_SCAN.put(worker,new LoggedScan(state,now));
        com.mojang.logging.LogUtils.getLogger().info("Apiary taming worker={} {}",worker.getUUID(),state);
    }

    private static List<BlockPos> registeredHives(ServerLevel level,EmploymentData.Station station,AABB area){
        int limit=hiveCapacity(level,station);
        var stored=station.industry.getListOrEmpty(HIVES);
        var candidates=new java.util.HashSet<BlockPos>();
        for(Tag tag:stored){
            var pos=BlockPos.of(((LongTag)tag).longValue());
            if(area.contains(Vec3.atCenterOf(pos))&&!level.hasChunkAt(pos))candidates.add(pos);
        }
        for(var pos:BlockPos.betweenClosed(BlockPos.containing(area.minX,area.minY,area.minZ),
                BlockPos.containing(area.maxX-1,area.maxY-1,area.maxZ-1))){
            if(level.hasChunkAt(pos)&&level.getBlockEntity(pos) instanceof BeehiveBlockEntity
                    &&ApiaryHiveStock.belongsHere(level,station,pos))candidates.add(pos.immutable());
        }
        var result=candidates.stream().sorted(Comparator.comparingDouble((BlockPos pos)->station.pos.distSqr(pos))
            .thenComparingLong(BlockPos::asLong)).limit(limit).toList();
        var next=new ListTag();
        for(var pos:result)next.add(LongTag.valueOf(pos.asLong()));
        if(!next.equals(stored)){
            station.industry.put(HIVES,next);
            station.setChanged();
        }
        return result;
    }

    static boolean claimed(ServerLevel level,EmploymentData.Station station,BlockPos pos){
        for(var other:EmploymentData.get(level).stations()){
            if(other==station||!other.active||other.worker==null||other.profession!=Profession.BEEKEEPER||!station.dimension.equals(other.dimension))continue;
            if(IndustrialWork.area(level,other).contains(Vec3.atCenterOf(pos))&&other.industry.getListOrEmpty(HIVES).contains(LongTag.valueOf(pos.asLong())))return true;
        }
        return false;
    }

    private static int bottleSlot(EmploymentData.Station station){
        return validInput(1,station.getItem(BOTTLES))?BOTTLES:IndustrialWork.find(station,stack->validInput(1,stack),0,EmploymentData.COMMON);
    }

    private static ItemStack collectionItem(EmploymentData.Station station){
        int bottle=bottleSlot(station);
        var shears=station.getItem(SHEARS);
        return bottle>=0?station.getItem(bottle):validInput(0,shears)?shears:ItemStack.EMPTY;
    }

    private static boolean harvest(ServerLevel level,EmploymentData.Station station,Villager worker,BeehiveBlockEntity hive){
        var pos=hive.getBlockPos();
        int bottleSlot=bottleSlot(station);
        boolean bottling=bottleSlot>=0;
        var resource=bottling?station.getItem(bottleSlot):station.getItem(SHEARS);
        if(!validInput(bottling?1:0,resource)){
            IndustrialWork.alert(level,station,"apiary_tool","Faltam frascos vazios ou tesoura.");
            return false;
        }
        show(worker,resource);
        if(!visible(level,worker,Vec3.atCenterOf(pos),pos))return approachHive(level,station,worker,pos);
        if(!IndustrialWork.allowed(level,station,worker,pos,null,bottling?"honey":"honeycomb")
            ||!worker.getUUID().equals(station.worker)||level.getBlockEntity(pos)!=hive||!safeToHarvest(level,station,hive))return false;
        var state=hive.getBlockState();
        if(state.getValue(BeehiveBlock.HONEY_LEVEL)!=5)return false;
        var product = new ItemStack(bottling ? Items.HONEY_BOTTLE : Items.HONEYCOMB, bottling ? 1 : 3);
        var capacity = product.copy();
        capacity.setCount(product.getCount() * ProfessionalToolOutput.capacityMultiplier(resource));
        if(!IndustrialWork.exchange(station,bottleSlot,1,List.of(capacity),false)){
            FarmerLogistics.blockedOutput(station,bottleSlot,1,List.of(capacity));
            IndustrialWork.alert(level,station,"apiary_space","Sem espaço para a produção da colmeia.");
            return false;
        }
        long previousProtection=station.industry.getLongOr("apiary_protected_until", 0L);
        station.industry.putLong("apiary_protected_until",level.getGameTime()+200);
        if(!level.setBlock(pos,state.setValue(BeehiveBlock.HONEY_LEVEL,0),3)){
            station.industry.putLong("apiary_protected_until",previousProtection);
            return false;
        }
        product.setCount(product.getCount() * ProfessionalToolOutput.goldMultiplier(resource, level.getRandom()));
        IndustrialWork.exchange(station,bottleSlot,1,List.of(product),true);
        if(bottling&&bottleSlot>=27)station.removeItem(bottleSlot,1);
        if(!bottling)IndustrialRules.wear(level,station,resource);
        for(var bee:level.getEntitiesOfClass(Bee.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(pos)).inflate(12),
                candidate->owned(candidate.getPersistentData(),station)))clearWorkerAnger(bee,worker);
        worker.getNavigation().stop();
        worker.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,Vec3.atCenterOf(pos));
        worker.swing(InteractionHand.MAIN_HAND);
        level.playSound(null,pos,bottling?SoundEvents.BOTTLE_FILL:SoundEvents.BEEHIVE_SHEAR,SoundSource.BLOCKS,1,1);
        IndustrialRules.progress(level,station);
        return true;
    }

    static boolean approachHive(ServerLevel level,EmploymentData.Station station,Villager worker,BlockPos hive){
        return approachHiveInteraction(level,station,worker,hive,Vec3.atCenterOf(hive),hive);
    }

    static boolean approachHiveInteraction(ServerLevel level,EmploymentData.Station station,Villager worker,
                                           BlockPos hive,Vec3 destination,BlockPos hitBlock){
        var bounds=IndustrialWork.area(level,station).expandTowards(0,-1,0);
        var options=new ArrayList<BlockPos>();
        for(var offset:BlockPos.betweenClosed(hive.offset(-2,-2,-2),hive.offset(2,0,2))){
            if(!offset.equals(hive))options.add(offset.immutable());
        }
        options.sort(Comparator.comparingDouble(pos->worker.distanceToSqr(Vec3.atBottomCenterOf(pos))));
        for(var pos:options){
            if(!bounds.contains(Vec3.atCenterOf(pos))||!level.hasChunkAt(pos))continue;
            var eyes=Vec3.atBottomCenterOf(pos).add(0,worker.getEyeHeight(),0);
            if(!hasView(level,worker,eyes,destination,hitBlock)
                    ||!level.noCollision(worker,worker.getBoundingBox().move(Vec3.atBottomCenterOf(pos).subtract(worker.position())))
                    ||level.getBlockState(pos.below()).getCollisionShape(level,pos.below()).isEmpty())continue;
            var path=worker.getNavigation().createPath(pos,0);
            if(path==null||!path.canReach())continue;
            boolean inside=true;
            for(int i=0;i<path.getNodeCount();i++){
                if(bounds.contains(Vec3.atBottomCenterOf(path.getNode(i).asBlockPos())))continue;
                inside=false;
                break;
            }
            if(inside&&worker.getNavigation().moveTo(path,Employment.WORK_SPEED))return true;
        }
        return false;
    }

    static java.util.List<BeehiveBlockEntity.Occupant> occupants(BeehiveBlockEntity hive) {
        return hive.collectComponents().getOrDefault(net.minecraft.core.component.DataComponents.BEES,
                net.minecraft.world.item.component.Bees.EMPTY).bees();
    }

    private static boolean safeToHarvest(ServerLevel level,EmploymentData.Station station,BeehiveBlockEntity hive){
        for(var occupant:occupants(hive)){
            var data=KraftEntityMetadata.storedData(occupant.entityData().getUnsafe());
            if(!owned(data,station))return false;
        }
        var index=ApiaryHiveVisitors.get(level);
        var pos=hive.getBlockPos();
        for(var id:index.at(pos)){
            if(level.getEntity(id) instanceof Bee bee){
                index.observe(bee);
                if(bee.isAlive()&&pos.equals(bee.getHivePos())&&!owned(bee.getPersistentData(),station))return false;
            }else if(!owned(index.bond(id),station))return false;
        }
        return true;
    }

    public static void observeHiveVisitor(ServerLevel level,Bee bee){
        ApiaryHiveVisitors.get(level).observe(bee);
    }

    static CompoundTag bondIdentity(Bee bee){
        var identity=new CompoundTag();
        var data=bee.getPersistentData();
        for(var key:List.of(OWNER,ID,WORKER))if(data.read(key, net.minecraft.core.UUIDUtil.CODEC).isPresent())identity.store(key, net.minecraft.core.UUIDUtil.CODEC,data.read(key, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        return identity;
    }

    private static boolean wildCandidate(Bee bee){
        return bee.isAlive()&&!bee.getPersistentData().read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()
            &&!bee.isAngry()&&!bee.hasStung()&&!bee.isInLove();
    }

    private static boolean canFeed(ServerLevel level,Villager worker,Bee bee,AABB area){
        return area.contains(bee.position())&&visible(level,worker,bee.getEyePosition(),null);
    }

    private static void domesticate(ServerLevel level,EmploymentData.Station station,Villager worker,Bee bee,ItemStack flowers,AABB area){
        show(worker,flowers);
        worker.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,bee.getEyePosition());
        if(!area.expandTowards(0,-1,0).contains(worker.position())){
            FarmerLogistics.stayInField(level,station,worker);
            return;
        }
        worker.getNavigation().stop();
        if(!canFeed(level,worker,bee,area))return;
        var data=bee.getPersistentData();
        if(data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()||beeCount(station)>=capacity(level,station))return;
        if(!IndustrialWork.allowed(level,station,worker,bee.blockPosition(),bee,"apiary_tame")){
            blocked(level,station,worker,"interaction_protected");
            return;
        }
        var attempt=data.getCompoundOrEmpty(ATTEMPT);
        if(!attempt.read("station", net.minecraft.core.UUIDUtil.CODEC).isPresent()||!station.id.equals(attempt.read("station", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())){
            attempt=new CompoundTag();
            attempt.store("station", net.minecraft.core.UUIDUtil.CODEC,station.id);
            attempt.putInt("remaining",1+bee.getRandom().nextInt(5));
        }
        flowers.shrink(1);
        if(TRACE)com.mojang.logging.LogUtils.getLogger().info("Apiary worker={} fed bee={} remaining={} bound={}",
            worker.getUUID(),bee.getUUID(),attempt.getIntOr("remaining", 0)-1,attempt.getIntOr("remaining", 0)<=1);
        FLOWER_SWINGS.put(worker,level.getGameTime()+8);
        int remaining=attempt.getIntOr("remaining", 0)-1;
        worker.getNavigation().stop();
        worker.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,bee.getEyePosition());
        worker.swing(InteractionHand.MAIN_HAND);
        if(remaining<=0){
            ApiaryBeeFlight.finishLure(bee);
            bind(level,station,bee);
            clearWorkerAnger(bee,worker);
            data.remove(ATTEMPT);
            IndustrialRules.progress(level,station);
        }else{
            attempt.putInt("remaining",remaining);
            data.put(ATTEMPT,attempt);
        }
        level.sendParticles(ParticleTypes.HEART,bee.getX(),bee.getY()+bee.getBbHeight()+.22,bee.getZ(),
            remaining<=0?3:1,.18,.12,.18,0);
        station.setChanged();
    }

    private static boolean breed(ServerLevel level,EmploymentData.Station station,Villager worker,List<Bee> bees,ItemStack flowers,List<BlockPos> hives){
        long now=level.getGameTime();
        if(station.industry.getLongOr("apiary_breed_until", 0L)>now||flowers.getCount()<2
                ||beeCount(station)>=breedingCapacity(level,station,hives))return false;
        var parents=bees.stream().filter(bee->owned(bee.getPersistentData(),station)
            &&bee.getAge()==0&&bee.canFallInLove()&&!bee.isAngry()&&!bee.hasStung())
            .sorted(Comparator.comparingDouble(worker::distanceToSqr)).toList();
        var pair=parents.stream().flatMap(first->parents.stream().filter(second->second!=first
            &&first.distanceToSqr(second)<=16).map(second->List.of(first,second))).findFirst().orElse(List.of());
        if(pair.isEmpty())return false;
        show(worker,flowers);
        for(var bee:pair){
            if(!visible(level,worker,bee.getEyePosition(),null)){
                return approachInside(worker,bee.blockPosition(),IndustrialWork.area(level,station).expandTowards(0,-1,0));
            }
            if(!IndustrialWork.allowed(level,station,worker,bee.blockPosition(),bee,"apiary_breed"))return false;
        }
        var attempt=UUID.randomUUID();
        for(var bee:pair){
            bee.getPersistentData().store(BREED, net.minecraft.core.UUIDUtil.CODEC,attempt);
            bee.setInLove(null);
        }
        flowers.shrink(2);
        FLOWER_SWINGS.put(worker,now+8);
        worker.getNavigation().stop();
        worker.swing(InteractionHand.MAIN_HAND);
        station.industry.putLong("apiary_breed_until",now+600);
        station.industry.store("apiary_breed_pair", net.minecraft.core.UUIDUtil.CODEC,attempt);
        station.setChanged();
        return true;
    }

    private static boolean approachInside(Villager worker,BlockPos target,AABB bounds){
        var path=worker.getNavigation().createPath(target,1);
        if(path==null||!path.canReach())return false;
        for(int i=0;i<path.getNodeCount();i++){
            if(!bounds.contains(Vec3.atBottomCenterOf(path.getNode(i).asBlockPos())))return false;
        }
        return worker.getNavigation().moveTo(path,Employment.WORK_SPEED);
    }

    static boolean visible(ServerLevel level,Villager worker,Vec3 target,BlockPos block){
        return hasView(level,worker,worker.getEyePosition(),target,block);
    }

    private static boolean hasView(ServerLevel level,Villager worker,Vec3 eyes,Vec3 target,BlockPos block){
        if(eyes.distanceToSqr(target)>9)return false;
        var hit=level.clip(new ClipContext(eyes,target,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,worker));
        return hit.getType()==HitResult.Type.MISS||block!=null&&block.equals(hit.getBlockPos());
    }

    private static void show(Villager worker,ItemStack stack){
        var display=stack.copy();
        if(!display.isEmpty())display.setCount(1);
        if(ItemStack.matches(worker.getMainHandItem(),display))return;
        worker.setItemSlot(EquipmentSlot.MAINHAND,display);
        worker.setDropChance(EquipmentSlot.MAINHAND,0);
    }

    private static int reservedBirth(ServerLevel level,EmploymentData.Station station){
        return station.industry.getLongOr("apiary_breed_until", 0L)>level.getGameTime()?1:0;
    }

    static int hiveCapacity(ServerLevel level,EmploymentData.Station station){
        return Math.min(IndustrialRules.level(level,station),1+(IndustrialRules.size(level,station)-IndustrialRules.minimumSize(Profession.BEEKEEPER))/2);
    }

    public static String populationLabel(ServerLevel level, EmploymentData.Station station) {
        return "Abelhas "+beeCount(station)+"/"+capacity(level,station);
    }

    private static int capacity(ServerLevel level,EmploymentData.Station station){return 3*hiveCapacity(level,station);}

    private static int breedingCapacity(ServerLevel level,EmploymentData.Station station,List<BlockPos> hives){
        int capacity=0;
        for(var pos:hives){
            if(!level.hasChunkAt(pos)||!(level.getBlockEntity(pos) instanceof BeehiveBlockEntity hive))continue;
            int otherOccupants=0;
            for(var occupant:occupants(hive)){
                var data=KraftEntityMetadata.storedData(occupant.entityData().getUnsafe());
                if(!owned(data,station))otherOccupants++;
            }
            capacity+=Math.max(0,3-otherOccupants);
        }
        return Math.min(capacity,capacity(level,station));
    }

    private static boolean birthHasRoom(ServerLevel level,EmploymentData.Station station){
        return beeCount(station)<breedingCapacity(level,station,
            registeredHives(level,station,IndustrialWork.area(level,station)));
    }

    // Legacy registry entries are booleans. A long in the same entry records a known habitual hive.
    public static void recordHive(ServerLevel level,CompoundTag data,BlockPos pos){
        if(pos==null||!data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent())return;
        var station=EmploymentData.get(level).station(data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        if(!owned(data,station)||!station.dimension.equals(level.dimension()))return;
        var roster=station.industry.getCompoundOrEmpty(BEES);
        String id=data.read(ID, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().toString();
        if(!IndustrialWork.area(level,station).contains(Vec3.atCenterOf(pos))
                ||level.hasChunkAt(pos)&&!(level.getBlockEntity(pos) instanceof BeehiveBlockEntity)){
            if(br.com.kraftcity.persistence.NbtTypes.contains(roster, id, Tag.TAG_LONG)&&roster.getLongOr(id, 0L)==pos.asLong()){
                roster.putBoolean(id,true);
                station.setChanged();
            }
        }else if(!br.com.kraftcity.persistence.NbtTypes.contains(roster, id, Tag.TAG_LONG)||roster.getLongOr(id, 0L)!=pos.asLong()){
            roster.putLong(id,pos.asLong());
            station.setChanged();
        }
    }

    static boolean allHome(ServerLevel level,EmploymentData.Station station,BeehiveBlockEntity hive){
        var present=new java.util.HashSet<String>();
        for(var occupant:occupants(hive)){
            var data=KraftEntityMetadata.storedData(occupant.entityData().getUnsafe());
            if(owned(data,station))present.add(data.read(ID, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().toString());
        }
        var roster=station.industry.getCompoundOrEmpty(BEES);
        long pos=hive.getBlockPos().asLong();
        for(var id:roster.keySet()){
            if(br.com.kraftcity.persistence.NbtTypes.contains(roster, id, Tag.TAG_LONG)&&roster.getLongOr(id, 0L)==pos&&!present.contains(id))return false;
        }
        return level.getEntitiesOfClass(Bee.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(hive.getBlockPos())).inflate(48),
            bee->bee.isAlive()&&hive.getBlockPos().equals(bee.getHivePos())&&owned(bee.getPersistentData(),station)).isEmpty();
    }

    public static boolean canKeepHive(ServerLevel level,Bee bee,BlockPos pos){
        var area=territory(level,bee);
        return area==null||area.contains(Vec3.atCenterOf(pos));
    }

    public static boolean canDiscoverHive(ServerLevel level,Bee bee,BlockPos pos){
        var station=owner(level,bee);
        if(!owned(bee.getPersistentData(),station))return true;
        if(!station.dimension.equals(level.dimension())||!IndustrialWork.area(level,station).contains(Vec3.atCenterOf(pos)))return false;
        if(station.industry.getListOrEmpty(HIVES).contains(LongTag.valueOf(pos.asLong())))return true;
        var roster=station.industry.getCompoundOrEmpty(BEES);
        String id=bee.getPersistentData().read(ID, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().toString();
        return br.com.kraftcity.persistence.NbtTypes.contains(roster, id, Tag.TAG_LONG)&&roster.getLongOr(id, 0L)==pos.asLong();
    }

    public static boolean holdHiveOccupant(ServerLevel level,BlockPos pos,CompoundTag data){
        if(!data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent())return false;
        var station=EmploymentData.get(level).station(data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        if(!owned(data,station)||!station.dimension.equals(level.dimension())||!ApiaryHiveStock.hasVacancy(station)
                ||!IndustrialWork.area(level,station).contains(Vec3.atCenterOf(pos)))return false;
        var registered=station.industry.getListOrEmpty(HIVES);
        return registered.size()>=hiveCapacity(level,station)&&!registered.contains(LongTag.valueOf(pos.asLong()))
            &&ApiaryHiveStock.belongsHere(level,station,pos)
            &&level.getEntity(station.worker) instanceof Villager worker&&worker.isAlive()&&!worker.isNoAi()
            &&EventHooks.canEntityGrief(level,worker);
    }
    private static int beeCount(EmploymentData.Station station){return station.industry.getCompoundOrEmpty(BEES).size();}
    private static void prepareColony(EmploymentData.Station station){
        if(station.industry.read(COLONY, net.minecraft.core.UUIDUtil.CODEC).isPresent()&&station.industry.read(COLONY, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(station.worker))return;
        boolean knownLegacyOwner=!station.industry.read(COLONY, net.minecraft.core.UUIDUtil.CODEC).isPresent()&&station.worker!=null
            &&station.industry.read("apiary_worker", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&station.worker.equals(station.industry.read("apiary_worker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())
            &&br.com.kraftcity.employment.Employment.epoch(station)==1;
        if(!knownLegacyOwner)clearColony(station);
        if(station.worker!=null)station.industry.store(COLONY, net.minecraft.core.UUIDUtil.CODEC,station.worker);
        station.setChanged();
    }

    private static void clearColony(EmploymentData.Station station){
        station.industry.remove(COLONY);
        station.industry.remove(BEES);
        station.industry.remove(ARCHIVED_BEES);
        station.industry.remove("apiary_protected_until");
        station.industry.remove("apiary_breed_until");
        station.industry.remove("apiary_breed_pair");
        station.setChanged();
    }

    /** A release ends this contract. Vanilla zombification retains the assigned worker UUID. */
    public static void releaseColony(ServerLevel level,EmploymentData.Station station){
        clearColony(station);
        for(var world:level.getServer().getAllLevels()){
            for(var entity:world.getAllEntities()){
                if(entity instanceof Bee bee&&bee.getPersistentData().read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()
                        &&station.id.equals(bee.getPersistentData().read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow())){
                    clearBond(bee.getPersistentData());
                    ((ApiaryBeeAppearance)bee).kraftcity$setBonded(false);
                }
            }
        }
    }

    private static void clearBond(CompoundTag data){
        for(var key:List.of(OWNER,ID,WORKER,BREED,POLLINATE_AFTER))data.remove(key);
    }

    private static boolean owned(CompoundTag data,EmploymentData.Station station){
        return station!=null&&station.active&&station.worker!=null&&data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()
            &&station.id.equals(data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow())&&data.read(ID, net.minecraft.core.UUIDUtil.CODEC).isPresent()
            &&(!data.read(WORKER, net.minecraft.core.UUIDUtil.CODEC).isPresent()||station.worker.equals(data.read(WORKER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow()))
            &&station.industry.getCompoundOrEmpty(BEES).contains(data.read(ID, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().toString());
    }

    /** Also normalizes legacy or ended contracts when they are encountered inside a hive. */
    public static boolean reconcileStoredBond(ServerLevel level,CompoundTag data){
        if(!data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()||!data.read(ID, net.minecraft.core.UUIDUtil.CODEC).isPresent())return false;
        var station=EmploymentData.get(level).station(data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        if(station!=null&&station.worker!=null)prepareColony(station);
        if(owned(data,station)){
            data.store(WORKER, net.minecraft.core.UUIDUtil.CODEC,station.worker);
            return true;
        }
        if(station==null||!station.active||station.worker==null
                ||data.read(WORKER, net.minecraft.core.UUIDUtil.CODEC).isPresent()&&!station.worker.equals(data.read(WORKER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow())
                ||!station.industry.getCompoundOrEmpty(ARCHIVED_BEES).contains(data.read(ID, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().toString()))
            clearBond(data);
        return false;
    }

    private static void syncBond(ServerLevel level,Bee bee){
        var data=bee.getPersistentData();
        boolean bonded=reconcileStoredBond(level,data);
        if(bonded)recordHive(level,data,bee.getHivePos());
        ((ApiaryBeeAppearance)bee).kraftcity$setBonded(bonded);
        ApiaryHiveVisitors.get(level).observe(bee);
    }

    private static void bind(ServerLevel level,EmploymentData.Station station,Bee bee){
        var data=bee.getPersistentData();
        if(!data.read(ID, net.minecraft.core.UUIDUtil.CODEC).isPresent())data.store(ID, net.minecraft.core.UUIDUtil.CODEC,UUID.randomUUID());
        prepareColony(station);
        data.store(OWNER, net.minecraft.core.UUIDUtil.CODEC,station.id);
        data.store(WORKER, net.minecraft.core.UUIDUtil.CODEC,station.worker);
        var bees=station.industry.getCompoundOrEmpty(BEES);
        bees.putBoolean(data.read(ID, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().toString(),true);
        ((ApiaryBeeAppearance)bee).kraftcity$setBonded(true);
        station.industry.put(BEES,bees);
        recordHive(level,data,bee.getHivePos());
        ApiaryHiveVisitors.get(level).observe(bee);
        station.setChanged();
    }

    private static EmploymentData.Station owner(ServerLevel level,Bee bee){
        var data=bee.getPersistentData();
        return data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()?EmploymentData.get(level).station(data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow()):null;
    }

    static boolean protectedFromWolves(ServerLevel level, Bee bee) {
        var station = owner(level, bee);
        return station != null && station.profession == Profession.BEEKEEPER && station.at(level, station.pos)
                && owned(bee.getPersistentData(), station)
                && IndustrialWork.area(level, station).intersects(bee.getBoundingBox());
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void onNeoOnBirth(BabyEntitySpawnEvent event) {
        if (onBirth(event)) event.setCanceled(true);
    }

    public static boolean onBirth(BabyEntitySpawnEvent event){
        if(!(event.getParentA() instanceof Bee first)||!(event.getParentB() instanceof Bee second)
            ||!(event.getChild() instanceof Bee child)||!(first.level() instanceof ServerLevel level))return false;
        var station=owner(level,first);
        var a=first.getPersistentData();
        var b=second.getPersistentData();
        if(station==null||!station.active||station.worker==null||!owned(a,station)||!owned(b,station)
            ||!a.read(BREED, net.minecraft.core.UUIDUtil.CODEC).isPresent()||!b.read(BREED, net.minecraft.core.UUIDUtil.CODEC).isPresent()||!a.read(BREED, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(b.read(BREED, net.minecraft.core.UUIDUtil.CODEC).orElseThrow()))return false;
        var pair=a.read(BREED, net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
        a.remove(BREED);
        b.remove(BREED);
        if(station.industry.read("apiary_breed_pair", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&!pair.equals(station.industry.read("apiary_breed_pair", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())
            ||!birthHasRoom(level,station)){
            return true;
        }
        child.getPersistentData().store("KCApiaryNewborn", net.minecraft.core.UUIDUtil.CODEC,station.id);
        return false;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void onJoin(EntityJoinLevelEvent event){
        if(!(event.getEntity() instanceof Bee bee)||!(event.getLevel() instanceof ServerLevel level))return;
        ApiaryBeeFlight.install(bee);
        syncBond(level,bee);
        restoreArchivedBond(level,owner(level,bee),bee);
        var data=bee.getPersistentData();
        if(!data.read("KCApiaryNewborn", net.minecraft.core.UUIDUtil.CODEC).isPresent())return;
        var station=EmploymentData.get(level).station(data.read("KCApiaryNewborn", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        data.remove("KCApiaryNewborn");
        if(station!=null&&station.active&&station.worker!=null&&station.dimension.equals(level.dimension())
            &&birthHasRoom(level,station)){
            station.industry.remove("apiary_breed_until");
            station.industry.remove("apiary_breed_pair");
            bind(level,station,bee);
            IndustrialRules.progress(level,station);
        }
    }

    private static void restoreArchivedBond(ServerLevel level,EmploymentData.Station station,Bee bee){
        var data=bee.getPersistentData();
        if(station==null||!station.active||station.worker==null||!station.dimension.equals(level.dimension())
                ||!data.read(ID, net.minecraft.core.UUIDUtil.CODEC).isPresent()||data.read(WORKER, net.minecraft.core.UUIDUtil.CODEC).isPresent()&&!station.worker.equals(data.read(WORKER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow()))return;
        var archived=station.industry.getCompoundOrEmpty(ARCHIVED_BEES);
        var id=data.read(ID, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().toString();
        if(!archived.contains(id)||beeCount(station)+reservedBirth(level,station)>=capacity(level,station))return;
        archived.remove(id);
        bind(level,station,bee);
    }

    @SubscribeEvent
    public static void onLeave(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event){
        if(!(event.getEntity() instanceof Bee bee)||!(event.getLevel() instanceof ServerLevel level))return;
        var index=ApiaryHiveVisitors.get(level);
        if(bee.getRemovalReason()==net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK)
            index.observe(bee);
        else index.forget(bee.getUUID());
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event){
        if(!(event.getEntity() instanceof Bee bee)||!(bee.level() instanceof ServerLevel level))return;
        ApiaryHiveVisitors.get(level).forget(bee.getUUID());
        var station=owner(level,bee);
        if(station==null||!owned(bee.getPersistentData(),station))return;
        station.industry.getCompoundOrEmpty(BEES).remove(bee.getPersistentData().read(ID, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().toString());
        station.setChanged();
    }

    static AABB territory(ServerLevel level,Bee bee){
        var station=owner(level,bee);
        return station!=null&&station.active&&station.dimension.equals(level.dimension())
            &&owned(bee.getPersistentData(),station)?IndustrialWork.area(level,station):null;
    }

    private static void clearWorkerAnger(Bee bee,Villager worker){
        if(bee.getTarget()==worker)bee.setTarget(null);
        if(bee.getPersistentAngerTarget()!=null && bee.getPersistentAngerTarget().getUUID().equals(worker.getUUID())){
            bee.setPersistentAngerTarget(null);
            bee.setPersistentAngerEndTime(0);
        }
        if(bee.getLastHurtByMob()==worker)bee.setLastHurtByMob(null);
    }

    private static boolean protectedWorker(Bee bee,net.minecraft.world.entity.LivingEntity target){
        if(!(target instanceof Villager worker)||!(bee.level() instanceof ServerLevel level))return false;
        var station=owner(level,bee);
        return station!=null&&station.active&&worker.getUUID().equals(station.worker)
            &&owned(bee.getPersistentData(),station)
            &&station.industry.getLongOr("apiary_protected_until", 0L)>level.getGameTime();
    }

    @SubscribeEvent
    public static void onNeoPreventRetargeting(LivingChangeTargetEvent event) {
        if (preventRetargeting(event)) event.setCanceled(true);
    }

    public static boolean preventRetargeting(LivingChangeTargetEvent event){
        return event.getEntity() instanceof Bee bee&&protectedWorker(bee,event.getNewAboutToBeSetTarget());
    }

    @SubscribeEvent
    public static void onNeoPreventSting(LivingIncomingDamageEvent event) {
        if (preventSting(event)) event.setCanceled(true);
    }

    public static boolean preventSting(LivingIncomingDamageEvent event){
        return event.getSource().getEntity() instanceof Bee bee&&protectedWorker(bee,event.getEntity());
    }

    @SubscribeEvent
    public static void guide(net.neoforged.neoforge.event.tick.EntityTickEvent.Post event){
        if(!(event.getEntity() instanceof Bee bee)||!(bee.level() instanceof ServerLevel level))return;
        var anger=bee.getPersistentAngerTarget();
        var target=anger!=null&&anger.getEntity(level,net.minecraft.world.entity.LivingEntity.class) instanceof Villager worker?worker:bee.getTarget();
        if(protectedWorker(bee,target))clearWorkerAnger(bee,(Villager)target);
        if(bee.tickCount%20==0&&bee.getPersistentData().read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()){
            syncBond(level,bee);
            restoreArchivedBond(level,owner(level,bee),bee);
        }
        var area=territory(level,bee);
        if(area==null)return;
        ApiaryBeeFlight.guide(level,bee,area);

    }

    private ApiaryWork(){}
}
