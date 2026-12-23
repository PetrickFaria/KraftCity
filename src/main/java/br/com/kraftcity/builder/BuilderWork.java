package br.com.kraftcity.builder;


import br.com.kraftcity.employment.*;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.kraftcity.industry.IndustrialWork;
import br.com.kraftcity.industry.FarmerLogistics;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.*;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.EventHooks;

/** Main-thread cooperative scheduler. No physical ItemEntities represent flying blocks. */
public final class BuilderWork {
    private record Sample(long time,int age){}
    private static final Map<UUID,Sample> CLOCKS=new HashMap<>();
    private static final Map<UUID,Integer> MISSING=new HashMap<>();
    private static final boolean TRACE=Boolean.getBoolean("kraftcity.builderTrace");
    private static final org.slf4j.Logger LOG=com.mojang.logging.LogUtils.getLogger();
    public static boolean builder(EmploymentData.Station s){return s!=null&&s.profession==Profession.BUILDER;}
    public static boolean ownsNavigation(Villager v){return !BuilderSafety.evacuating(v)&&!br.com.kraftcity.employment.ResidentWaterEscape.active(v)&&!br.com.residenciasaldeoes.ResidentialMeals.ownsNavigation(v)&&v.level() instanceof ServerLevel l&&builder(EmploymentData.get(l).assigned(v.getUUID()))&&IndustrialWork.day(l)&&!l.isThundering()&&!Employment.fleeing(v)&&!v.isSleeping()&&!v.getPersistentData().contains("residenciasaldeoes_emerald_transfer")&&!v.getPersistentData().contains("residenciasaldeoes_night_door_task")&&!v.getPersistentData().getBooleanOr("residenciasaldeoes_home_return_forced", false);}

