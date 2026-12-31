package br.com.kraftcity.employment;

import br.com.kraftcity.persistence.ItemMetadata;
import br.com.kraftcity.compat.BlockInteraction;
import br.com.kraftcity.military.MilitaryRole;
import br.com.kraftcity.workforce.*;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.npc.villager.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;

/** All mutations run on the server thread; no client price/identity is trusted. */
public final class Employment {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    /** Base speed used by the vanilla Villager work, idle and rest behavior packages. */
    public static final double WALK_SPEED = 0.5;
    public static final double WORK_SPEED = 0.8;
    public static final double PANIC_SPEED = WALK_SPEED * 1.5;
    static final ThreadLocal<Boolean> CONVERTING=ThreadLocal.withInitial(()->false);
    private Employment(){}
    public static boolean eligible(ServerLevel level,Villager v){
        var home=ResidenceData.get(level).owner(v.getUUID());
        return v.isAlive()&&!v.isBaby()&&v.level()==level&&home!=null&&home.dimension.equals(level.dimension())
                &&(!level.hasChunkAt(home.pos)||level.getBlockEntity(home.pos) instanceof br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)
                &&v.getVillagerData().profession().is(VillagerProfession.NONE)
                &&WorkforceData.get(level).worker(v.getUUID()).map(w->w.inventory().isEmpty()).orElse(true)
                &&EmploymentData.get(level).assigned(v.getUUID())==null;
    }
    public static List<Villager> candidates(ServerLevel level){
        var out=new ArrayList<Villager>();for(var home:ResidenceData.get(level).homes())
            if(home.dimension.equals(level.dimension()))for(UUID id:home.residents)
                if(level.getEntity(id) instanceof Villager v&&eligible(level,v))out.add(v);
        out.sort(Comparator.comparing(v->v.getUUID().toString()));return out;
    }
    public static boolean active(Villager v){
        return v.level() instanceof ServerLevel level&&EmploymentData.get(level).assigned(v.getUUID())!=null;
    }
    private static final Map<Villager,Long> FLEE_UNTIL=new WeakHashMap<>();
    private static final Map<Villager,Long> NEXT_ESCAPE_ROUTE=new WeakHashMap<>();
    private static final Map<Villager,br.com.residenciasaldeoes.VillagerResidenceEvents.Refuge> REFUGES=new WeakHashMap<>();

    private record EscapeDetour(BlockPos waypoint, int side) {}
    private static final Map<Villager,EscapeDetour> ESCAPE_DETOURS=new WeakHashMap<>();

    public static boolean fleeing(Villager v){
        return FLEE_UNTIL.getOrDefault(v,Long.MIN_VALUE)>v.level().getGameTime();
    }

