package br.com.kraftcity.employment;

import br.com.kraftcity.workforce.*;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.npc.*;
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
        return v.isAlive()&&!v.isBaby()&&v.level==level&&home!=null&&home.dimension.equals(level.dimension())
                &&(!level.hasChunkAt(home.pos)||level.getBlockEntity(home.pos) instanceof br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)
                &&v.getVillagerData().getProfession()==VillagerProfession.NONE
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
        return v.level instanceof ServerLevel level&&EmploymentData.get(level).assigned(v.getUUID())!=null;
    }
    private static final Map<Villager,Long> FLEE_UNTIL=new WeakHashMap<>();
    private static final Map<Villager,net.minecraft.world.phys.AABB> ESCAPE_BOUNDS=new WeakHashMap<>();
    private static final Set<Villager> NIGHT_DETOUR=Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<Villager> HOMEWARD_ESCAPE=Collections.newSetFromMap(new WeakHashMap<>());

    static boolean seekingShelter(Villager worker){return HOMEWARD_ESCAPE.contains(worker)&&fleeing(worker);}

    public static boolean fleeing(Villager v){
        return FLEE_UNTIL.getOrDefault(v,Long.MIN_VALUE)>v.level.getGameTime();
    }

    static void flee(ServerLevel level,Villager v){
        if(v.tickCount%5!=0||v.isNoAi()||br.com.kraftcity.military.Military.isSoldier(v))return;
        boolean worker=active(v);
        if(!worker&&ResidenceData.get(level).owner(v.getUUID())==null)return;
        var zombie=level.getEntitiesOfClass(net.minecraft.world.entity.monster.Zombie.class,
            v.getBoundingBox().inflate(8),z->z.isAlive()&&(worker||z instanceof br.com.kraftcity.military.SoldierZombie)
                &&(z.getTarget()==v||v.hasLineOfSight(z))).stream()
            .min(Comparator.comparingDouble(v::distanceToSqr)).orElse(null);
        if(zombie==null){
            HOMEWARD_ESCAPE.remove(v);
            NIGHT_DETOUR.remove(v);
            if(!fleeing(v)&&FLEE_UNTIL.remove(v)!=null){
                ESCAPE_BOUNDS.remove(v);
                v.getNavigation().stop();
                v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                v.getBrain().eraseMemory(MemoryModuleType.PATH);
            }
            return;
        }
        boolean starting=!fleeing(v);
        boolean nightShelter=br.com.residenciasaldeoes.VillagerResidenceEvents.hasNightShelter(level,v);
        if(starting){
            if(nightShelter)br.com.kraftcity.industry.FarmerLogistics.cancelClosingForDanger(level,v);
            br.com.kraftcity.industry.FarmerLogistics.release(v);
            com.mojang.logging.LogUtils.getLogger().debug("Worker {} at {} fleeing zombie at {}",
                v.getUUID(),v.position(),zombie.position());
        }
        if(starting)ESCAPE_BOUNDS.remove(v);
        var bounds=escapeBounds(level,v,nightShelter);
        if(bounds==null&&zombie instanceof br.com.kraftcity.military.SoldierZombie){
            var home=ResidenceData.get(level).owner(v.getUUID());
            if(home!=null&&home.dimension.equals(level.dimension())){
                int r=home.size/2;
                var residential=new net.minecraft.world.phys.AABB(home.pos.offset(-r,1,-r),home.pos.offset(r+1,home.size+1,r+1));
                if(residential.contains(v.position().add(0,.125,0)))bounds=residential;
            }
        }
        if(bounds!=null){
            ESCAPE_BOUNDS.put(v,bounds);
            HOMEWARD_ESCAPE.remove(v);
            NIGHT_DETOUR.remove(v);
            FLEE_UNTIL.put(v,level.getGameTime()+40);
            if(v.isSleeping())v.stopSleeping();
            v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            v.getBrain().eraseMemory(MemoryModuleType.PATH);
            if(starting||v.getNavigation().isDone()||v.tickCount%15==0
                ||!within(v.getNavigation().getPath(),bounds))boundedEscape(level,v,zombie,bounds);
            return;
        }
        if(br.com.residenciasaldeoes.VillagerResidenceEvents.seekResidentialSafety(level,v,zombie)){
            HOMEWARD_ESCAPE.add(v);
            if(!v.hasLineOfSight(zombie)&&zombie.distanceToSqr(v)>9){
                FLEE_UNTIL.remove(v);
                return;
            }
            if(v.isSleeping())v.stopSleeping();
            FLEE_UNTIL.put(v,level.getGameTime()+20);
            return;
        }
        HOMEWARD_ESCAPE.remove(v);
        FLEE_UNTIL.put(v,level.getGameTime()+40);
        // A completed or interrupted detour must not suppress replanning while the zombie is nearby.
        if(!nightShelter||v.getNavigation().isDone())NIGHT_DETOUR.remove(v);
        if(NIGHT_DETOUR.contains(v))return;
        if(starting||v.getNavigation().isDone()||v.tickCount%15==0){
            if(v.isSleeping())v.stopSleeping();
            v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            v.getBrain().eraseMemory(MemoryModuleType.PATH);
            var away=net.minecraft.world.entity.ai.util.DefaultRandomPos.getPosAway(v,12,5,zombie.position());
            if(away!=null){
                if(v.getNavigation().moveTo(away.x,away.y,away.z,PANIC_SPEED)&&nightShelter)NIGHT_DETOUR.add(v);
            }
            else if(starting)v.getNavigation().stop();
        }
    }

    private static net.minecraft.world.phys.AABB escapeBounds(ServerLevel level,Villager worker,boolean nightShelter){
        net.minecraft.world.phys.AABB area=null;
        if(nightShelter){
            var home=ResidenceData.get(level).owner(worker.getUUID());
            int r=home.size/2;
            area=new net.minecraft.world.phys.AABB(home.pos.offset(-r,1,-r),home.pos.offset(r+1,home.size+1,r+1));
        }else if(br.com.kraftcity.industry.IndustrialWork.day(level)){
            var station=EmploymentData.get(level).assigned(worker.getUUID());
            if(station!=null&&station.sector==Profession.Sector.INDUSTRIAL){
                area=br.com.kraftcity.industry.IndustrialWork.area(level,station);
            }
        }
        if(area==null)return null;
        return area.contains(worker.position().add(0,.125,0))||area.equals(ESCAPE_BOUNDS.get(worker))?area:null;
    }

    private static boolean within(net.minecraft.world.level.pathfinder.Path path,net.minecraft.world.phys.AABB bounds){
        if(path==null||!path.canReach())return false;
        for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++)
            if(!bounds.contains(net.minecraft.world.phys.Vec3.atBottomCenterOf(path.getNode(i).asBlockPos())))return false;
        return true;
    }

    private static void boundedEscape(ServerLevel level,Villager worker,net.minecraft.world.entity.LivingEntity threat,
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
        candidates.sort(Comparator.<BlockPos>comparingDouble(at->threat.distanceToSqr(net.minecraft.world.phys.Vec3.atBottomCenterOf(at))).reversed());
        var nav=worker.getNavigation();
        for(int i=0;i<Math.min(20,candidates.size());i++){
            var path=nav.createPath(candidates.get(i),0);
            if(within(path,bounds)&&!path.getTarget().equals(origin)&&nav.moveTo(path,PANIC_SPEED))return;
        }
        if(!within(nav.getPath(),bounds)){
            nav.stop();
            worker.getMoveControl().setWantedPosition(worker.getX(),worker.getY(),worker.getZ(),0);
            worker.setSpeed(0);
        }
    }

    static void dropWorkstation(ServerLevel level,EmploymentData.Station station){
        if(!station.active)return;
        // Unassign while the station still owns its inventory so carried ingredients are returned.
        for(var worker:station.workers())release(level,worker,"posto destruído");
        station.active=false;
        EmploymentData.get(level).remove(station.id);
        for(int slot=0;slot<station.getContainerSize();slot++){
            var stack=station.removeItemNoUpdate(slot);
            if(!stack.isEmpty())Containers.dropItemStack(level,station.pos.getX(),station.pos.getY(),station.pos.getZ(),stack);
        }
        Containers.dropContents(level,station.pos,station.equipment);
        station.equipment.clearContent();
        int buckets=station.commerce.getList("empty_bucket_returns",net.minecraft.nbt.Tag.TAG_COMPOUND).size();
        while(buckets>0){
            int count=Math.min(buckets,Items.BUCKET.getMaxStackSize());
            net.minecraft.world.level.block.Block.popResource(level,station.pos,new ItemStack(Items.BUCKET,count));
            buckets-=count;
        }
        for(String key:java.util.List.of("butcher_planks","butcher_sticks","butcher_fences","butcher_gate")){
            var stock=ItemStack.of(station.industry.getCompound(key));
            if(!stock.isEmpty())net.minecraft.world.level.block.Block.popResource(level,station.pos,stock);
        }
        for(var part:br.com.kraftcity.industry.ButcherWork.reservedFencePieces(station))
            net.minecraft.world.level.block.Block.popResource(level,station.pos,part);
        var foodInTransit=br.com.kraftcity.industry.ButcherWork.reservedFoodInTransit(station);
        if(!foodInTransit.isEmpty())net.minecraft.world.level.block.Block.popResource(level,station.pos,foodInTransit);
        for(var item:station.industry.getList("husbandry_retired_stock",net.minecraft.nbt.Tag.TAG_COMPOUND)){
            var stock=ItemStack.of((net.minecraft.nbt.CompoundTag)item);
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
            s.active=false;
            EmploymentData.get(level).remove(s.id);
            net.minecraft.world.level.block.Block.popResource(level,s.pos,new ItemStack(WorkModule.INDUSTRIAL.get()));
            return;
        }
        for(var worker:s.workers())release(level,worker,"posto removido para transporte");
        s.active=false;s.setChanged();
        var block=s.profession!=null?WorkModule.PROFESSIONAL.get(s.profession).get():WorkModule.generic(s.sector);
        ItemStack token=new ItemStack(block);token.getOrCreateTag().putUUID("KraftCityStation",s.id);
        ItemEntity item=new ItemEntity(level,s.pos.getX()+.5,s.pos.getY()+.5,s.pos.getZ()+.5,token);
        item.setInvulnerable(true);item.setUnlimitedLifetime();level.addFreshEntity(item);
    }
    public static void reconcile(ServerLevel origin,EmploymentData.Station s){
        if(!s.active)return;
        var level=origin.getServer().getLevel(s.dimension);if(level==null||!workChunkLoaded(level,s.pos))return;
        if(level.getBlockEntity(s.pos) instanceof WorkBlockEntity oldPost&&s.id.equals(oldPost.identity())
                &&oldPost.getBlockState().is(WorkModule.PROFESSIONAL.get(Profession.BREEDER).get())
                &&s.profession==Profession.WOLF_TRAINER&&s.industry.getBoolean("legacy_wolf_post")){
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
        LOGGER.info("Recovered workstation identity {} at {} in {}",station.id,station.pos,station.dimension.location());
        return station;
    }

    private static void reconcileWorker(ServerLevel level,EmploymentData.Station station,Villager worker){
        if(!matchesBlock(level,station)||EmploymentData.get(level).assigned(worker.getUUID())!=station)return;
        var id=worker.getUUID();
        var workforce=WorkforceData.get(level);
        var previous=workforce.worker(id).orElse(null);
        var profession=station.profession.id();
        var post=new Workstation(profession,station.dimension,station.pos);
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
        br.com.kraftcity.builder.BuilderWork.release(level,worker);
        br.com.kraftcity.military.Military.release(level,worker);
        var workforce=WorkforceData.get(level);
        for(ServerLevel world:level.getServer().getAllLevels())if(world.getEntity(worker) instanceof Villager v)br.com.kraftcity.industry.IndustrialWork.restoreHand(v);
        for(var s:data.stations())if(s.hasWorker(worker)){
            if (s.active && s.profession != null && workforce.worker(worker)
                    .flatMap(WorkerRecord::profession).filter(s.profession.id()::equals).isPresent()) {
                var saved = workforce.progress(worker, s.profession.id());
                // Legacy paid workers can store level zero even though their effective level is one.
                if (saved.level() == 0) workforce.setProgress(worker, s.profession.id(), 1, saved.xp());
            }
            if(s.profession==Profession.LUMBERJACK&&level.getEntity(worker) instanceof Villager lumberjack)br.com.kraftcity.industry.LumberjackWork.pause(lumberjack);
            if(s.profession==Profession.BEEKEEPER)br.com.kraftcity.industry.ApiaryWork.releaseColony(level,s);
            if(s.profession==Profession.BAKER)br.com.kraftcity.commerce.BakerWork.releaseCargo(s);
            if(s.profession==Profession.FARMER){
                br.com.kraftcity.industry.IndustrialRules.size(level,s);
                s.industry.putUUID("farmer_area_owner",worker);
            }
            s.releaseWorker(worker);s.industry.putLong("employment_epoch",epoch(s)+1);if(s.sector==Profession.Sector.COMMERCIAL)s.commerce.putLong("epoch",s.commerce.getLong("epoch")+1);s.setChanged();}
        var old=workforce.worker(worker).orElse(null);
        if(old!=null&&old.workstation().isPresent()){
            old.profession().ifPresent(p->{var progress=workforce.progress(worker,p);workforce.setProgress(worker,p,old.level(),progress.xp());});
            workforce.put(new WorkerRecord(worker,old.profession(),old.level(),Optional.empty(),old.area(),old.inventory()));
        }
        for(ServerLevel world:level.getServer().getAllLevels())if(world.getEntity(worker) instanceof Villager v)
            br.com.kraftcity.military.Military.residentHealth(world,v);
    }
    public static boolean valid(ServerLevel level,UUID worker){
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
        for(ServerLevel world:level.getServer().getAllLevels())if(world.getEntity(worker) instanceof Villager v){
            if(!v.isAlive()||!world.dimension().equals(station.dimension)){
                release(level,worker,v.isAlive()?"aldeão em outra dimensão":"morte do trabalhador");return false;
            }
        }
        return true;
    }
    /** Access granted by an already-open menu for a specific resident and job. */
    public static boolean validWorkerMenu(Player player,EmploymentData.Station station,UUID worker,long epoch) {
        if(!(player instanceof ServerPlayer server)||station==null||!station.hasWorker(worker)
                ||epoch(station)!=epoch||station.profession==null||!player.isAlive()||player.isSpectator()||!player.mayBuild())
            return false;
        var level=server.getLevel();
        return station.at(level,station.pos)&&level.getEntity(worker) instanceof Villager villager&&villager.isAlive()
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
        return station.industry.getLong("employment_epoch");
    }

    public static int cost(ServerLevel level,Profession profession,UUID worker){
        int first=EmploymentConfig.cost(profession.sector);
        return profession!=Profession.BUILDER&&first>=0&&worker!=null&&WorkforceData.get(level).hasEmploymentHistory(worker,profession)?0:first;
    }

    public static boolean dismiss(ServerPlayer player,EmploymentData.Station station,long expectedEpoch){
        return dismiss(player,station,expectedEpoch,null);
    }

    static boolean dismiss(ServerPlayer player,EmploymentData.Station station,long expectedEpoch,UUID viaWorker){
        return dismissWorker(player,station,expectedEpoch,viaWorker,station==null?null:station.worker);
    }

    public static boolean dismissWorker(ServerPlayer player,EmploymentData.Station station,long expectedEpoch,UUID viaWorker,UUID worker){
        var level=player.getLevel();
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
        var permission=net.minecraftforge.common.ForgeHooks.onRightClickBlock(player,net.minecraft.world.InteractionHand.MAIN_HAND,station.pos,hit);
        if(permission.isCanceled()||permission.getUseBlock()==net.minecraftforge.eventbus.api.Event.Result.DENY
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

    static String hire(ServerPlayer player,EmploymentData.Station s,UUID worker,Profession profession,boolean prepaid){
        ServerLevel level=player.getLevel();
        if(!level.getServer().isSameThread())throw new IllegalStateException("Hiring off server thread");
        if(s==null)return "invalid";
        if(s.military.getBoolean("zombie"))return "ineligible";
        if(!s.at(level,s.pos)||!s.canHire()||(s.profession!=null&&s.profession!=profession)||profession==null||profession.sector!=s.sector)return "invalid";
        if(!(level.getBlockEntity(s.pos) instanceof WorkBlockEntity be)||!s.id.equals(be.identity())
                ||player.distanceToSqr(s.pos.getX()+.5,s.pos.getY()+.5,s.pos.getZ()+.5)>64)return "invalid";
        if(!(level.getEntity(worker) instanceof Villager villager)||!eligible(level,villager))return "ineligible";
        if(EmploymentConfig.cost(s.sector)<0)return "pending";
        boolean rehire=WorkforceData.get(level).hasEmploymentHistory(worker,profession);
        int price=prepaid?0:cost(level,profession,worker);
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
            if(!s.industry.hasUUID("farmer_area_owner")||!worker.equals(s.industry.getUUID("farmer_area_owner"))){
                s.industry.putInt("size",5);
                s.industry.remove("zigzag_size");
                s.industry.remove("zigzag_harvest");
                s.industry.remove("zigzag_plant");
                s.industry.remove("cursor");
            }
            s.industry.putUUID("farmer_area_owner",worker);
        }
        if(profession==Profession.LUMBERJACK&&(!s.industry.hasUUID("lumberjack_area_owner")
                ||!worker.equals(s.industry.getUUID("lumberjack_area_owner")))){
            br.com.kraftcity.industry.IndustrialRules.setLumberjackWidth(s,br.com.kraftcity.industry.IndustrialRules.lumberjackWidth(0));
            s.industry.putUUID("lumberjack_area_owner",worker);
            s.industry.remove("lumberjack_tree");
            s.industry.remove("lumberjack_next_tree");
            s.industry.remove("lumberjack_finishing");
        }
        if(profession==Profession.BEEKEEPER&&(!s.industry.hasUUID("apiary_worker")
                ||!worker.equals(s.industry.getUUID("apiary_worker")))){
            br.com.kraftcity.industry.IndustrialRules.setApiaryWidth(s,br.com.kraftcity.industry.IndustrialRules.minimumSize(profession));
            s.industry.putUUID("apiary_worker",worker);
        }
        converted.bind(s.id);s.profession=profession;s.hireWorker(worker);s.industry.putLong("employment_epoch",epoch(s)+1);s.setChanged();
        var workforce=WorkforceData.get(level);var progress=workforce.progress(worker,profession.id());
        var previous=workforce.worker(worker).orElse(null);
        int starting=rehire?Math.max(1,progress.level()):1;
        workforce.setProgress(worker,profession.id(),starting,progress.xp());
        workforce.put(new WorkerRecord(worker,Optional.of(profession.id()),starting,
                Optional.of(new Workstation(profession.id(),level.dimension(),s.pos)),previous==null?Optional.empty():previous.area(),List.of()));
        // The custom block is the workstation. Never assign a conflicting vanilla career/POI.
        villager.releasePoi(MemoryModuleType.JOB_SITE);villager.releasePoi(MemoryModuleType.POTENTIAL_JOB_SITE);
        villager.getBrain().eraseMemory(MemoryModuleType.JOB_SITE);villager.getBrain().eraseMemory(MemoryModuleType.POTENTIAL_JOB_SITE);
        payment.shrink(price);s.setChanged();if(profession==Profession.SOLDIER)br.com.kraftcity.military.Military.trained(level,s,villager,player);else br.com.kraftcity.military.Military.residentHealth(level,villager);return "ok";
    }
}