    public static boolean beforeHome(ServerLevel level,EmploymentData.Station station,Villager worker){
        if(!builder(station))return false;
        var tags=worker.getPersistentData();
        if(!br.com.residenciasaldeoes.VillagerResidenceEvents.sunsetHours(level.getDayTime())||level.isThundering()){
            if(tags.contains("KCBuilderClosingUntil")){
                tags.remove("KCBuilderClosingUntil");
                FarmerLogistics.stopRoute(worker);
            }
            return false;
        }
        if(worker.isSleeping()||worker.isNoAi()||Employment.fleeing(worker)||!Employment.valid(level,worker.getUUID()))return false;
        long day=Math.floorDiv(level.getDayTime(),24000);
        long now=level.getGameTime();
        var data=BuilderData.get(level);
        if(!tags.contains("KCBuilderClosingDay")||tags.getLongOr("KCBuilderClosingDay", 0L)!=day){
            tags.putLong("KCBuilderClosingDay",day);
            tags.putLong("KCBuilderClosingUntil",now+220);
            BuilderSupply.stopFetching(worker);
            FarmerLogistics.stopRoute(worker);
            for(var job:data.jobs.values()){
                if(job.workers.containsKey(worker.getUUID()))suspend(job,worker.getUUID());
            }
            data.setDirty();
        }
        if(!tags.contains("KCBuilderClosingUntil"))return false;
        if(now<tags.getLongOr("KCBuilderClosingUntil", 0L)&&BuilderSupply.clearStock(level,data,station,worker,true))return true;
        tags.remove("KCBuilderClosingUntil");
        FarmerLogistics.stopRoute(worker);
        return false;
    }
    public static int level(long xp){return xp>=1000?5:xp>=725?4:xp>=500?3:xp>=250?2:1;}
    public static int levelGoal(int level){return switch(level){case 1->250;case 2->500;case 3->725;case 4->1000;default->0;};}
    public static int duration(long xp){return ticksPerBlock(level(xp));}
    public static int ticksPerBlock(int level){return (6-Math.clamp(level,1,5))*10;}
    public static void release(ServerLevel l,UUID worker){var d=BuilderData.get(l);for(var j:d.jobs.values()){j.workers.remove(worker);j.stands.remove(worker);j.standRetry.remove(worker);j.standBlockedSince.remove(worker);suspend(j,worker);}CLOCKS.remove(worker);MISSING.remove(worker);d.setDirty();}
    public static BlockPos target(Blueprint b,BuilderData.Job j,int index){return j.origin.offset(Blueprint.transform(b.cells.get(index).pos(),b.size,j.rotation,j.mirror));}
    public static BlockState expected(Blueprint b,BuilderData.Job j,int index){return Blueprint.transform(b.cells.get(index).state(),j.rotation,j.mirror);}
    private static final Set<String> DERIVED=Set.of("powered","power","lit","distance","shape","north","south","east","west","up","down");
    static boolean available(BlockState old,BlockState desired){return old.isAir()||old.is(Blocks.WATER)&&desired.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)&&desired.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED);}
    public static boolean matches(BlockState actual,BlockState desired){
        if(actual.getBlock()!=desired.getBlock())return false;
        for(var property:desired.getProperties()){
            if(DERIVED.contains(property.getName())&&property!=BlockStateProperties.STAIRS_SHAPE
                    &&property!=BlockStateProperties.RAIL_SHAPE&&property!=BlockStateProperties.RAIL_SHAPE_STRAIGHT)continue;
            if(!Objects.equals(actual.getValue(property),desired.getValue(property)))return false;
        }
        return true;
    }
    public static boolean installed(BlockState actual,BlockState desired){
        if(actual.getBlock()!=desired.getBlock())return false;
        var block=desired.getBlock();
        // Walking through an installed door must not invalidate it or block
        // the work supported by its frame. Preserve placement orientation.
        if(block instanceof DoorBlock||block instanceof TrapDoorBlock||block instanceof FenceGateBlock)
            desired=desired.setValue(BlockStateProperties.OPEN,actual.getValue(BlockStateProperties.OPEN));
        if(block instanceof BedBlock)desired=desired.setValue(BedBlock.OCCUPIED,actual.getValue(BedBlock.OCCUPIED));
        return matches(actual,desired);
    }

    static boolean installed(ServerLevel level,BlockPos pos,BlockState actual,BlockState desired){
        if(installed(actual,desired))return true;
        // Grass spreads onto dirt, and under an opaque cap it turns back into dirt.
        // These terrain changes do not require replacing the block or charging the job again.
        if(desired.is(Blocks.DIRT)&&actual.is(Blocks.GRASS_BLOCK))return true;
        if(!desired.is(Blocks.GRASS_BLOCK)||!actual.is(Blocks.DIRT))return false;
        var above=pos.above();
        return level.getBlockState(above).getLightBlock()>=15;
    }
    public static void tick(ServerLevel origin){
        var data=BuilderData.get(origin);
        data.recyclePapers(origin.getGameTime()%20==0);
        data.printTick();
        if(origin.getGameTime()%20==0)data.organizeStorage(origin.getServer());
        int budget=BuilderModule.SCAN_BUDGET.get();
        for(var job:List.copyOf(data.jobs.values())){
            job.activeCrew.clear();
            var paper=data.papers.get(job.paper);
            var blueprint=paper==null?null:data.blueprint(paper);
            var level=origin.getServer().getLevel(job.dimension);
            if(job.cancelled||job.verified)continue;
            job.materialBlocked=false;
            if(blueprint==null||level==null){
                job.status=blueprint==null?"Esquema indisponível.":"Dimensão da obra indisponível.";
                continue;
            }
            if(!blueprint.problems.isEmpty()){job.status=blueprint.problems.get(0);continue;}
            if (job.done.cardinality() < blueprint.cells.size() && BuilderSafety.evacuate(level, BuilderSafety.area(job, blueprint))) {
                job.status=BuilderSafety.EVACUATION_STATUS;
                for (var worker : job.workers.keySet()) CLOCKS.remove(worker);
                continue;
            }
            if (job.status.equals(BuilderSafety.EVACUATION_STATUS)) job.status=job.paused?"Pausada":"Obra em andamento.";
            if(job.paused){
                job.status="Pausada.";
                for(UUID worker:job.workers.keySet())CLOCKS.remove(worker);
                continue;
            }
            if(!level.hasChunkAt(job.origin)){
                for(UUID worker:job.workers.keySet())CLOCKS.remove(worker);
                job.status="Chunk da obra indisponível.";
                continue;
            }
            if(level.isThundering()){
                job.status="Expediente interrompido. Aguardando retorno.";
                for(UUID worker:job.workers.keySet())CLOCKS.remove(worker);
                continue;
            }
            if(budget<=0)continue;
            if(job.reconcileCursor>=0){
                budget-=audit(level,data,job,blueprint,budget,false);
                if(job.reconcileCursor>=0)continue;
            }
            if(job.done.cardinality()==blueprint.cells.size()){
                budget-=audit(level,data,job,blueprint,budget,true);
                if(job.verified)data.advanceQueues();
                continue;
            }
            if(!IndustrialWork.day(level)){
                job.status="Expediente interrompido. Aguardando retorno.";
                for(UUID worker:job.workers.keySet())CLOCKS.remove(worker);
                continue;
            }
            reconcile(level,data,job);
            refreshMissing(data,job);
            if(level.getGameTime()>=job.nextRecruit){
                job.retry.values().removeIf(until->until<=level.getGameTime());
                recruit(level,data,job,blueprint);
                job.nextRecruit=level.getGameTime()+20;
            }
            if(budget<=0)continue;
            if(job.workers.isEmpty()||job.status.startsWith("Construindo"))job.status="Aguardando trabalhadores disponíveis.";
            budget-=planSequence(level,data,job,blueprint,Math.min(budget,32));
            if(job.storageBlocked>=0&&job.done.get(job.storageBlocked))job.storageBlocked=-1;
            var need=materialWaiting(data,job);

            // Keep reservations that are still in the consecutive window. Legacy jobs could save
            // tasks beyond a missing cell; preserve their earned ticks for when that cell comes up.
            for(var task:List.copyOf(job.tasks.values()))if(!job.sequence.contains(task.index)){
                suspend(job,task.worker);
                CLOCKS.remove(task.worker);
                data.setDirty();
            }
            assignSides(data,job);
            UUID preparationLead=null;
            if(!job.prepared){
                for(var id:job.workers.keySet()){
                    if(!(level.getEntity(id) instanceof Villager worker)||worker.isNoAi()||!ownsNavigation(worker)
                            ||job.tasks.values().stream().anyMatch(task->task.worker.equals(id)))continue;
                    if(preparationLead==null)preparationLead=id;
                    if(BuilderSupply.fetching(worker)){preparationLead=id;break;}
                }
            }
            var readyCrew=new LinkedHashMap<Villager,Integer>();
            for(var entry:List.copyOf(job.workers.entrySet())){
                var station=EmploymentData.get(level).assigned(entry.getKey());
                if(!builder(station)||!(level.getEntity(entry.getKey()) instanceof Villager worker))continue;
                var previous=CLOCKS.remove(worker.getUUID());
                if(worker.isNoAi()||!ownsNavigation(worker)){
                    suspend(job,worker.getUUID());
                    continue;
                }
                var now=level.getGameTime();
                var task=current(job,worker);
                int role=entry.getValue();
                if(role>=0&&(worker.getPersistentData().getBooleanOr("KCIndustrialReturnToPost", false)
                        ||br.com.kraftcity.industry.ProfessionalReturn.pending(station,worker))){
                    BuilderSupply.stopFetching(worker);
                    if(!BuilderAccess.takeStand(level,data,job,blueprint,role,worker)){
                        job.status=BuilderAccess.standStatus(job,worker,now,"Retornando à posição fixa da obra.");
                        continue;
                    }
                    worker.getPersistentData().remove("KCIndustrialReturnToPost");
                    br.com.kraftcity.industry.ProfessionalReturn.complete(worker);
                }
                if(task==null&&!job.prepared&&worker.getUUID().equals(preparationLead)){
                    if(!BuilderSupply.fetching(worker)&&BuilderSupply.clearStock(level,data,station,worker,true)){
                        job.status="Organizando o estoque da obra.";
                        continue;
                    }
                    if(resupply(level,data,job,blueprint,station,worker))continue;
                    BuilderSupply.stopFetching(worker);
                    job.prepared=true;
                    data.setDirty();
                }
                if(task==null&&(BuilderSupply.fetching(worker)||worker.getUUID().equals(job.supplyTrip))){
                    if(resupply(level,data,job,blueprint,station,worker))continue;
                    BuilderSupply.stopFetching(worker);
                }
                if(task==null&&BuilderSupply.clearStock(level,data,station,worker,job.storageBlocked>=0)){
                    job.status="Depositando excedentes.";
                    continue;
                }
                if(role<0){if(task==null)resupply(level,data,job,blueprint,station,worker);continue;}
                if(!BuilderAccess.takeStand(level,data,job,blueprint,role,worker)){
                    if(task!=null)suspend(job,worker.getUUID());
                    if(need==null)job.status=BuilderAccess.standStatus(job,worker,now,"A caminho da posição de trabalho.");
                    continue;
                }
                if(task==null)task=reserve(data,job,worker);
                int delta=previous==null||now-previous.time!=1?0:Math.max(0,Math.min(1,worker.tickCount-previous.age));
                if(task==null){
                    if(data.charge<=BuilderData.CHARGE_PER_EMERALD)job.needsCharge=true;
                    if(!resupply(level,data,job,blueprint,station,worker)&&!job.sequence.isEmpty()){
                        CLOCKS.put(worker.getUUID(),new Sample(now,worker.tickCount));
                        if(delta>0)readyCrew.put(worker,workPerTick(WorkforceData.get(level)
                            .progress(worker.getUUID(),Profession.BUILDER.id()).level()));
                    }
                    continue;
                }
                step(level,data,job,blueprint,station,worker,task,delta,readyCrew,List.of());
                if(task.presentAt==now)
                    CLOCKS.put(worker.getUUID(),new Sample(now,worker.tickCount));
            }
            cooperativeStep(level,data,job,blueprint,readyCrew);
            checkMaterialSupply(level,data,job);
            long now=level.getGameTime();
            if(materialWaiting(data,job)==null&&(job.lastPlacementAt==now
                    ||job.tasks.values().stream().anyMatch(task->task.lastActive>=now-1)))
                job.status="Construindo "+blueprint.name+".";
            while(job.orderStart<job.order.length&&job.done.get(job.order[job.orderStart]))job.orderStart++;
            job.cursor=job.orderStart;
        }
        if(origin.getGameTime()%20==0)data.advanceQueues();
        for(var job:data.jobs.values())announceImpediment(origin,data,job);
        for(var station:EmploymentData.get(origin).stations()){
            if(!station.active||!builder(station)||station.worker==null)continue;
            var level=origin.getServer().getLevel(station.dimension);
            if(level!=null)BuilderCrew.idle(level,data,station);
        }
        if(TRACE&&origin.getGameTime()%20==0)traceStalls(origin,data);
    }

    private static void traceStalls(ServerLevel origin,BuilderData data){
        for(var job:data.jobs.values()){
            if(job.verified||job.cancelled||job.status.startsWith("Construindo ")){
                job.diagnostic="";
                continue;
            }
            if(job.status.equals(job.diagnostic))continue;
            job.diagnostic=job.status;
            var level=origin.getServer().getLevel(job.dimension);
            var paper=data.papers.get(job.paper);
            var blueprint=paper==null?null:data.blueprint(paper);
            if(level==null||blueprint==null)continue;
            int index=job.nextCell;
            var at=index<0?null:target(blueprint,job,index);
            var state=at==null?null:expected(blueprint,job,index);
            var item=job.blocked!=null&&job.materialBlocked?job.blocked.item():state==null?Items.AIR:Blueprint.material(state);
            LOG.info("Builder stall job={} dimension={} cursor={} target={} expected={} actual={} item={} stock={} charge={} sincePlacement={} status={}",
                job.id,job.dimension.identifier(),job.cursor,at,state,at!=null&&level.hasChunkAt(at)?level.getBlockState(at):null,
                item,data.stock.countItem(item),data.charge,job.lastPlacementAt<0?"unknown":level.getGameTime()-job.lastPlacementAt,job.status);
            for(var id:job.workers.keySet())if(level.getEntity(id) instanceof Villager worker){
                var progress=WorkforceData.get(level).progress(id,Profession.BUILDER.id());
                var post=EmploymentData.get(level).assigned(id);
                LOG.info("Builder stall worker={} pos={} stand={} level={} xp={} pathTarget={} pathDone={} postInventory={}",
                    id,worker.position(),job.standingPosition(id),progress.level(),progress.xp(),
                    worker.getNavigation().getTargetPos(),worker.getNavigation().isDone(),post==null?null:BuilderData.items(post));
            }
        }
    }
    private static int audit(ServerLevel level,BuilderData data,BuilderData.Job job,Blueprint blueprint,int budget,boolean closing){
        int start=closing?job.completionCursor:job.reconcileCursor;
        int stop=Math.min(blueprint.cells.size(),start+budget);
        for(int i=start;i<stop;i++){
            if(!job.done.get(i))continue;
            var pos=target(blueprint,job,i);
            if(!level.hasChunkAt(pos)){
                job.status="Aguardando chunk do bloco "+pos.toShortString()+".";
                if(closing){
                    job.completionCursor=i;
                    return i-start+1;
                }
                continue;
            }
            if(!worldMatches(level,job,blueprint,i)){
                job.done.clear(i);
                job.orderStart=job.cursor=0;
                job.completionCursor=0;
                data.setDirty();
                if(closing)return i-start+1;
            }
        }
        if(closing){
            job.completionCursor=stop;
            if(stop==blueprint.cells.size()){
                job.verified=true;
                data.completedPaper(job);
                job.support=null;
                job.order=null;
                job.sequence=null;
                job.blocked=null;
                job.shortage.clear();
                job.materialNeeds=Map.of();
                job.retry.clear();
                job.storageBlocked=-1;
                BuilderSafety.invalidate();
                job.status="Concluída.";
                job.workers.keySet().forEach(id->returnToPost(level,id));
                job.workers.clear();
                job.tasks.clear();
                job.stands.clear();
                job.notified.clear();
                job.standRetry.clear();
                job.standBlockedSince.clear();
                job.suspended.clear();
                data.setDirty();
            }
        }else job.reconcileCursor=stop==blueprint.cells.size()?-1:stop;
        return stop-start;
    }

    private static BuilderData.Task current(BuilderData.Job job,Villager worker){
        return job.tasks.values().stream().filter(task->task.worker.equals(worker.getUUID())).findFirst().orElse(null);
    }

    private static void suspend(BuilderData.Job job,UUID id){
        var iterator=job.tasks.values().iterator();
        while(iterator.hasNext()){
            var task=iterator.next();
            if(!task.worker.equals(id))continue;
            if(task.elapsed>0)job.suspended.put(task.index,task.elapsed);
            iterator.remove();
        }
    }

    private static void defer(ServerLevel level,BuilderData data,BuilderData.Job job,BuilderData.Task task,String reason){
        job.status=reason;
        job.retry.put(task.index,level.getGameTime()+40);
        suspend(job,task.worker);
        data.setDirty();
    }

    private static int planSequence(ServerLevel level,BuilderData data,BuilderData.Job job,Blueprint blueprint,int budget){
        if(job.order==null)job.order=constructionOrder(blueprint,job);
        var window=new ArrayList<Integer>(4);
        job.sequence=window;
        int availableWorkers=0;
        for(var id:job.workers.keySet())
            if(level.getEntity(id) instanceof Villager worker&&!worker.isNoAi()&&ownsNavigation(worker))availableWorkers++;
        int capacity=Math.max(1,Math.min(4,availableWorkers));
        var reserved=priorReservations(data,job,-1,level,false);
        var previousBlock=job.blocked;
        job.blocked=null;
        job.nextCell=-1;
        int inspected=0;
        int layer=-1;
        for(int offset=job.orderStart;offset<job.order.length&&window.size()<capacity&&inspected<budget;offset++){
            int original=job.order[offset];
            if(job.done.get(original))continue;
            if(job.nextCell<0)job.nextCell=original;
            inspected++;
            var pos=target(blueprint,job,original);
            if(worldMatches(level,job,blueprint,original)){
                job.done.set(original);
                if(job.nextCell==original)job.nextCell=-1;
                job.suspended.remove(original);
                data.setDirty();
                continue;
            }
            if(!window.isEmpty()&&(pos.getY()!=layer
                    ||finishing(blueprint,original)!=finishing(blueprint,window.get(0))))break;
            int index=primary(blueprint,original);
            if(worldMatches(level,job,blueprint,index))index=original;
            if(window.contains(index))continue;
            if(!level.hasChunkAt(pos)){
                job.status="Aguardando chunk do bloco "+pos.toShortString()+".";
                break;
            }
            if(!canPlaceGroup(level,job,blueprint,index)){
                job.status="Conflito preservado em "+target(blueprint,job,index).toShortString()+".";
                break;
            }
            var intended=materials(level,job,blueprint,index);
            // A real prerequisite can move ahead within its phase. An installed
            // structural support removed during finishing may reopen the first phase.
            int next=index;
            if(!ready(level,job,blueprint,index)){
                if(!window.isEmpty())break;
                var support=job.support;
                if(support==null||support.first!=index||support.expired(level,job,blueprint)){
                    support=new BuilderSupport.Search(index);
                    job.support=support;
                }
                inspected+=support.advance(level,job,blueprint,Math.max(1,budget-inspected));
                next=support.next;
                if(next<0){
                    job.status=support.status(job,blueprint);
                    break;
                }
                if(job.done.get(next)){
                    job.done.clear(next);
                    job.orderStart=0;
                    data.setDirty();
                }
            }else if(window.isEmpty())job.support=null;
            boolean repairingStructure=next!=index&&finishing(blueprint,index)&&!finishing(blueprint,next);
            if(!repairingStructure&&blockedMaterial(data,job,index,intended,reserved))break;
            if(job.retry.getOrDefault(next,0L)>level.getGameTime())break;
            if(next!=index&&!canPlaceGroup(level,job,blueprint,next)){
                job.status="Conflito preservado em "+target(blueprint,job,next).toShortString()+".";
                break;
            }
            if(next!=index&&!repairingStructure)reserved.add(intended);
            var cost=materials(level,job,blueprint,next);
            if(blockedMaterial(data,job,next,cost,reserved))break;
            if(data.charge<cost.blocks()+reserved.stream().mapToInt(Materials::blocks).sum()){
                job.needsCharge=true;
                if(window.isEmpty())job.status="Aguardando esmeraldas.";
                break;
            }
            window.add(next);
            reserved.add(cost);
            layer=pos.getY();
            if(next!=index)break;
        }
        if(!Objects.equals(previousBlock,job.blocked)){
            if(previousBlock!=null&&job.done.get(previousBlock.cell()))job.notified.remove(previousBlock.item());
            job.nextMaterialCheck=0;
            data.setDirty();
        }
        if(!window.isEmpty())job.status=availableWorkers==0
            ?"Aguardando trabalhadores disponíveis.":"Preparando a próxima colocação.";
        job.shortage.clear();
        if(job.blocked!=null)job.shortage.add(job.blocked.item());
        return inspected;
    }

    private static boolean blockedMaterial(BuilderData data,BuilderData.Job job,int index,Materials cost,List<Materials> reserved){
        for(var item:List.of(cost.item(),Items.WATER_BUCKET)){
            if(item==Items.AIR||cost.of(item)==0)continue;
            int amount=cost.of(item)+reserved.stream().mapToInt(material->material.of(item)).sum();
            if(has(data.stock,item,amount))continue;
            job.blocked=new BuilderData.Missing(index,item,amount);
            job.materialBlocked=true;
            job.status="Aguardando material: "+item.getDefaultInstance().getHoverName().getString();
            return true;
        }
        return false;
    }

    private static void assignSides(BuilderData data,BuilderData.Job job){
        for(var entry:job.workers.entrySet()){
            if(entry.getValue()>=0)continue;
            int role=0;
            while(role<4&&job.workers.containsValue(role))role++;
            if(role==4)return;
            entry.setValue(role);
            data.setDirty();
        }
    }

    private static BuilderData.Task reserve(BuilderData data,BuilderData.Job job,Villager worker){
        for(int index:job.sequence){
            if(job.done.get(index)||job.tasks.containsKey(index))continue;
            var task=new BuilderData.Task(index,worker.getUUID());
            var elapsed=job.suspended.remove(index);
            task.elapsed=elapsed==null?0:elapsed;
            job.tasks.put(index,task);
            data.setDirty();
            return task;
        }
        return null;
    }

    private static boolean atHead(BuilderData.Job job,int index){
        if(job.sequence==null)return true;
        for(int cell:job.sequence)if(!job.done.get(cell))return cell==index;
        return false;
    }

    static int[] constructionOrder(Blueprint blueprint,BuilderData.Job job){
        var order=new long[blueprint.cells.size()];
        var extent=blueprint.transformedSize(job.rotation);
        int volume=extent.getX()*extent.getY()*extent.getZ();
        for(int i=0;i<order.length;i++){
            var offset=Blueprint.transform(blueprint.cells.get(i).pos(),blueprint.size,job.rotation,job.mirror);
            int rank=SchematicPlacement.rowOrder(offset,extent);
            if(finishing(blueprint,i))rank+=volume;
            order[i]=((long)rank<<32)|i;
        }
        Arrays.sort(order);
        return Arrays.stream(order).mapToInt(value->(int)value).toArray();
    }

    static boolean finishing(Blueprint blueprint,int index){
        var state=blueprint.cells.get(primary(blueprint,index)).state();
        var block=state.getBlock();
        // Classify by mounting behavior. These types and the shared attachment
        // property also cover Forge blocks using the same vanilla behavior.
        return state.hasProperty(BlockStateProperties.ATTACH_FACE)
            || block instanceof TorchBlock || block instanceof RedstoneWallTorchBlock
            || block instanceof LanternBlock || block instanceof LadderBlock
            || block instanceof SignBlock || block instanceof AbstractBannerBlock
            || block instanceof BasePressurePlateBlock || block instanceof TripWireHookBlock
            || block instanceof AbstractSkullBlock
            || block instanceof BaseRailBlock || block instanceof net.minecraft.world.level.block.RedStoneWireBlock
            || block instanceof VineBlock || block instanceof GlowLichenBlock
            || state.is(BuilderModule.FINISHING_BLOCKS);
    }

    private static BuilderData.Missing unstocked(ServerLevel level,BuilderData data,BuilderData.Job job,
                                                Blueprint blueprint,int index,Item item){
        int amount=materials(level,job,blueprint,index).of(item);
        return !has(data.stock,item,amount)?new BuilderData.Missing(index,item,amount):null;
    }

    static BuilderData.Missing materialWaiting(BuilderData data,BuilderData.Job job){
        var need=job.blocked;
        if(need==null||!job.materialBlocked||job.paused||job.cancelled||job.verified||job.done.get(need.cell())
                ||has(data.stock,need.item(),need.amount()))return null;
        return job.sequence==null||job.sequence.isEmpty()||atHead(job,need.cell())?need:null;
    }

    static BuilderData.Missing confirmedShortage(BuilderData data,BuilderData.Job job){
        var missing=materialWaiting(data,job);
        return missing!=null&&missing.equals(job.checkedSupply)&&job.supplyStatus==BuilderData.Job.SupplyStatus.MISSING
            ?missing:null;
    }

    private static void checkMaterialSupply(ServerLevel level,BuilderData data,BuilderData.Job job){
        var missing=materialWaiting(data,job);
        if(missing==null){job.checkedSupply=null;return;}
        if(!missing.equals(job.checkedSupply)||level.getGameTime()>=job.nextSupplyCheck){
            job.checkedSupply=missing;
            job.nextSupplyCheck=level.getGameTime()+20;
            int required=missing.amount()-stockCount(data.stock,missing.item());
            int personal=job.workers.keySet().stream().mapToInt(id->stockCount(data.personalStock(id),missing.item())).sum();
            var suppliers=BuilderSupply.stockAtSources(level,job,missing.item(),Math.max(1,required-personal));
            boolean traveling=job.workers.keySet().stream().anyMatch(id->level.getEntity(id) instanceof Villager worker
                &&BuilderSupply.fetching(worker));
            if(traveling)job.supplyStatus=BuilderData.Job.SupplyStatus.FETCHING;
            else if(personal+suppliers.extractable()>=required||suppliers.blocked())
                job.supplyStatus=BuilderData.Job.SupplyStatus.BLOCKED;
            else job.supplyStatus=BuilderData.Job.SupplyStatus.MISSING;
        }
        switch(job.supplyStatus){
            case FETCHING->job.status="Abastecendo o estoque da obra.";
            case BLOCKED->job.status="Acesso ao material bloqueado.";
            case MISSING->{
                job.status="Aguardando material: "+missing.item().getDefaultInstance().getHoverName().getString();
                noteMissing(level,data,job,missing);
            }
            default->{}
        }
    }

    private static void noteMissing(ServerLevel level,BuilderData data,BuilderData.Job job,BuilderData.Missing need){
        var previous=job.notified.get(need.item());
        if(previous!=null){
            if(need.amount()>previous){job.notified.put(need.item(),need.amount());data.setDirty();}
            return;
        }
        var owner=level.getServer().getPlayerList().getPlayer(job.owner);
        if(owner==null)return;
        var message=net.minecraft.network.chat.Component.translatable("message.kraftcity.builder_missing",need.item().getDefaultInstance().getHoverName());
        owner.sendSystemMessage(net.minecraft.network.chat.Component.literal("[KraftCity] ").append(message));
        job.notified.put(need.item(),need.amount());
        data.setDirty();
    }

    private static void refreshMissing(BuilderData data,BuilderData.Job job){
        if(job.notified.entrySet().removeIf(entry->has(data.stock,entry.getKey(),entry.getValue())))data.setDirty();
    }

    private static void returnToPost(ServerLevel level,UUID worker){
        if(level.getEntity(worker) instanceof Villager villager)BuilderSupply.stopFetching(villager);
        var station=EmploymentData.get(level).assigned(worker);
        if(builder(station)){
            station.industry.putBoolean("builder_return",true);
            station.setChanged();
        }
    }
    private static void reconcile(ServerLevel level,BuilderData data,BuilderData.Job job){
        for(UUID id:List.copyOf(job.workers.keySet())){
            var station=EmploymentData.get(level).assigned(id);
            var entity=level.getEntity(id);
            boolean valid=builder(station)&&station.dimension.equals(level.dimension())&&Employment.valid(level,id);
            int missing=entity==null?MISSING.merge(id,1,Integer::sum):0;
            if(entity!=null)MISSING.remove(id);
            if(!valid||missing>=200||entity!=null&&!entity.isAlive()){
                job.workers.remove(id);
                job.stands.remove(id);
                job.standRetry.remove(id);
                job.standBlockedSince.remove(id);
                suspend(job,id);
                CLOCKS.remove(id);
                MISSING.remove(id);
                data.setDirty();
            }else if(entity==null)suspend(job,id);
        }
    }
    public static void recruit(ServerLevel level,BuilderData data,BuilderData.Job job,Blueprint blueprint){
        if(job.workers.size()>=6||!IndustrialWork.day(level))return;
        var paper=data.papers.get(job.paper);
        var workstations=EmploymentData.get(level).stations().stream()
            .filter(post->post.active&&builder(post)&&post.worker!=null&&post.dimension.equals(level.dimension())
                &&post.pos.distSqr(job.origin)<=22500&&post.industry.getLongOr("builder_retry", 0L)<=level.getGameTime())
            .sorted(Comparator.<EmploymentData.Station>comparingInt(post->paper!=null&&post.id.equals(paper.sourceStation)?0:1)
                .thenComparingDouble(post->post.pos.distSqr(job.origin)).thenComparing(post->post.id));
        workstations.flatMap(post->post.workers().stream())
            .filter(id->data.assigned(id)==null&&level.getEntity(id) instanceof Villager worker
                &&worker.isAlive()&&!worker.isSleeping()&&!worker.isNoAi()&&Employment.valid(level,id))
            .limit(6-job.workers.size()).forEach(id->{
                job.workers.put(id,-1);
                data.setDirty();
            });
    }
    public static BlockPos spot(ServerLevel level,Blueprint blueprint,BuilderData.Job job,int role,Villager worker){
        return BuilderAccess.spot(level,blueprint,job,role,worker);
    }

    public static void step(ServerLevel level,BuilderData data,BuilderData.Job job,Blueprint blueprint,EmploymentData.Station station,
                            Villager worker,BuilderData.Task task,int ticks){
        step(level,data,job,blueprint,station,worker,task,ticks,null,List.of(worker));
    }

    private static void step(ServerLevel level,BuilderData data,BuilderData.Job job,Blueprint blueprint,
                             EmploymentData.Station station,Villager worker,BuilderData.Task task,int ticks,
                             Map<Villager,Integer> readyCrew,java.util.Collection<Villager> contributors){
        if(!level.getServer().isSameThread()||ticks<0||ticks>20)throw new IllegalArgumentException("Invalid builder tick");
        if(job.paused||job.cancelled||!ownsNavigation(worker)||!Employment.valid(level,worker.getUUID())
                ||!station.hasWorker(worker.getUUID())||!task.worker.equals(worker.getUUID()))return;
        int index=task.index;
        if(index<0||index>=blueprint.cells.size()||job.tasks.get(index)!=task||job.done.get(index)
                ||job.workers.getOrDefault(worker.getUUID(),-1)<0)return;
        var pos=target(blueprint,job,index);
        var state=expected(blueprint,job,index);
        if(!level.hasChunkAt(pos)||!level.getWorldBorder().isWithinBounds(pos)||level.isOutsideBuildHeight(pos)){
            defer(level,data,job,task,"Destino indisponível em "+pos.toShortString()+".");
            return;
        }
        if(installed(level,pos,level.getBlockState(pos),state)){
            job.done.set(index);
            job.tasks.remove(index);
            job.nextMaterialCheck=0;
            data.setDirty();
            return;
        }
        if(!canPlaceGroup(level,job,blueprint,index)){
            defer(level,data,job,task,"Conflito preservado em "+pos.toShortString()+".");
            return;
        }
        if(!ready(level,job,blueprint,index)){
            defer(level,data,job,task,"Aguardando suporte em "+pos.toShortString()+".");
            return;
        }
        var missing=unavailable(level,data,job,blueprint,index);
        if(missing!=Items.AIR){
            job.shortage.add(missing);
            var need=unstocked(level,data,job,blueprint,index,missing);
            if(need!=null&&atHead(job,index)){
                job.blocked=need;
                job.materialBlocked=true;

            }
            defer(level,data,job,task,"Aguardando material: "+missing.getDefaultInstance().getHoverName().getString());
            return;
        }
        if(data.charge<reservedCharge(level,data,job,index)+group(level,blueprint,job,index).size()){
            job.needsCharge=true;
            defer(level,data,job,task,"Aguardando esmeraldas.");
            return;
        }
        var targets=positions(level,blueprint,job,index);
        if(!BuilderAccess.takeStand(level,data,job,blueprint,job.workers.get(worker.getUUID()),worker)){
            task.flightAt=-1;
            job.status=BuilderAccess.standStatus(job,worker,level.getGameTime(),"Caminhando até a posição fixa.");
            return;
        }
        task.presentAt=level.getGameTime();
        if(br.com.kraftcity.industry.ProfessionalReturn.pending(station,worker))
            br.com.kraftcity.industry.ProfessionalReturn.complete(worker);
        var progress=WorkforceData.get(level).progress(worker.getUUID(),Profession.BUILDER.id());
        int duration=ticksPerBlock(progress.level())*targets.size();
        if(ticks==0)return;
        task.lastActive=level.getGameTime();
        if(readyCrew!=null){
            readyCrew.put(worker,workPerTick(progress.level()));
            return;
        }
        if(task.elapsed<duration){
            task.elapsed=Math.min(duration,task.elapsed+ticks);
            data.setDirty();
        }
        if(atHead(job,index)&&task.elapsed>=duration-20&&task.flightAt<0){
            task.flightAt=level.getGameTime();
            BuilderNetwork.flight(level,worker,pos,state,Math.max(1,duration-task.elapsed));
        }
        if(task.elapsed<duration||!atHead(job,index))return;
        if(!safePlacement(level,job,blueprint,worker,index)){
            defer(level,data,job,task,"Aguardando área livre em "+pos.toShortString()+".");
            return;
        }
        var parts=group(level,blueprint,job,index);
        int placed=place(level,data,job,blueprint,station,worker,task);
        if(placed<0){
            job.storageBlocked=index;
            defer(level,data,job,task,"Aguardando espaço no estoque para recolher os blocos substituídos.");
            return;
        }
        if(placed==0){
            defer(level,data,job,task,"Colocação impedida em "+pos.toShortString()+".");
            return;
        }
        job.tasks.remove(index);
        job.storageBlocked=-1;
        job.placed+=placed;
        job.lastPlacementAt=level.getGameTime();
        job.nextMaterialCheck=0;
        int earned=0;
        for(int part:parts)if(!job.creditedPlacements.get(part)){
            job.creditedPlacements.set(part);
            earned++;
        }
        if(earned>0){
            var recipients=contributors.stream().filter(member->member==worker
                ||job.workers.containsKey(member.getUUID())&&member.isAlive()&&ownsNavigation(member)
                    &&Employment.valid(level,member.getUUID())&&BuilderAccess.atStand(level,job,member)).toList();
            int share=earned*(WorkforceData.XP_PARTS/recipients.size());
            var workforce=WorkforceData.get(level);
            recipients.forEach(member->workforce.addBuilderExperience(member.getUUID(),share));
        }
        data.setDirty();
    }

    // Every base duration divides 600. No rounding occurs at 20 TPS, including mixed levels.
    static final int WORK_PER_BLOCK=600;
    public static int workPerTick(int level){return WORK_PER_BLOCK/ticksPerBlock(level);}

    public static String experienceText(long xp,int fraction){
        if(fraction==0)return Long.toString(xp);
        int scale=WorkforceData.XP_PARTS;
        int divisor=Math.min(scale,fraction);
        while(scale%divisor!=0||fraction%divisor!=0)divisor--;
        return (xp==0?"":xp+" + ")+(fraction/divisor)+"/"+(scale/divisor);
    }

    private static void cooperativeStep(ServerLevel level,BuilderData data,BuilderData.Job job,
                                        Blueprint blueprint,Map<Villager,Integer> crew){
        if(crew.isEmpty())return;
        if(job.tasks.values().stream().noneMatch(task->atHead(job,task.index)))return;
        var active=crew.keySet().stream().map(Villager::getUUID).collect(java.util.stream.Collectors.toSet());
        job.activeCrew.addAll(active);
        job.crewCredit.keySet().retainAll(active);
        int rate=0;
        for(var member:crew.entrySet()){
            rate+=member.getValue();
            job.crewCredit.merge(member.getKey().getUUID(),member.getValue(),Integer::sum);
        }
        if(job.crewWork<0){
            job.crewWork=0;
            var legacy=job.tasks.values().stream().filter(task->atHead(job,task.index)).findFirst().orElse(null);
            if(legacy!=null){
                var progress=WorkforceData.get(level).progress(legacy.worker,Profession.BUILDER.id());
                job.crewWork=Math.min(2*WORK_PER_BLOCK,legacy.elapsed*workPerTick(progress.level()));
            }
        }
        job.crewWork+=rate;
        data.setDirty();
        for(int placements=0;placements<4;placements++){
            var head=job.tasks.values().stream().filter(task->atHead(job,task.index)).findFirst().orElse(null);
            if(head==null)break;
            var winner=crew.keySet().stream().max(java.util.Comparator.comparingInt(
                worker->job.crewCredit.getOrDefault(worker.getUUID(),0))).orElseThrow();
            UUID id=winner.getUUID();
            int cost=WORK_PER_BLOCK*group(level,blueprint,job,head.index).size();
            if(job.crewWork<cost){
                if(head.flightAt<0&&cost-job.crewWork<=20*rate){
                    head.flightAt=level.getGameTime();
                    BuilderNetwork.flight(level,winner,target(blueprint,job,head.index),expected(blueprint,job,head.index),
                        Math.max(1,(cost-job.crewWork+rate-1)/rate));
                }
                return;
            }
            if(!head.worker.equals(id)){
                var previous=current(job,winner);
                if(previous!=null){previous.worker=head.worker;previous.flightAt=-1;}
                head.worker=id;
            }
            var station=EmploymentData.get(level).assigned(id);
            if(!builder(station))break;
            var progress=WorkforceData.get(level).progress(id,Profession.BUILDER.id());
            head.elapsed=ticksPerBlock(progress.level())*(cost/WORK_PER_BLOCK);
            int before=job.placed;
            step(level,data,job,blueprint,station,winner,head,1,null,crew.keySet());
            if(job.placed==before)break;
            job.crewWork-=cost;
            job.crewCredit.merge(id,-cost,Integer::sum);
        }
        // Keep earned partial work, but do not stockpile blocks while the next task is impeded.
        job.crewWork=Math.min(job.crewWork,WORK_PER_BLOCK-1);
        job.crewCredit.replaceAll((id,score)->Math.max(-2*WORK_PER_BLOCK,Math.min(score,2*WORK_PER_BLOCK)));
    }

    private static boolean safePlacement(ServerLevel level,BuilderData.Job job,Blueprint blueprint,Villager worker,int index){
        return safePlacement(level,job,blueprint,worker,group(level,blueprint,job,index));
    }

    private static boolean safePlacement(ServerLevel level,BuilderData.Job job,Blueprint blueprint,Villager worker,List<Integer> parts){
        var occupied = new ArrayList<BlockPos>();
        for (int part : parts) {
            var target = target(blueprint,job,part);
            var state = expected(blueprint,job,part);
            var shapes = state.getCollisionShape(level,target).toAabbs();
            if (shapes.isEmpty()) continue;
            occupied.add(target);
            for(var shape:shapes) {
                if (!level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,shape.move(target),
                        net.minecraft.world.entity.Entity::isAlive).isEmpty()) return false;
            }
        }
        if (occupied.isEmpty()) return true;
        for(var id:job.workers.keySet()){
            if(id.equals(worker.getUUID())||!(level.getEntity(id) instanceof Villager colleague))continue;
            if(!BuilderAccess.atStand(level,job,colleague)&&!BuilderAccess.leavesExit(level,colleague,occupied))return false;
        }
        return true;
    }

    static int primary(Blueprint blueprint,int index){
        int peer=blueprint.peer(index);
        return peer>=0&&!blueprint.primary(index)?peer:index;
    }

    static boolean worldMatches(ServerLevel level,BuilderData.Job job,Blueprint blueprint,int index){
        var at=target(blueprint,job,index);
        return level.hasChunkAt(at)&&installed(level,at,level.getBlockState(at),expected(blueprint,job,index));
    }

    static List<Integer> group(ServerLevel level,Blueprint blueprint,BuilderData.Job job,int index){
        int peer=blueprint.peer(index);
        if(peer<0||worldMatches(level,job,blueprint,peer))return List.of(index);
        return blueprint.primary(index)?List.of(index,peer):List.of(peer,index);
    }

    private static List<BlockPos> positions(ServerLevel level,Blueprint blueprint,BuilderData.Job job,int index){
        return group(level,blueprint,job,index).stream().map(i->target(blueprint,job,i)).toList();
    }

    static boolean canPlaceGroup(ServerLevel level,BuilderData.Job job,Blueprint blueprint,int index){
        for(int part:group(level,blueprint,job,index)){
            var pos=target(blueprint,job,part);
            if(!level.hasChunkAt(pos)||level.isOutsideBuildHeight(pos)||!level.getWorldBorder().isWithinBounds(pos))return false;
            var desired=expected(blueprint,job,part);
            var old=level.getBlockState(pos);
            if(!BuilderPlanning.replaceable(level,pos,old))return false;
            if(!available(old,desired)&&!approvedReplacement(job,pos,old))return false;
        }
        return true;
    }

    private static boolean approvedReplacement(BuilderData.Job job,BlockPos pos,BlockState actual){
        if(!job.replace)return false;
        var approved=job.approved.get(pos);
        if(approved==null)return false;
        if(actual==approved)return true;
        // Grass growth and decay can change authorized terrain while the worker
        // is away. Preserve all other state changes for the owner's approval.
        return approved.is(Blocks.DIRT)&&actual.is(Blocks.GRASS_BLOCK)
            ||approved.is(Blocks.GRASS_BLOCK)&&actual.is(Blocks.DIRT);
    }

    private record Materials(Item item,int amount,int water,int blocks) {
        int of(Item requested){return (requested==item?amount:0)+(requested==Items.WATER_BUCKET?water:0);}
    }

    private static Materials materials(ServerLevel level,BuilderData.Job job,Blueprint blueprint,int index){
        var group=group(level,blueprint,job,index);
        var state=expected(blueprint,job,index);
        boolean paid=group.stream().anyMatch(job.credits::get);
        int water=0;
        for(int part:group)if(needsWater(level,target(blueprint,job,part),expected(blueprint,job,part)))water++;
        return new Materials(paid?Items.AIR:Blueprint.material(state),paid?0:Blueprint.materialAmount(state),water,group.size());
    }

    private static List<Materials> priorReservations(BuilderData data,BuilderData.Job job,int index,ServerLevel fallback){
        return priorReservations(data,job,index,fallback,true);
    }

    private static List<Materials> priorReservations(BuilderData data,BuilderData.Job job,int index,ServerLevel fallback,boolean includeJob){
        var result=new ArrayList<Materials>();
        for(var other:data.jobs.values()){
            if(other.cancelled||other.paused||other.verified||other==job&&!includeJob)continue;
            var paper=data.papers.get(other.paper);
            var blueprint=paper==null?null:data.blueprint(paper);
            var level=fallback==null?null:fallback.getServer().getLevel(other.dimension);
            if(blueprint==null||level==null)continue;
            for(var task:other.tasks.values()){
                if(other==job&&task.index==index)return result;
                if(!other.done.get(task.index)&&!worldMatches(level,other,blueprint,task.index))
                    result.add(materials(level,other,blueprint,task.index));
            }
        }
        return result;
    }

    static Map<Item,Integer> reservedStock(ServerLevel level,BuilderData data,BuilderData.Job except){
        var counts=new HashMap<Item,Integer>();
        for(var material:priorReservations(data,except,-1,level,false)){
            if(material.item()!=Items.AIR&&material.amount()>0)
                counts.merge(material.item(),material.amount(),Integer::sum);
            if(material.water()>0)counts.merge(Items.WATER_BUCKET,material.water(),Integer::sum);
        }
        return counts;
    }

    private static int reservedCharge(ServerLevel level,BuilderData data,BuilderData.Job job,int index){
        return priorReservations(data,job,index,level).stream().mapToInt(Materials::blocks).sum();
    }

    private static Item unavailable(ServerLevel level,BuilderData data,BuilderData.Job job,Blueprint blueprint,int index){
        var needed=materials(level,job,blueprint,index);
        var reserved=priorReservations(data,job,index,level);
        var item=needed.item();
        if(item!=Items.AIR&&!has(data.stock,item,needed.of(item)+reserved.stream().mapToInt(m->m.of(item)).sum()))return item;
        if(needed.water()>0&&item!=Items.WATER_BUCKET
                &&!has(data.stock,Items.WATER_BUCKET,needed.water()+reserved.stream().mapToInt(m->m.of(Items.WATER_BUCKET)).sum()))return Items.WATER_BUCKET;
        return Items.AIR;
    }
    public static void pause(ServerLevel level,BuilderData data,BuilderData.Job job){
        job.paused=!job.paused;
        job.reconcileCursor=0;
        job.support=null;
        job.retry.clear();
        job.standRetry.clear();
        job.standBlockedSince.clear();
        job.nextMaterialCheck=0;
        for(var id:job.workers.keySet()){
            CLOCKS.remove(id);
            if(level.getEntity(id) instanceof Villager worker&&ownsNavigation(worker))FarmerLogistics.stopRoute(worker);
        }
        data.setDirty();
    }

    static void cancel(ServerLevel level,BuilderData data,BuilderData.Job job){
        if(job.verified||job.cancelled)return;
        job.cancelled=true;
        job.support=null;
        BuilderSafety.invalidate();
        job.status="Cancelada. Blocos colocados preservados.";
        for(var id:List.copyOf(job.workers.keySet())){
            CLOCKS.remove(id);
            suspend(job,id);
            returnToPost(level,id);
        }
        job.workers.clear();
        job.tasks.clear();
        job.stands.clear();
        job.standRetry.clear();
        job.standBlockedSince.clear();
        data.setDirty();
    }
    public static Item cost(Blueprint b,BuilderData.Job j,int index){return j.credits.get(index)?Items.AIR:Blueprint.material(b.cells.get(index).state());}
    public static boolean has(Container stock,Item item){if(item==Items.AIR)return true;for(int i=0;i<BuilderData.STORAGE;i++)if(stock.getItem(i).is(item))return true;return false;}
    private static boolean has(Container stock,Item item,int amount){
        if(item==Items.AIR)return true;
        for(int i=0;i<BuilderData.STORAGE;i++)if(stock.getItem(i).is(item)){
            amount-=stock.getItem(i).getCount();
            if(amount<=0)return true;
        }
        return false;
    }
    private static void consume(Container stock,Item item,int amount){
        if(item==Items.AIR)return;
        for(int i=0;i<BuilderData.STORAGE&&amount>0;i++)
            if(stock.getItem(i).is(item))amount-=stock.removeItem(i,amount).getCount();
    }
    private static int slot(Container stock,Item item){for(int i=0;i<BuilderData.STORAGE;i++)if(stock.getItem(i).is(item))return i;return -1;}
    static boolean ready(LevelReader l,BuilderData.Job job,Blueprint blueprint,int index){
        var p=target(blueprint,job,index);
        var state=expected(blueprint,job,index);
        if(state.getBlock() instanceof FallingBlock&&!l.getBlockState(p.below()).isFaceSturdy(l,p.below(),Direction.UP))return false;
        for(var side:Direction.values())if(!l.hasChunkAt(p.relative(side)))return false;
        if(state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF)&&state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF)==net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER)return l.getBlockState(p.below()).getBlock()==state.getBlock();
        if(state.getBlock() instanceof BedBlock&&state.getValue(BedBlock.PART)==net.minecraft.world.level.block.state.properties.BedPart.HEAD)return l.getBlockState(p.relative(state.getValue(BedBlock.FACING).getOpposite())).getBlock()==state.getBlock();
        if(!state.canSurvive(l,p))return false;
        if(state.getCollisionShape(l,p).isEmpty()||state.liquid())return true;
        for(var side:Direction.values()){
            var neighbor=p.relative(side);
            var support=l.getBlockState(neighbor);
            if(support.isFaceSturdy(l,neighbor,side.getOpposite())||support.isSolid()
                    &&!support.getCollisionShape(l,neighbor).isEmpty())return true;
        }
        if(!(state.getBlock() instanceof LeavesBlock)||!state.getValue(LeavesBlock.PERSISTENT))return false;
        // A captured canopy can touch the rest of its leaves at an edge or corner.
        // Require a matching, already installed leaf from this same schematic.
        for(var neighbor:BlockPos.betweenClosed(p.offset(-1,-1,-1),p.offset(1,1,1))){
            var local=blueprint.untransform(neighbor.subtract(job.origin),job.rotation,job.mirror);
            var leaf=blueprint.indices.get(local);
            if(leaf!=null&&leaf!=index&&expected(blueprint,job,leaf).getBlock() instanceof LeavesBlock
                    &&l.hasChunkAt(neighbor)&&installed(l.getBlockState(neighbor),expected(blueprint,job,leaf)))return true;
        }
        return false;
    }
    private static int place(ServerLevel level,BuilderData data,BuilderData.Job job,Blueprint blueprint,EmploymentData.Station station,
                             Villager worker,BuilderData.Task task){
        var parts=group(level,blueprint,job,task.index);
        var targets=positions(level,blueprint,job,task.index);
        var realOwner=level.getServer().getPlayerList().getPlayer(job.owner);
        var owner=realOwner!=null?realOwner:br.com.kraftcity.compat.WorkerActor.get(level,new com.mojang.authlib.GameProfile(job.owner,"KCBuilder"));
        if(!owner.mayBuild()||!EventHooks.canEntityGrief(level,worker))return 0;
        var actor=br.com.kraftcity.compat.WorkerActor.get(level,owner.getGameProfile());
        actor.setPos(worker.position());
        for(var pos:targets){
            if(!level.mayInteract(owner,pos)||!IndustrialWork.allowed(level,station,worker,pos,null,"builder_place"))return 0;
            var previous=level.getBlockState(pos);
            if(approvedReplacement(job,pos,previous)&&!BuilderPlanning.mayInspect(level,owner,pos,BuilderPlanning.Access.TERRAIN))return 0;
            if(!previous.isAir()&&!br.com.kraftcity.compat.BlockInteraction.canBreak(level, pos, previous, actor))return 0;
        }
        if(!canReplaceAfterCallbacks(level,job,blueprint,station,worker,task,targets))return 0;
        var costs=materials(level,job,blueprint,task.index);
        var limitedStock=debitedStock(data,costs);
        if(data.charge<costs.blocks()||limitedStock==null)return 0;
        var drops=new ArrayList<List<ItemStack>>();
        boolean collect=level.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.BLOCK_DROPS);
        for(var pos:targets){
            var previous=level.getBlockState(pos);
            drops.add(collect&&!previous.isAir()&&approvedReplacement(job,pos,previous)&&!previous.requiresCorrectToolForDrops()
                ?Block.getDrops(previous,level,pos,null,actor,ItemStack.EMPTY):List.of());
        }
        if(!collectDrops(limitedStock,drops))return -1;
        var snapshots=new ArrayList<BlockSnapshot>();
        boolean committed=false;
        try{
            for(int i=0;i<parts.size();i++){
                var pos=targets.get(i);
                snapshots.add(BlockSnapshot.create(level.dimension(),level,pos));
                if(!level.setBlock(pos,expected(blueprint,job,parts.get(i)),Block.UPDATE_KNOWN_SHAPE))return 0;
            }
            boolean veto=snapshots.size()==1?EventHooks.onBlockPlace(actor,snapshots.get(0),Direction.UP)
                    :EventHooks.onMultiBlockPlace(actor,snapshots,Direction.UP);
            if(veto||job.paused||job.cancelled||job.tasks.get(task.index)!=task
                    ||!Employment.valid(level,worker.getUUID())||!station.hasWorker(worker.getUUID())
                    ||!BuilderAccess.atStand(level,job,worker)||parts.stream().anyMatch(part->!worldMatches(level,job,blueprint,part))
                    ||BuilderSafety.occupied(level,BuilderSafety.area(job,blueprint))
                    ||!safePlacement(level,job,blueprint,worker,parts))return 0;
            var finalStock=debitedStock(data,costs);
            if(finalStock==null||data.charge<costs.blocks())return 0;
            if(!collectDrops(finalStock,drops))return -1;
            for(int k=0;k<BuilderData.STORAGE;k++)
                if(!ItemStack.matches(data.stock.getItem(k),finalStock.getItem(k)))
                    data.stock.setItem(k,finalStock.getItem(k));
            refreshMissing(data,job);
            data.charge-=costs.blocks();
            data.refill();
            for(int part:parts){
                job.done.set(part);
                job.credits.clear(part);
                job.suspended.remove(part);
                job.retry.remove(part);
            }
            int peer=blueprint.peer(task.index);
            if(peer>=0&&worldMatches(level,job,blueprint,peer)){
                job.done.set(peer);
                job.credits.clear(peer);
            }
            committed=true;
            for(int i=0;i<parts.size();i++){
                var at=targets.get(i);
                var state=expected(blueprint,job,parts.get(i));
                level.sendBlockUpdated(at,snapshots.get(i).getState(),state,Block.UPDATE_ALL);
                level.updateNeighborsAt(at,state.getBlock());
            }
            return parts.size();
        }finally{
            if(!committed)for(int i=snapshots.size()-1;i>=0;i--)snapshots.get(i).restore(net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
    }

    private static boolean collectDrops(Container stock,List<List<ItemStack>> drops){
        for(var group:drops)for(var stack:group)if(!insert(stock,stack,true))return false;
        return true;
    }

    private static boolean canReplaceAfterCallbacks(ServerLevel level,BuilderData.Job job,Blueprint blueprint,
                                                      EmploymentData.Station station,Villager worker,BuilderData.Task task,
                                                      List<BlockPos> original){
        return !job.paused&&!job.cancelled&&job.tasks.get(task.index)==task
                &&Employment.valid(level,worker.getUUID())&&station.hasWorker(worker.getUUID())
                &&positions(level,blueprint,job,task.index).equals(original)
                &&canPlaceGroup(level,job,blueprint,task.index)&&ready(level,job,blueprint,task.index)
                &&BuilderAccess.atStand(level,job,worker)
                &&!BuilderSafety.occupied(level,BuilderSafety.area(job,blueprint))
                &&safePlacement(level,job,blueprint,worker,task.index);
    }

    private static SimpleContainer debitedStock(BuilderData data,Materials costs){
        var stock=new SimpleContainer(BuilderData.STORAGE);
        for(int i=0;i<BuilderData.STORAGE;i++)stock.setItem(i,data.stock.getItem(i).copy());
        if(costs.amount()>0&&!has(stock,costs.item(),costs.amount()))return null;
        consume(stock,costs.item(),costs.amount());
        if(costs.water()>0&&!has(stock,Items.WATER_BUCKET,costs.water()))return null;
        consume(stock,Items.WATER_BUCKET,costs.water());
        int buckets=costs.water()+((costs.item()==Items.WATER_BUCKET||costs.item()==Items.LAVA_BUCKET)?costs.amount():0);
        if(buckets>0&&!insert(stock,new ItemStack(Items.BUCKET,buckets),true))return null;
        return stock;
    }
    public static boolean insert(Container stock,ItemStack incoming,boolean commit){
        int remaining=incoming.getCount();
        int stackLimit=Math.min(stock.getMaxStackSize(),incoming.getMaxStackSize());
        for(int slot=0;slot<BuilderData.STORAGE&&remaining>0;slot++){
            var existing=stock.getItem(slot);
            if(existing.isEmpty()||!ItemStack.isSameItemSameComponents(existing,incoming))continue;
            int count=Math.min(remaining,stackLimit-existing.getCount());
            if(count<=0)continue;
            if(commit){
                existing.grow(count);
                stock.setChanged();
            }
            remaining-=count;
        }
        for(int slot=0;slot<BuilderData.STORAGE&&remaining>0;slot++){
            if(!stock.getItem(slot).isEmpty())continue;
            int count=Math.min(remaining,stackLimit);
            if(commit){
                var placed=incoming.copy();
                placed.setCount(count);
                stock.setItem(slot,placed);
            }
            remaining-=count;
        }
        return remaining==0;
    }
    private static boolean resupply(ServerLevel level,BuilderData data,BuilderData.Job job,Blueprint blueprint,
                                    EmploymentData.Station station,Villager worker){
        if(job.needsCharge&&data.charge>BuilderData.MAX_CHARGE-BuilderData.CHARGE_PER_EMERALD)job.needsCharge=false;
        if(job.needsCharge&&BuilderSupply.refuel(level,data,station,worker,job.owner)){
            job.status="Repondo energia.";
            return true;
        }
        boolean continuing=worker.getUUID().equals(job.supplyTrip);
        if(job.prepared&&job.shortage.isEmpty()&&!continuing&&!BuilderSupply.fetching(worker))return false;
        for(var id:job.workers.keySet()){
            if(!id.equals(worker.getUUID())&&level.getEntity(id) instanceof Villager supplier
                    &&ownsNavigation(supplier)&&BuilderSupply.fetching(supplier))return false;
        }
        if(level.getGameTime()>=job.nextMaterialCheck){
            job.materialNeeds=planSupply(level,data,job,blueprint);
            job.nextMaterialCheck=level.getGameTime()+20;
        }
        var request=new LinkedHashMap<Item,Integer>();
        job.materialNeeds.forEach((item,target)->{
            int missing=target-stockCount(data.stock,item);
            if(missing>0)request.put(item,missing);
        });
        // The worker offers only the current lot from its own inventory. The stock owns it once transferred.
        var personal=data.personalStock(worker.getUUID());
        if(!ProfessionalInventoryOrder.isBeingViewed(level.getServer(),personal)){
            for(int slot=0;slot<BuilderData.STORAGE;slot++){
                var stack=personal.getItem(slot);
                int count=Math.min(stack.getCount(),request.getOrDefault(stack.getItem(),0));
                if(count<=0)continue;
                var lot=stack.copy();
                lot.setCount(count);
                if(!insert(data.stock,lot,false))continue;
                insert(data.stock,personal.removeItem(slot,count),true);
                request.computeIfPresent(lot.getItem(),(item,amount)->amount==count?null:amount-count);
            }
        }
        request.keySet().removeIf(item->BuilderSupply.coolingDown(level,worker,item));
        if(BuilderSupply.get(level,data,station,worker,request,job.owner)){
            job.supplyTrip=worker.getUUID();
            refreshMissing(data,job);
            job.status="Abastecendo o estoque da obra.";
            return true;
        }
        if(continuing)job.supplyTrip=null;
        for(var item:request.keySet())BuilderSupply.defer(level,worker,item);
        if(materialWaiting(data,job)!=null)job.status="Aguardando material: "+job.blocked.item().getDefaultInstance().getHoverName().getString();
        return false;
    }

    private static Map<Item,Integer> planSupply(ServerLevel level,BuilderData data,BuilderData.Job job,Blueprint blueprint){
        var demand=new LinkedHashMap<Item,Integer>();
        var projected=new net.minecraft.world.SimpleContainer(BuilderData.STORAGE);
        for(int slot=0;slot<BuilderData.STORAGE;slot++)projected.setItem(slot,data.stock.getItem(slot).copy());
        var prior=priorReservations(data,job,-1,level,false);
        var ordered=new HashMap<Item,Integer>();
        var counted=new java.util.BitSet();
        if(job.blocked!=null&&!forecast(projected,demand,job.blocked.item(),job.blocked.amount()))return demand;
        // Bound terrain inspection for large blueprints. A new lot is planned when the next cell is blocked.
        int inspected=0;
        for(int offset=job.orderStart;offset<job.order.length&&inspected<256;offset++){
            int cell=job.order[offset];
            if(job.done.get(cell))continue;
            inspected++;
            if(worldMatches(level,job,blueprint,cell))continue;
            int index=primary(blueprint,cell);
            if(worldMatches(level,job,blueprint,index))index=cell;
            if(counted.get(index))continue;
            counted.set(index);
            var cost=materials(level,job,blueprint,index);
            if(!forecast(projected,demand,cost.item(),orderedNeed(ordered,prior,cost.item(),cost.amount())))break;
            if(!forecast(projected,demand,Items.WATER_BUCKET,orderedNeed(ordered,prior,Items.WATER_BUCKET,cost.water())))break;
        }
        return demand;
    }

    private static int orderedNeed(Map<Item,Integer> ordered,List<Materials> prior,Item item,int amount){
        if(item==Items.AIR||amount==0)return 0;
        return ordered.merge(item,amount,Integer::sum)+prior.stream().mapToInt(material->material.of(item)).sum();
    }

    private static boolean forecast(Container projected,Map<Item,Integer> demand,Item item,int count){
        if(item==Items.AIR||count<=0)return true;
        int present=projected.countItem(item);
        var extra=new ItemStack(item,Math.max(0,count-present));
        while(!extra.isEmpty()&&!insert(projected,extra,false))extra.shrink(1);
        if(!extra.isEmpty()){
            insert(projected,extra,true);
            demand.put(item,present+extra.getCount());
        }
        return present+extra.getCount()>=count;
    }

    static int stockCount(Container stock,Item item){
        int count=0;
        for(int slot=0;slot<BuilderData.STORAGE;slot++){
            var stack=stock.getItem(slot);
            if(stack.is(item))count+=stack.getCount();
        }
        return count;
    }
    static boolean needsWater(ServerLevel l,BlockPos pos,BlockState state){
        var waterlogged=net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;
        if(!state.hasProperty(waterlogged)||!state.getValue(waterlogged))return false;
        if(!l.hasChunkAt(pos))return true;
        var fluid=l.getFluidState(pos);
        return !(fluid.is(Fluids.WATER)&&fluid.isSource());
    }
    public static Map<Item,Integer> requirements(ServerLevel level,BuilderData.Job job,Blueprint blueprint){
        return requirements(level,job,blueprint,null,Integer.MAX_VALUE);
    }

    private static Map<Item,Integer> requirements(ServerLevel level,BuilderData.Job job,Blueprint blueprint,
                                                   Item wanted,int limit){
        var result=new LinkedHashMap<Item,Integer>();
        var groups=new HashSet<Integer>();
        for(int index=job.done.nextClearBit(0);index<blueprint.cells.size();index=job.done.nextClearBit(index+1)){
            var state=blueprint.cells.get(index).state();
            var item=job.credits.get(index)?Items.AIR:Blueprint.material(state);
            boolean material=item!=Items.AIR&&(wanted==null||item==wanted);
            boolean water=(wanted==null||wanted==Items.WATER_BUCKET)
                &&state.hasProperty(BlockStateProperties.WATERLOGGED)&&state.getValue(BlockStateProperties.WATERLOGGED);
            if(!material&&!water||level!=null&&worldMatches(level,job,blueprint,index))continue;
            if(material){
                int peer=blueprint.peer(index);
                if(peer<0||groups.add(Math.min(index,peer)))
                    result.merge(item,Blueprint.materialAmount(state),Integer::sum);
            }
            if(water&&(level==null||needsWater(level,target(blueprint,job,index),state)))
                result.merge(Items.WATER_BUCKET,1,Integer::sum);
            if(wanted!=null&&result.getOrDefault(wanted,0)>=limit)break;
        }
        return result;
    }
    static String impediment(BuilderData data,BuilderData.Job job){
        if(job.cancelled||job.verified)return "";
        if(!job.paused&&job.status.equals("Acesso ao material bloqueado."))return "Acesso ao material bloqueado";
        if(materialWaiting(data,job)!=null)return "";
        if(job.paused&&!job.status.equals(BuilderSafety.EVACUATION_STATUS))return "Obra pausada";
        var status=job.status;
        if(status.equals(BuilderSafety.EVACUATION_STATUS)||status.startsWith("Aguardando área livre"))return "Aguardando área livre";
        if(status.equals("Aguardando esmeraldas."))return "Precisa de Esmeraldas";
        if(status.startsWith("Expediente interrompido"))return "Aguardando expediente";
        if(status.equals("Acesso bloqueado."))return "Acesso bloqueado";
        if(status.startsWith("Conflito preservado"))return "Bloco existente em conflito";
        if(status.startsWith("Aguardando espaço"))return "Precisa de espaço no estoque";
        if(status.startsWith("Colocação impedida"))return "Colocação bloqueada";
        if(status.startsWith("Chunk")||status.startsWith("Aguardando chunk")||status.startsWith("Destino indisponível"))
            return "Área da obra indisponível";
        if(status.startsWith("Suporte inválido")||status.startsWith("Aguardando suporte")
                ||status.startsWith("Ciclo de suporte")||status.contains("dependência circular"))return "Aguardando suporte";
        if(status.startsWith("Dimensão")||status.startsWith("Esquema")||status.startsWith("Bloco desconhecido")
                ||status.startsWith("Bloco não autorizado")||status.startsWith("Sem procedimento")
                ||status.startsWith("Par incompleto")||status.startsWith("Cultivo maduro"))return status;
        return "";
    }

    private static void announceImpediment(ServerLevel origin,BuilderData data,BuilderData.Job job){
        var text=impediment(data,job);
        if(text.equals(job.reportedImpediment))return;
        if(!text.isEmpty()){
            var player=origin.getServer().getPlayerList().getPlayer(job.owner);
            if(player==null)return;
            var paper=data.papers.get(job.paper);
            var blueprint=paper==null?null:data.library.get(paper.schema);
            var name=blueprint==null?"Construção":blueprint.name;
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("[KraftCity] "+name+" · "+text));
        }
        job.reportedImpediment=text;
        data.setDirty();
    }

    public static void stop(){CLOCKS.clear();MISSING.clear();BuilderSafety.stop();}
}