    static void flee(ServerLevel level,Villager v){
        if(v.tickCount%5!=0||v.isNoAi()||v.isPassenger()&&!br.com.kraftcity.military.MilitaryMount.controlsResident(v))return;
        var station=EmploymentData.get(level).assigned(v.getUUID());
        var homes=ResidenceData.get(level);
        var home=homes.owner(v.getUUID());
        if(station==null&&home==null)return;
        boolean soldier=br.com.kraftcity.military.Military.military(station);
        boolean unprepared=soldier&&br.com.kraftcity.military.Military.unpreparedArcher(level,station);
        boolean creepersOnly=soldier&&!unprepared;
        var threats=creepersOnly&&!br.com.kraftcity.military.Military.mustEvadeCreeper(station)
                ?List.<net.minecraft.world.entity.Mob>of():ResidentThreats.nearby(level,v,creepersOnly,station!=null);
        var refuge=REFUGES.get(v);
        var shelter=refuge==null?null:homes.home(level.dimension(),refuge.home());
        long now=level.getGameTime();
        var nav=v.getNavigation();
        if(threats.isEmpty()){
            if (refuge!=null && refuge.ladder() && ResidentialLadderRoute.active(v)) FLEE_UNTIL.put(v,now+35);
            if (fleeing(v)) return;
            if (refuge!=null && home!=null && shelter!=home && shelter!=null && shelter.contains(v.blockPosition())
                    && home.pos.distToCenterSqr(v.position())<=4096) {
                var route=ResidentWorkplaceRoutes.planResidentialApproach(v,home.pos.above(),75);
                if (route!=null && route.canReach() && !ResidentThreats.safePath(v,ResidentThreats.along(level,v,route),route)) {
                    FLEE_UNTIL.put(v,now+25);
                    return;
                }
            }
            if(FLEE_UNTIL.remove(v)!=null){
                NEXT_ESCAPE_ROUTE.remove(v);
                REFUGES.remove(v);
                ESCAPE_DETOURS.remove(v);
                ResidentialLadderRoute.cancelCommute(v);
                clearEscapeMovement(v);
                if (soldier) br.com.kraftcity.military.Military.resumeAfterEscape(station,v);
                if(soldier||station!=null&&!br.com.kraftcity.industry.ProfessionalReturn.pending(station,v))
                    br.com.kraftcity.industry.ProfessionalReturn.completedResidentialTrip(level,v);
            }
            return;
        }
        boolean starting=!FLEE_UNTIL.containsKey(v);
        FLEE_UNTIL.put(v,now+35);
        var threat=threats.getFirst();
        boolean urgent=br.com.kraftcity.military.MilitaryHostility.creeper(threat);
        if(starting){
            if(br.com.kraftcity.industry.FarmerLogistics.ending(v))
                br.com.kraftcity.industry.FarmerLogistics.cancelClosingForDanger(level,v);
            br.com.kraftcity.industry.FarmerLogistics.release(v);
            br.com.residenciasaldeoes.ResidentialMeals.pause(v);
            br.com.residenciasaldeoes.VillagerResidenceEvents.interruptFragmentDelivery(level,v);
            if(soldier)br.com.kraftcity.military.Military.clearTask(v,station);
            if(v.isTrading())v.setTradingPlayer(null);
            if(v.isSleeping())v.stopSleeping();
            ResidentialLadderRoute.cancelCommute(v);
            clearEscapeMovement(v);
        }
        if(v.isInWater()||v.isInLava())return;
        if(v.isPassenger()){
            br.com.kraftcity.military.Military.evadeMounted(level,station,v,threats);
            return;
        }
        if (refuge!=null&&refuge.ladder()&&ResidentialLadderRoute.active(v)) {
            if (ResidentialLadderRoute.safeEscapeAccess(v,step->threats.stream().allMatch(enemy->ResidentThreats.safeStep(v,enemy,step)))
                    && (shelter!=null && threats.stream().noneMatch(enemy->shelter.contains(enemy.blockPosition())))) return;
            ResidentialLadderRoute.cancelDelivery(v);
            clearEscapeMovement(v);
        }
        if (br.com.residenciasaldeoes.VillagerResidenceEvents.sheltered(level,v,shelter,threats)) {
            if(!nav.isDone())clearEscapeMovement(v);
            return;
        }
        boolean moving=!nav.isDone()&&ResidentThreats.safePath(v,threats,nav.getPath());
        if(!moving&&!nav.isDone())clearEscapeMovement(v);
        if(!starting&&now<NEXT_ESCAPE_ROUTE.getOrDefault(v,0L))return;
        NEXT_ESCAPE_ROUTE.put(v,now+(moving?25:15));

        var detour=ESCAPE_DETOURS.get(v);
        if (moving && refuge!=null && shelter!=null
                && (shelter.contains(nav.getTargetPos()) || detour!=null && detour.waypoint().equals(nav.getTargetPos()))
                && threats.stream().noneMatch(mob->shelter.contains(mob.blockPosition()))
                && ResidentThreats.safePath(v,ResidentThreats.along(level,v,nav.getPath()),nav.getPath())) {
            if (detour==null || !detour.waypoint().equals(nav.getTargetPos()))
                tryRangedDetour(level,v,threats,nav.getPath());
            return;
        }
        if(!urgent||v.distanceToSqr(threat)>=25){
            var safe=br.com.residenciasaldeoes.VillagerResidenceEvents.findRefuge(level,v,threats,false);
            if (safe!=null && (!safe.ladder() || ResidentialLadderRoute.startDelivery(level,v,safe.destination(),PANIC_SPEED,
                    escapeLadderSafety(level,v,threats)))) {
                REFUGES.put(v,safe);
                if (safe.path()!=null) {
                    if (!tryRangedDetour(level,v,threats,safe.path())) nav.moveTo(safe.path(),PANIC_SPEED);
                } else if (!safe.ladder()) clearEscapeMovement(v);
                return;
            }
        }
        if(moving)return;
        REFUGES.remove(v);
        ESCAPE_DETOURS.remove(v);
        var bounds=home!=null&&home.dimension.equals(level.dimension())
            && home.bounds().contains(v.position())?home.bounds():null;
        if(bounds==null&&station!=null&&station.sector==Profession.Sector.INDUSTRIAL
                &&br.com.kraftcity.industry.IndustrialWork.day(level)){
            var work=br.com.kraftcity.industry.IndustrialWork.area(level,station);
            if(work.contains(v.position().add(0,.125,0)))bounds=work;
        }
        if(!urgent&&bounds!=null&&boundedEscape(level,v,threats,bounds))return;
        if (threat instanceof net.minecraft.world.entity.monster.RangedAttackMob && threat.getTarget()==v) {
            var delta=v.position().subtract(threat.position()).multiply(1,0,1).normalize();
            int side=((now/15+v.getId())&1)==0?1:-1;
            var deviation=new net.minecraft.world.phys.Vec3(-delta.z*side,0,delta.x*side);
            var goal=BlockPos.containing(v.position().add(delta.scale(6)).add(deviation.scale(3)));
            var path=nav.createPath(goal,0);
            if(ResidentThreats.safePath(v,threats,path)
                    &&br.com.residenciasaldeoes.VillagerResidenceEvents.safeShelterPath(level,v,path)
                    &&nav.moveTo(path,PANIC_SPEED))return;
        }
        for(int attempt=0;attempt<4;attempt++){
            var away=net.minecraft.world.entity.ai.util.DefaultRandomPos.getPosAway(v,12,5,threat.position());
            if(away==null||threat.distanceToSqr(away)<=v.distanceToSqr(threat))continue;
            var path=nav.createPath(BlockPos.containing(away),0);
            if(ResidentThreats.safePath(v,threats,path)
                    &&br.com.residenciasaldeoes.VillagerResidenceEvents.safeShelterPath(level,v,path)
                    &&nav.moveTo(path,PANIC_SPEED))return;
        }
    }

    private static boolean tryRangedDetour(ServerLevel level,Villager resident,
            List<? extends net.minecraft.world.entity.Mob> threats,net.minecraft.world.level.pathfinder.Path route) {
        var shooter=threats.stream().filter(enemy -> enemy instanceof net.minecraft.world.entity.monster.RangedAttackMob
                && enemy.getTarget()==resident && enemy.hasLineOfSight(resident)).findFirst().orElse(null);
        int remaining=route.getNodeCount()-route.getNextNodeIndex();
        if (shooter==null || !resident.onGround() || remaining<4) return false;
        var crossing=route.getNode(route.getNextNodeIndex()+Math.min(3,remaining-2)).asBlockPos();
        if (crossing.getY()!=resident.getBlockY()) return false;
        var forward=net.minecraft.world.phys.Vec3.atBottomCenterOf(crossing).subtract(resident.position());
        if (forward.horizontalDistanceSqr()<2.25) return false;
        var direction=net.minecraft.core.Direction.getApproximateNearest(forward.x,0,forward.z).getClockWise();
        var previous=ESCAPE_DETOURS.get(resident);
        int side=previous==null ? (resident.getId()%2==0?1:-1) : -previous.side();
        var waypoint=crossing.relative(direction,side);
        if (!level.hasChunkAt(waypoint) || !level.getBlockState(waypoint).isAir()
                || !level.getBlockState(waypoint.above()).isAir()
                || !level.getBlockState(waypoint.below()).isFaceSturdy(level,waypoint.below(),net.minecraft.core.Direction.UP))
            return false;
        var path=resident.getNavigation().createPath(waypoint,0);
        if (!ResidentThreats.safePath(resident,threats,path) || path.getNodeCount()>6
                || !br.com.residenciasaldeoes.VillagerResidenceEvents.safeShelterPath(level,resident,path)
                || !ResidentThreats.safePath(resident,ResidentThreats.along(level,resident,path),path)
                || !resident.getNavigation().moveTo(path,PANIC_SPEED)) return false;
        ESCAPE_DETOURS.put(resident,new EscapeDetour(waypoint,side));
        return true;
    }

    private static java.util.function.Predicate<BlockPos> escapeLadderSafety(
            ServerLevel level,Villager resident,List<? extends net.minecraft.world.entity.LivingEntity> threats) {
        var workerId=resident.getUUID();
        var enemies=threats.stream().map(net.minecraft.world.entity.Entity::getUUID).toList();
        return step -> level.getEntity(workerId) instanceof Villager worker
                && enemies.stream().map(level::getEntity).noneMatch(enemy ->
                    enemy instanceof net.minecraft.world.entity.LivingEntity danger && danger.isAlive()
                            && !ResidentThreats.safeStep(worker,danger,step));
    }

    static boolean tickEscapeLadder(ServerLevel level,Villager resident) {
        var refuge=REFUGES.get(resident);
        return refuge!=null && refuge.ladder() && fleeing(resident)
                && ResidentialLadderRoute.tickDelivery(level,resident,PANIC_SPEED);
    }

    private static void clearEscapeMovement(Villager worker){
        worker.getNavigation().stop();
        worker.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        worker.getBrain().eraseMemory(MemoryModuleType.PATH);
        worker.getMoveControl().setWantedPosition(worker.getX(),worker.getY(),worker.getZ(),0);
        worker.setSpeed(0);
    }

    private static boolean within(net.minecraft.world.level.pathfinder.Path path,net.minecraft.world.phys.AABB bounds){
        if(path==null||!path.canReach())return false;
        for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++)
            if(!bounds.contains(net.minecraft.world.phys.Vec3.atBottomCenterOf(path.getNode(i).asBlockPos())))return false;
        return true;
    }

    private static boolean boundedEscape(ServerLevel level,Villager worker,List<? extends net.minecraft.world.entity.LivingEntity> threats,
                                      net.minecraft.world.phys.AABB bounds){
        var origin=worker.blockPosition();
        var candidates=new ArrayList<BlockPos>();
        var interior=bounds.deflate(.85,0,.85);
        for(var at:BlockPos.betweenClosed(origin.offset(-7,-1,-7),origin.offset(7,1,7))){
            var feet=net.minecraft.world.phys.Vec3.atBottomCenterOf(at);
            if(!interior.contains(feet)||!level.hasChunkAt(at)||!level.getFluidState(at).isEmpty()
                ||!level.noCollision(worker,worker.getBoundingBox().move(feet.subtract(worker.position())))
                ||level.getBlockState(at.below()).getCollisionShape(level,at.below()).isEmpty())continue;
            candidates.add(at.immutable());
        }
        candidates.sort(Comparator.<BlockPos>comparingDouble(at->threats.stream().mapToDouble(threat->threat.distanceToSqr(net.minecraft.world.phys.Vec3.atBottomCenterOf(at))).min().orElse(0)).reversed());
        var nav=worker.getNavigation();
        for(int i=0;i<Math.min(20,candidates.size());i++){
            var path=nav.createPath(candidates.get(i),0);
            if(within(path,bounds)&&!path.getTarget().equals(origin)&&ResidentThreats.safePath(worker,threats,path)
                    &&nav.moveTo(path,PANIC_SPEED))return true;
        }
        return false;
    }

    static void dropWorkstation(ServerLevel level,EmploymentData.Station station){
        if(!station.active)return;
        // Unassign while the station still owns its inventory so carried ingredients are returned.
        for(var worker:station.workers())release(level,worker,"posto destruído");
        station.setActive(false);
        EmploymentData.get(level).remove(station.id);
        for(int slot=0;slot<station.getContainerSize();slot++){
            var stack=station.removeItemNoUpdate(slot);
            if(!stack.isEmpty())Containers.dropItemStack(level,station.pos.getX(),station.pos.getY(),station.pos.getZ(),stack);
        }
        Containers.dropContents(level,station.pos,station.equipment);
        station.equipment.clearContent();
        int buckets=station.commerce.getListOrEmpty("empty_bucket_returns").size();
        while(buckets>0){
            int count=Math.min(buckets,Items.BUCKET.getDefaultInstance().getMaxStackSize());
            net.minecraft.world.level.block.Block.popResource(level,station.pos,new ItemStack(Items.BUCKET,count));
            buckets-=count;
        }
        for(String key:java.util.List.of("butcher_planks","butcher_sticks","butcher_fences","butcher_gate")){
            var stock=br.com.kraftcity.persistence.ItemStackNbt.read(station.industry.getCompoundOrEmpty(key));
            if(!stock.isEmpty())net.minecraft.world.level.block.Block.popResource(level,station.pos,stock);
        }
        for(var part:br.com.kraftcity.industry.ButcherWork.reservedFencePieces(station))
            net.minecraft.world.level.block.Block.popResource(level,station.pos,part);
        var foodInTransit=br.com.kraftcity.industry.ButcherWork.reservedFoodInTransit(station);
        if(!foodInTransit.isEmpty())net.minecraft.world.level.block.Block.popResource(level,station.pos,foodInTransit);
        for(var item:station.industry.getListOrEmpty("husbandry_retired_stock")){
            var stock=br.com.kraftcity.persistence.ItemStackNbt.read((net.minecraft.nbt.CompoundTag)item);
            if(!stock.isEmpty())net.minecraft.world.level.block.Block.popResource(level,station.pos,stock);
        }
        var remainingFence=br.com.kraftcity.industry.ButcherWork.remainingFencePieces(level,station);
        if(!remainingFence.isEmpty())net.minecraft.world.level.block.Block.popResource(level,station.pos,remainingFence);
        net.minecraft.world.level.block.Block.popResource(level,station.pos,new ItemStack(WorkModule.generic(station.sector)));
    }

    static boolean pristineIndustrial(EmploymentData.Station station){
        return station.sector==Profession.Sector.INDUSTRIAL&&station.profession==null&&station.worker==null
            &&station.isEmpty()&&station.equipment.isEmpty()&&station.industry.isEmpty()
            &&station.commerce.isEmpty()&&station.military.isEmpty();
    }

    public static void makePortable(ServerLevel level,EmploymentData.Station s){
        if(!s.active)return;
        if(pristineIndustrial(s)){
            s.setActive(false);
            EmploymentData.get(level).remove(s.id);
            net.minecraft.world.level.block.Block.popResource(level,s.pos,new ItemStack(WorkModule.INDUSTRIAL.get()));
            return;
        }
        for(var worker:s.workers())release(level,worker,"posto removido para transporte");
        s.setActive(false);s.setChanged();
        var block=s.profession!=null?WorkModule.PROFESSIONAL.get(s.profession).get():WorkModule.generic(s.sector);
        ItemStack token=new ItemStack(block);ItemMetadata.update(token, tag -> tag.store("KraftCityStation", net.minecraft.core.UUIDUtil.CODEC, s.id));
        token.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, 1);
        ItemEntity item=new ItemEntity(level,s.pos.getX()+.5,s.pos.getY()+.5,s.pos.getZ()+.5,token);
        item.setInvulnerable(true);item.setUnlimitedLifetime();level.addFreshEntity(item);
    }
    public static void reconcile(ServerLevel origin,EmploymentData.Station s){
        if(!s.active)return;
        var level=origin.getServer().getLevel(s.dimension);if(level==null||!workChunkLoaded(level,s.pos))return;
        if(level.getBlockEntity(s.pos) instanceof WorkBlockEntity oldPost&&s.id.equals(oldPost.identity())
                &&oldPost.getBlockState().is(WorkModule.PROFESSIONAL.get(Profession.BREEDER).get())
                &&s.profession==Profession.WOLF_TRAINER&&s.industry.getBooleanOr("legacy_wolf_post", false)){
            var facing=oldPost.getBlockState().getValue(WorkBlock.FACING);
            CONVERTING.set(true);
            try{
                if(!level.setBlock(s.pos,WorkModule.PROFESSIONAL.get(Profession.WOLF_TRAINER).get()
                        .defaultBlockState().setValue(WorkBlock.FACING,facing),3))return;
                if(level.getBlockEntity(s.pos) instanceof WorkBlockEntity converted){
                    converted.bind(s.id);
                    s.industry.remove("legacy_wolf_post");
                    s.setChanged();
                }
            }finally{CONVERTING.remove();}
        }
        var entity=level.getBlockEntity(s.pos);
        if (matchesBlock(level,s)) {
            if (entity==null) return;
            if (entity instanceof WorkBlockEntity pending && !s.id.equals(pending.identity())) {
                recoverIdentity(level,pending);
                if (pending.identity()==null) return;
            }
        }
        if(!(entity instanceof WorkBlockEntity be)||!s.id.equals(be.identity())){
            if(s.sector==Profession.Sector.INDUSTRIAL||s.sector==Profession.Sector.COMMERCIAL)dropWorkstation(level,s);
            else makePortable(level,s);
        }else if(s.profession!=null){
            for(var id:s.workers())if(valid(level,id)&&level.getEntity(id) instanceof Villager worker)
                reconcileWorker(level,s,worker);
        }
    }

    private static boolean matchesBlock(ServerLevel level, EmploymentData.Station station) {
        return level.getBlockState(station.pos).getBlock() instanceof WorkBlock block
                && block.sector==station.sector && block.profession==station.profession;
    }

    private static boolean workChunkLoaded(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4)!=null;
    }

    static EmploymentData.Station recoverIdentity(ServerLevel level, WorkBlockEntity block) {
        var data = EmploymentData.get(level);
        if (block.identity()!=null && data.station(block.identity())!=null) return null;
        var matches = data.stations().stream()
                .filter(station->station.at(level,block.getBlockPos()) && matchesBlock(level,station)).toList();
        if (matches.size()!=1) return null;
        var station = matches.get(0);
        block.bind(station.id);
        LOGGER.info("Recovered workstation identity {} at {} in {}",station.id,station.pos,station.dimension.identifier());
        return station;
    }

    private static void reconcileWorker(ServerLevel level,EmploymentData.Station station,Villager worker){
        if(!matchesBlock(level,station)||EmploymentData.get(level).assigned(worker.getUUID())!=station)return;
        var id=worker.getUUID();
        var workforce=WorkforceData.get(level);
        var profession = career(station);
        if (station.profession == Profession.SOLDIER) workforce.migrateMilitary(id, MilitaryRole.of(station));
        var previous=workforce.worker(id).orElse(null);
        var post=new Workstation(station.profession.id(),station.dimension,station.pos);
        if(previous!=null&&previous.profession().filter(profession::equals).isPresent()
                &&previous.workstation().filter(post::equals).isPresent())return;
        var history=workforce.progress(id,profession);
        int previousLevel=previous!=null&&previous.profession().filter(profession::equals).isPresent()?previous.level():0;
        workforce.put(new WorkerRecord(id,Optional.of(profession),Math.max(1,Math.max(previousLevel,history.level())),
            Optional.of(post),previous==null?Optional.empty():previous.area(),previous==null?List.of():previous.inventory()));
        LOGGER.info("Synchronized {} with the persisted {} workstation at {}",id,profession,station.pos);
        if(station.sector==Profession.Sector.INDUSTRIAL
                &&br.com.kraftcity.industry.IndustrialRules.centeredArea(station.profession)
                &&!br.com.kraftcity.industry.IndustrialWork.area(level,station).contains(worker.position()))
            worker.getPersistentData().putBoolean("KCIndustrialReturnToPost",true);
    }

    public static void release(ServerLevel level,UUID worker){
        release(level,worker,"desligamento solicitado por outro sistema");
    }

    static void release(ServerLevel level,UUID worker,String reason){
        var data=EmploymentData.get(level);
        var assigned=data.assigned(worker);
        if(assigned!=null)LOGGER.info("Released worker {} from {} at {} ({})",worker,assigned.profession,assigned.pos,reason);
        if (assigned != null && assigned.profession == Profession.SOLDIER)
            WorkforceData.get(level).migrateMilitary(worker, MilitaryRole.of(assigned));
        br.com.kraftcity.builder.BuilderWork.release(level,worker);
        br.com.kraftcity.military.Military.release(level,worker);
        var workforce=WorkforceData.get(level);
        for(ServerLevel world:level.getServer().getAllLevels())if(world.getEntity(worker) instanceof Villager v)br.com.kraftcity.industry.IndustrialWork.restoreHand(v);
        for(var s:data.stations())if(s.hasWorker(worker)){
            if (s.active && s.profession != null && workforce.worker(worker)
                    .flatMap(WorkerRecord::profession).filter(career(s)::equals).isPresent()) {
                var career = career(s);
                var saved = workforce.progress(worker, career);
                // Legacy paid workers can store level zero even though their effective level is one.
                if (saved.level() == 0) workforce.setLevel(worker, career, 1);
            }
            if(s.profession==Profession.LUMBERJACK&&level.getEntity(worker) instanceof Villager lumberjack)br.com.kraftcity.industry.LumberjackWork.pause(lumberjack);
            if(s.profession==Profession.BEEKEEPER)br.com.kraftcity.industry.ApiaryWork.releaseColony(level,s);
            if(s.profession==Profession.AQUARIST)br.com.kraftcity.aquarium.AquaristWork.release(level,s);
            if(s.profession==Profession.WOLF_TRAINER)br.com.kraftcity.industry.WolfTrainerWork.releaseTrainer(level,s);
            if(s.profession==Profession.BAKER)br.com.kraftcity.commerce.BakerWork.releaseCargo(s);
            if(s.profession==Profession.FARMER){
                br.com.kraftcity.industry.IndustrialRules.size(level,s);
                s.industry.store("farmer_area_owner", net.minecraft.core.UUIDUtil.CODEC,worker);
            }
            s.releaseWorker(worker);s.industry.putLong("employment_epoch",epoch(s)+1);if(s.sector==Profession.Sector.COMMERCIAL)s.commerce.putLong("epoch",s.commerce.getLongOr("epoch", 0L)+1);s.setChanged();}
        var old=workforce.worker(worker).orElse(null);
        if(old!=null&&old.workstation().isPresent()){
            old.profession().ifPresent(p->workforce.setLevel(worker,p,old.level()));
            workforce.put(new WorkerRecord(worker,old.profession(),old.level(),Optional.empty(),old.area(),old.inventory()));
        }
        for(ServerLevel world:level.getServer().getAllLevels())if(world.getEntity(worker) instanceof Villager v)
            br.com.kraftcity.military.Military.residentHealth(world,v);
    }
    public static boolean valid(ServerLevel level, UUID worker) {
        return valid(level, worker, null);
    }

    public static boolean valid(ServerLevel level, Villager worker) {
        return valid(level, worker.getUUID(), worker);
    }

    private static boolean valid(ServerLevel level, UUID worker, Villager knownWorker) {
        var station=EmploymentData.get(level).assigned(worker);if(station==null)return false;
        var home=ResidenceData.get(level).owner(worker);
        if(home==null||!home.dimension.equals(station.dimension)){release(level,worker,"moradia ausente ou em outra dimensão");return false;}
        var housing=level.getServer().getLevel(home.dimension);
        if(housing==null||(workChunkLoaded(housing,home.pos)
                &&!housing.getBlockState(home.pos).is(br.com.residenciasaldeoes.ResidenciasDosAldeoes.ANCHOR.get()))){
            release(level,worker,"bloco residencial removido");return false;
        }
        ServerLevel target=level.getServer().getLevel(station.dimension);
        if(target==null){release(level,worker,"dimensão profissional inexistente");return false;}
        if(workChunkLoaded(target,station.pos)){
            if(!(target.getBlockState(station.pos).getBlock() instanceof WorkBlock)){
                release(level,worker,"bloco profissional ausente");return false;
            }
            if(target.getBlockEntity(station.pos) instanceof WorkBlockEntity be){
                if(!station.id.equals(be.identity()))recoverIdentity(target,be);
                if(be.identity()!=null&&!station.id.equals(be.identity())){
                    release(level,worker,"identidade do bloco profissional divergente");return false;
                }
            }
        }
        if (knownWorker == null) {
            for (ServerLevel world : level.getServer().getAllLevels()) {
                if (world.getEntity(worker) instanceof Villager villager) {
                    knownWorker = villager;
                    break;
                }
            }
        }
        if (knownWorker != null && (!knownWorker.isAlive() || !knownWorker.level().dimension().equals(station.dimension))) {
            release(level,worker,knownWorker.isAlive()?"aldeão em outra dimensão":"morte do trabalhador");
            return false;
        }
        return true;
    }
    /** Access granted by an already-open menu for a specific resident and job. */
    public static boolean validWorkerMenu(Player player,EmploymentData.Station station,UUID worker,long epoch) {
        if(!(player instanceof ServerPlayer server)||station==null
                ||epoch(station)!=epoch||station.profession==null||!player.isAlive()||player.isSpectator()||!player.mayBuild())
            return false;
        var level=server.level();
        if (br.com.kraftcity.military.MilitaryMount.validMountMenu(server,station,worker))
            return station.at(level,station.pos) && level.mayInteract(player,station.pos)
                    && valid(level,station.worker) && EmploymentData.get(level).assigned(station.worker)==station;
        return station.hasWorker(worker)&&station.at(level,station.pos)&&level.getEntity(worker) instanceof Villager villager&&villager.isAlive()
                &&level.mayInteract(player,station.pos)&&valid(level,worker)
                &&EmploymentData.get(level).assigned(worker)==station;
    }

    public static boolean indicator(ServerLevel level,UUID worker,boolean legacy){
        // Preserve every legacy indicator for villagers never participating in the new system.
        return (EmploymentData.get(level).assigned(worker)!=null
            ||WorkforceData.get(level).worker(worker).filter(w->w.profession().isPresent()).isPresent())
            ?valid(level,worker):legacy;
    }
    public static long epoch(EmploymentData.Station station){
        return station.industry.getLongOr("employment_epoch", 0L);
    }

    public static net.minecraft.resources.Identifier career(EmploymentData.Station station) {
        return station.profession == Profession.SOLDIER ? MilitaryRole.of(station).historyKey() : station.profession.id();
    }

    public static int cost(ServerLevel level, Profession profession, UUID worker) {
        if (profession == Profession.SOLDIER) return militaryCost(level, MilitaryRole.WARRIOR, worker);
        int first = EmploymentConfig.cost(profession.sector);
        return first >= 0 && worker != null && WorkforceData.get(level).hasEmploymentHistory(worker, profession) ? 0 : first;
    }

    public static int militaryCost(ServerLevel level, MilitaryRole role, UUID worker) {
        return worker != null && WorkforceData.get(level).progress(worker, role.historyKey()).level() > 0 ? 0 : role.price;
    }

    public static boolean dismiss(ServerPlayer player,EmploymentData.Station station,long expectedEpoch){
        return dismiss(player,station,expectedEpoch,null);
    }

    static boolean dismiss(ServerPlayer player,EmploymentData.Station station,long expectedEpoch,UUID viaWorker){
        return dismissWorker(player,station,expectedEpoch,viaWorker,station==null?null:station.worker);
    }

    public static boolean dismissWorker(ServerPlayer player,EmploymentData.Station station,long expectedEpoch,UUID viaWorker,UUID worker){
        var level=player.level();
        if(!level.getServer().isSameThread())throw new IllegalStateException("Dismissal off server thread");
        if(station==null||!station.hasWorker(worker)||epoch(station)!=expectedEpoch||!station.at(level,station.pos)
            ||!level.hasChunkAt(station.pos)||!player.mayBuild()||player.isSpectator()||!level.mayInteract(player,station.pos)
            ||!(level.getBlockEntity(station.pos) instanceof WorkBlockEntity be)||!station.id.equals(be.identity()))return false;
        if(viaWorker!=null){
            if(!validWorkerMenu(player,station,viaWorker,expectedEpoch))return false;
        }else if(player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(station.pos))>=64
            &&(level.getEntity(worker)==null||level.getEntity(worker).distanceToSqr(player)>=64))return false;
        var hit=new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(station.pos),
            net.minecraft.core.Direction.UP,station.pos,false);
        boolean canInteract = BlockInteraction.canUseBlock(player,net.minecraft.world.InteractionHand.MAIN_HAND,station.pos,hit);
        if(!canInteract
            ||!station.hasWorker(worker)||epoch(station)!=expectedEpoch
            ||level.getBlockEntity(station.pos)!=be)return false;
        if(station.profession==Profession.SOLDIER){
            br.com.kraftcity.military.Military.detachZombie(level,station);
            station.military.remove("orderedTarget");
            station.military.remove("orderAt");
            station.military.remove("orders");
        }
        if(level.getEntity(worker) instanceof Villager villager){
            FLEE_UNTIL.remove(villager);
            NEXT_ESCAPE_ROUTE.remove(villager);
            br.com.kraftcity.industry.FarmerLogistics.release(villager);
            villager.getNavigation().stop();
            villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            villager.getBrain().eraseMemory(MemoryModuleType.PATH);
        }
        station.industry.remove("farmer_discard_until");
        station.industry.remove("farmer_discard_pos");
        station.industry.remove("farmer_pickup_until");
        station.industry.remove("farmer_discard_tried");
        station.commerce.remove("discard_tried");
        release(level,worker,"demissão confirmada");
        return true;
    }

    public static String hire(ServerPlayer player,EmploymentData.Station s,UUID worker,Profession profession){
        return hire(player,s,worker,profession,false);
    }

    public static String hireMilitary(ServerPlayer player, EmploymentData.Station station, UUID worker,
                                      br.com.kraftcity.military.MilitaryRole role) {
        return hire(player, station, worker, Profession.SOLDIER, false, java.util.Objects.requireNonNull(role));
    }

    static String hire(ServerPlayer player,EmploymentData.Station s,UUID worker,Profession profession,boolean prepaid){
        return hire(player, s, worker, profession, prepaid, null);
    }

    static String hire(ServerPlayer player, EmploymentData.Station s, UUID worker, Profession profession,
                       boolean prepaid, br.com.kraftcity.military.MilitaryRole militaryRole) {
        ServerLevel level=player.level();
        if(!level.getServer().isSameThread())throw new IllegalStateException("Hiring off server thread");
        if(s==null)return "invalid";
        if(s.military.getBooleanOr("zombie", false))return "ineligible";
        if(!s.at(level,s.pos)||!s.canHire()||(s.profession!=null&&s.profession!=profession)||profession==null||profession.sector!=s.sector)return "invalid";
        if(!(level.getBlockEntity(s.pos) instanceof WorkBlockEntity be)||!s.id.equals(be.identity())
                ||player.distanceToSqr(s.pos.getX()+.5,s.pos.getY()+.5,s.pos.getZ()+.5)>64)return "invalid";
        if(!(level.getEntity(worker) instanceof Villager villager)||!eligible(level,villager))return "ineligible";
        if(EmploymentConfig.cost(s.sector)<0)return "pending";
        if (militaryRole != null && profession != Profession.SOLDIER) return "invalid";
        var role = profession == Profession.SOLDIER ? (militaryRole == null ? MilitaryRole.of(s) : militaryRole) : null;
        if (role == MilitaryRole.KNIGHT
                && !br.com.kraftcity.military.MilitaryMount.canHire(level, s.pos)) return "mount_access";
        int price = prepaid ? 0 : role == null ? cost(level, profession, worker) : militaryCost(level, role, worker);
        var payment=s.getItem(EmploymentData.PAYMENT);
        if(price>0&&(!payment.is(Items.EMERALD)||payment.getCount()<price))return "payment";
        // Physical replacement first. A failed block operation never consumes payment.
        if(s.profession==null){
            CONVERTING.set(true);
            try { if(!level.setBlock(s.pos,WorkModule.PROFESSIONAL.get(profession).get().defaultBlockState().setValue(WorkBlock.FACING,level.getBlockState(s.pos).getValue(WorkBlock.FACING)),3))return "invalid"; }
            finally { CONVERTING.remove(); }
        }
        if(!(level.getBlockEntity(s.pos) instanceof WorkBlockEntity converted))throw new IllegalStateException("Missing professional block entity");
        if(profession==Profession.FARMER){
            if(!s.industry.read("farmer_area_owner", net.minecraft.core.UUIDUtil.CODEC).isPresent()||!worker.equals(s.industry.read("farmer_area_owner", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())){
                s.industry.putInt("size",5);
                s.industry.remove("zigzag_size");
                s.industry.remove("zigzag_harvest");
                s.industry.remove("zigzag_plant");
                s.industry.remove("cursor");
            }
            s.industry.store("farmer_area_owner", net.minecraft.core.UUIDUtil.CODEC,worker);
        }
        if(profession==Profession.LUMBERJACK&&(!s.industry.read("lumberjack_area_owner", net.minecraft.core.UUIDUtil.CODEC).isPresent()
                ||!worker.equals(s.industry.read("lumberjack_area_owner", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()))){
            br.com.kraftcity.industry.IndustrialRules.setLumberjackWidth(s,br.com.kraftcity.industry.IndustrialRules.lumberjackWidth(0));
            s.industry.store("lumberjack_area_owner", net.minecraft.core.UUIDUtil.CODEC,worker);
            s.industry.remove("lumberjack_tree");
            s.industry.remove("lumberjack_next_tree");
            s.industry.remove("lumberjack_finishing");
        }
        if(profession==Profession.BEEKEEPER&&(!s.industry.read("apiary_worker", net.minecraft.core.UUIDUtil.CODEC).isPresent()
                ||!worker.equals(s.industry.read("apiary_worker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()))){
            br.com.kraftcity.industry.IndustrialRules.setApiaryWidth(s,br.com.kraftcity.industry.IndustrialRules.minimumSize(profession));
            s.industry.store("apiary_worker", net.minecraft.core.UUIDUtil.CODEC,worker);
        }
        converted.bind(s.id);s.profession=profession;s.hireWorker(worker);s.industry.putLong("employment_epoch",epoch(s)+1);s.setChanged();
        if (militaryRole != null) MilitaryRole.assign(s, role);
        var workforce = WorkforceData.get(level);
        workforce.preserveLastCareer(worker);
        var career = career(s);
        var progress = workforce.progress(worker, career);
        var previous = workforce.worker(worker).orElse(null);
        int starting = Math.max(1, progress.level());
        workforce.setLevel(worker, career, starting);
        workforce.put(new WorkerRecord(worker,Optional.of(career),starting,
                Optional.of(new Workstation(profession.id(),level.dimension(),s.pos)),previous==null?Optional.empty():previous.area(),List.of()));
        // The custom block is the workstation. Never assign a conflicting vanilla career/POI.
        villager.releasePoi(MemoryModuleType.JOB_SITE);villager.releasePoi(MemoryModuleType.POTENTIAL_JOB_SITE);
        villager.getBrain().eraseMemory(MemoryModuleType.JOB_SITE);villager.getBrain().eraseMemory(MemoryModuleType.POTENTIAL_JOB_SITE);
        payment.shrink(price);s.setChanged();
        br.com.kraftcity.industry.ProfessionAppearance.update(level,s,villager);
        if(profession==Profession.SOLDIER)br.com.kraftcity.military.Military.trained(level,s,villager,player);else br.com.kraftcity.military.Military.residentHealth(level,villager);return "ok";
    }
}
