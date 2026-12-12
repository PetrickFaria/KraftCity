package br.com.kraftcity.builder;

import br.com.kraftcity.employment.ResidentialRoutes;

import br.com.kraftcity.employment.*;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.kraftcity.industry.IndustrialWork;
import br.com.kraftcity.industry.FarmerLogistics;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.*;
import net.minecraftforge.common.*;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.ForgeEventFactory;

/** Main-thread cooperative scheduler. No physical ItemEntities represent flying blocks. */
public final class BuilderWork {
    private record Sample(long time,int age){}
    private static final Map<UUID,Sample> CLOCKS=new HashMap<>();
    private static final Map<UUID,Integer> MISSING=new HashMap<>();
    private static final boolean TRACE=Boolean.getBoolean("kraftcity.builderTrace");
    private static final org.slf4j.Logger LOG=com.mojang.logging.LogUtils.getLogger();
    public static boolean builder(EmploymentData.Station s){return s!=null&&s.profession==Profession.BUILDER;}
    public static boolean ownsNavigation(Villager v){return !BuilderSafety.evacuating(v)&&!br.com.kraftcity.employment.ResidentWaterEscape.active(v)&&!br.com.residenciasaldeoes.ResidentialMeals.ownsNavigation(v)&&v.level instanceof ServerLevel l&&builder(EmploymentData.get(l).assigned(v.getUUID()))&&IndustrialWork.day(l)&&!l.isThundering()&&!Employment.fleeing(v)&&!v.isSleeping()&&!v.getPersistentData().contains("residenciasaldeoes_emerald_transfer")&&!v.getPersistentData().contains("residenciasaldeoes_night_door_task")&&!v.getPersistentData().getBoolean("residenciasaldeoes_home_return_forced");}
    public static int level(long xp){return xp>=250?5:xp>=200?4:xp>=150?3:xp>=100?2:1;}
    public static int levelGoal(int level){return switch(level){case 1->100;case 2->150;case 3->200;case 4->250;default->0;};}
    public static int duration(long xp){return ticksPerBlock(level(xp));}
    public static int ticksPerBlock(int level){return (6-net.minecraft.util.Mth.clamp(level,1,5))*10;}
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
        return level.getBlockState(above).getLightBlock(level,above)>=level.getMaxLightLevel();
    }
    public static void tick(ServerLevel origin){
        var data=BuilderData.get(origin);
        EmploymentData.recoverOldStock(data.stock);
        data.printTick();
        if(origin.getGameTime()%20==0&&!ProfessionalInventoryOrder.isBeingViewed(origin.getServer(),data.stock))data.organizeStorage();
        int budget=BuilderModule.SCAN_BUDGET.get();
        for(var job:data.jobs.values()){
            var paper=data.papers.get(job.paper);
            var blueprint=paper==null?null:data.library.get(paper.schema);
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
                if (!job.alert.equals("evacuation")) alert(level, job, "evacuation", job.status);
                for (var worker : job.workers.keySet()) CLOCKS.remove(worker);
                continue;
            }
            if (job.alert.equals("evacuation")) job.alert="";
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
            if(budget<=0)continue;
            if(job.reconcileCursor>=0){
                budget-=audit(level,data,job,blueprint,budget,false);
                if(job.reconcileCursor>=0)continue;
            }
            if(job.done.cardinality()==blueprint.cells.size()){
                budget-=audit(level,data,job,blueprint,budget,true);
                continue;
            }
            reconcile(level,data,job);
            refreshMissing(data,job);
            if(level.getGameTime()>=job.nextRecruit){
                job.retry.values().removeIf(until->until<=level.getGameTime());
                recruit(level,data,job,blueprint);
                job.nextRecruit=level.getGameTime()+20;
            }
            if(!IndustrialWork.day(level)||level.isThundering()){
                job.status="Expediente interrompido. Aguardando retorno.";
                for(UUID worker:job.workers.keySet())CLOCKS.remove(worker);
                continue;
            }
            if(job.awaitingFront&&!restoreFront(level,data,job,blueprint)){
                job.status="Aguardando o Construtor retornar à posição frontal.";
                job.workers.keySet().forEach(CLOCKS::remove);
                continue;
            }
            if(budget<=0)continue;
            if(job.workers.isEmpty()||job.status.startsWith("Construindo"))job.status="Aguardando trabalhadores disponíveis.";
            budget-=planSequence(level,data,job,blueprint,Math.min(budget,32));
            var need=materialWaiting(data,job);
            if(need!=null)noteMissing(level,data,job,need);
            // Keep reservations that are still in the consecutive window. Legacy jobs could save
            // tasks beyond a missing cell; preserve their earned ticks for when that cell comes up.
            for(var task:List.copyOf(job.tasks.values()))if(!job.sequence.contains(task.index)){
                suspend(job,task.worker);
                CLOCKS.remove(task.worker);
                data.setDirty();
            }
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
                if(task==null&&BuilderSupply.fetching(worker)){
                    if(resupply(level,data,job,blueprint,station,worker))continue;
                    BuilderSupply.stopFetching(worker);
                }
                if(task==null&&BuilderSupply.clearStock(level,data,station,worker)){
                    job.status="Depositando excedentes.";
                    continue;
                }
                int role=entry.getValue();
                if(role<0){
                    role=0;
                    while(role<4&&job.workers.containsValue(role))role++;
                    if(role==4){if(task==null)resupply(level,data,job,blueprint,station,worker);continue;}
                    BuilderAccess.takeStand(level,data,job,blueprint,role,worker);
                    if(job.standingPosition(worker.getUUID())==null){
                        job.status=role==0?"Aguardando uma posição segura na frente da obra.":"Procurando uma posição segura fora da obra.";
                        continue;
                    }
                    job.workers.put(worker.getUUID(),role);
                    data.setDirty();
                }
                if(task==null)task=reserve(data,job,worker);
                if(task==null){
                    if(data.charge<=100)job.needsCharge=true;
                    if(role==0&&!BuilderAccess.inShell(job,blueprint,job.standingPosition(worker.getUUID()),role)){
                        BuilderAccess.takeStand(level,data,job,blueprint,role,worker);
                        if(job.standingPosition(worker.getUUID())==null)
                            job.status="Aguardando uma posição segura na frente da obra.";
                    }else if(!resupply(level,data,job,blueprint,station,worker))
                        BuilderAccess.takeStand(level,data,job,blueprint,role,worker);
                    continue;
                }
                int delta=previous==null||now-previous.time!=1?0:Math.max(0,Math.min(1,worker.tickCount-previous.age));
                step(level,data,job,blueprint,station,worker,task,delta);
                if(task.presentAt==now)
                    CLOCKS.put(worker.getUUID(),new Sample(now,worker.tickCount));
            }
            long now=level.getGameTime();
            if(materialWaiting(data,job)==null&&(job.lastPlacementAt==now
                    ||job.tasks.values().stream().anyMatch(task->task.lastActive>=now-1)))
                job.status="Construindo "+blueprint.name+".";
            while(job.orderStart<job.order.length&&job.done.get(job.order[job.orderStart]))job.orderStart++;
            job.cursor=job.orderStart;
        }
        for(var s:EmploymentData.get(origin).stations())if(s.active&&s.profession==Profession.BUILDER&&s.worker!=null){var l=origin.getServer().getLevel(s.dimension);if(l==null||!(l.getEntity(s.worker) instanceof Villager v)||v.isNoAi()||!Employment.valid(l,s.worker)||!ownsNavigation(v))continue;var active=data.assigned(s.worker);if(active!=null&&!data.jobs.get(active).paused)continue;
            if(!l.hasChunkAt(s.pos))continue;if(s.industry.getBoolean("builder_return")
                    ||v.getPersistentData().getBoolean("KCIndustrialReturnToPost")
                    ||br.com.kraftcity.industry.ProfessionalReturn.pending(s,v)){
                if(!br.com.kraftcity.industry.ProfessionalReturn.toPost(l,s,v)){
                    s.industry.remove("builder_return");
                    v.getPersistentData().remove("KCIndustrialReturnToPost");
                    s.setChanged();
                }
                continue;
            }if(v.distanceToSqr(Vec3.atCenterOf(s.pos))>625){
                br.com.kraftcity.industry.ProfessionalReturn.toPost(l,s,v);continue;
            }if(v.getNavigation().isDone()||v.tickCount%100==0){
                int x=v.getRandom().nextInt(35)-17,z=v.getRandom().nextInt(35)-17;
                var dest=s.pos.offset(x,1,z);
                if(x*x+z*z>625||!l.hasChunkAt(dest)||ResidentialRoutes.inside(l,dest))continue;
                var route=v.getNavigation().createPath(dest,1);
                if(route!=null&&route.canReach()&&!ResidentialRoutes.entersResidence(l,v.blockPosition(),route))
                    v.getNavigation().moveTo(route,.6);
            }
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
            var blueprint=paper==null?null:data.library.get(paper.schema);
            if(level==null||blueprint==null)continue;
            int index=job.nextCell;
            var at=index<0?null:target(blueprint,job,index);
            var state=at==null?null:expected(blueprint,job,index);
            var item=job.blocked!=null&&job.materialBlocked?job.blocked.item():state==null?Items.AIR:Blueprint.material(state);
            LOG.info("Builder stall job={} dimension={} cursor={} target={} expected={} actual={} item={} stock={} charge={} sincePlacement={} status={}",
                job.id,job.dimension.location(),job.cursor,at,state,at!=null&&level.hasChunkAt(at)?level.getBlockState(at):null,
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
    private static boolean restoreFront(ServerLevel level,BuilderData data,BuilderData.Job job,Blueprint blueprint){
        for(var entry:job.workers.entrySet())if(entry.getValue()==0){
            if(!(level.getEntity(entry.getKey()) instanceof Villager worker)||worker.isNoAi()||!ownsNavigation(worker))
                return false;
            if(BuilderSupply.fetching(worker))BuilderSupply.stopFetching(worker);
            if(!BuilderAccess.takeStand(level,data,job,blueprint,0,worker))return false;
            break;
        }
        job.awaitingFront=false;
        data.setDirty();
        return true;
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
            if(window.size()>0&&pos.getY()!=layer)break;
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
            int next=ready(level,job,blueprint,index)
                    &&structureReady(level,job,blueprint,index)?index:-1;
            if(next<0&&window.isEmpty())next=nextSupport(level,job,blueprint,index);
            if(next<0){
                if(window.isEmpty())job.status="Aguardando suporte em "+pos.toShortString()+".";
                break;
            }
            if(blockedMaterial(data,job,index,intended,reserved))break;
            if(job.retry.getOrDefault(next,0L)>level.getGameTime())break;
            if(next!=index&&!canPlaceGroup(level,job,blueprint,next)){
                job.status="Conflito preservado em "+target(blueprint,job,next).toShortString()+".";
                break;
            }
            if(next!=index)reserved.add(intended);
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
            job.status="Aguardando material: "+item.getDescription().getString();
            return true;
        }
        return false;
    }

    /** Find a real prerequisite of the first cell, including attached blocks that precede their support. */
    private static int nextSupport(ServerLevel level,BuilderData.Job job,Blueprint blueprint,int index){
        var visited=new HashSet<Integer>();
        while(visited.add(index)){
            var pos=target(blueprint,job,index);
            var state=expected(blueprint,job,index);
            if(!level.hasChunkAt(pos))return -1;
            if(ready(level,job,blueprint,index)&&structureReady(level,job,blueprint,index))return index;
            var supporting=supportingCell(level,job,blueprint,index,pos,state);
            if(supporting==null)return -1;
            index=supporting;
        }
        return -1;
    }

    private static Integer supportingCell(ServerLevel level,BuilderData.Job job,Blueprint blueprint,int index,
                                           BlockPos pos,BlockState state){
        var blk=state.getBlock();
        if(state.hasProperty(BlockStateProperties.ATTACH_FACE)){
            var support=switch(state.getValue(BlockStateProperties.ATTACH_FACE)){
                case FLOOR->Direction.DOWN;
                case CEILING->Direction.UP;
                case WALL->state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
            };
            return pendingSupport(level,job,blueprint,pos,support);
        }
        if(blk instanceof WallTorchBlock||blk instanceof LadderBlock||blk instanceof WallSignBlock
                ||blk instanceof WallBannerBlock||blk instanceof TripWireHookBlock||blk instanceof WallSkullBlock)
            return pendingSupport(level,job,blueprint,pos,state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite());
        if(blk instanceof LanternBlock)
            return pendingSupport(level,job,blueprint,pos,state.getValue(BlockStateProperties.HANGING)?Direction.UP:Direction.DOWN);
        var below=pendingSupport(level,job,blueprint,pos,Direction.DOWN);
        if(below!=null||!state.canSurvive(level,pos)||blk instanceof FallingBlock)return below;
        for(var side:List.of(Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST,Direction.UP)){
            var candidate=pendingSupport(level,job,blueprint,pos,side);
            if(candidate!=null&&candidate!=index&&ready(level,job,blueprint,candidate))
                return candidate;
        }
        return null;
    }

    private static Integer pendingSupport(ServerLevel level,BuilderData.Job job,Blueprint blueprint,BlockPos pos,Direction side){
        var support=pos.relative(side);
        if(!level.hasChunkAt(support))return null;
        var local=blueprint.untransform(support.subtract(job.origin),job.rotation,job.mirror);
        var candidate=blueprint.indices.get(local);
        if(candidate==null||job.done.get(candidate)||worldMatches(level,job,blueprint,candidate))return null;
        return primary(blueprint,candidate);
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
        var front=BuilderAccess.front(job);
        var extent=blueprint.transformedSize(job.rotation);
        for(int i=0;i<order.length;i++){
            var offset=Blueprint.transform(blueprint.cells.get(i).pos(),blueprint.size,job.rotation,job.mirror);
            int rank=SchematicPlacement.rowOrder(offset,extent,front);
            order[i]=((long)rank<<32)|i;
        }
        Arrays.sort(order);
        return Arrays.stream(order).mapToInt(value->(int)value).toArray();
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

    private static void noteMissing(ServerLevel level,BuilderData data,BuilderData.Job job,BuilderData.Missing need){
        var previous=job.notified.get(need.item());
        if(previous!=null){
            if(need.amount()>previous){job.notified.put(need.item(),need.amount());data.setDirty();}
            return;
        }
        var owner=level.getServer().getPlayerList().getPlayer(job.owner);
        if(owner==null)return;
        var message=net.minecraft.network.chat.Component.translatable("message.kraftcity.builder_missing",need.item().getDescription());
        owner.sendSystemMessage(net.minecraft.network.chat.Component.literal("[KraftCity] ").append(message));
        job.notified.put(need.item(),need.amount());
        data.setDirty();
    }

    private static void refreshMissing(BuilderData data,BuilderData.Job job){
        if(job.notified.entrySet().removeIf(entry->has(data.stock,entry.getKey(),entry.getValue())))data.setDirty();
    }

    private static boolean structureReady(ServerLevel level,BuilderData.Job job,Blueprint blueprint,int index){
        var cell=blueprint.cells.get(index);
        if(cell.pos().getY()==0||!cell.state().getMaterial().blocksMotion())return true;
        Integer below=blueprint.indices.get(cell.pos().below());
        return below==null||worldMatches(level,job,blueprint,below);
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
    public static void recruit(ServerLevel l,BuilderData d,BuilderData.Job j,Blueprint b){if(j.workers.size()>=6||!IndustrialWork.day(l))return;
        EmploymentData.get(l).stations().stream().filter(s->s.active&&s.profession==Profession.BUILDER&&s.worker!=null&&s.dimension.equals(l.dimension())&&s.pos.distSqr(j.origin)<=22500&&s.industry.getLong("builder_retry")<=l.getGameTime()&&d.assigned(s.worker)==null&&l.getEntity(s.worker) instanceof Villager v&&v.isAlive()&&!v.isSleeping()&&!v.isNoAi()&&Employment.valid(l,s.worker)).sorted(Comparator.<EmploymentData.Station>comparingDouble(s->s.pos.distSqr(j.origin)).thenComparing(s->s.id.toString())).limit(6-j.workers.size()).forEach(s->{j.workers.put(s.worker,-1);d.setDirty();});
    }
    public static BlockPos spot(ServerLevel level,Blueprint blueprint,BuilderData.Job job,int role,Villager worker){
        return BuilderAccess.spot(level,blueprint,job,role,worker);
    }

    public static void step(ServerLevel level,BuilderData data,BuilderData.Job job,Blueprint blueprint,EmploymentData.Station station,
                            Villager worker,BuilderData.Task task,int ticks){
        if(!level.getServer().isSameThread()||ticks<0||ticks>20)throw new IllegalArgumentException("Invalid builder tick");
        if(job.paused||job.cancelled||!ownsNavigation(worker)||!Employment.valid(level,worker.getUUID())
                ||!worker.getUUID().equals(station.worker)||!task.worker.equals(worker.getUUID()))return;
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
        if(!ready(level,job,blueprint,index)||!structureReady(level,job,blueprint,index)){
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
                noteMissing(level,data,job,need);
            }
            defer(level,data,job,task,"Aguardando material: "+missing.getDescription().getString());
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
            job.status="Aguardando acesso à posição fixa.";
            return;
        }
        task.presentAt=level.getGameTime();
        if(br.com.kraftcity.industry.ProfessionalReturn.pending(station,worker))
            br.com.kraftcity.industry.ProfessionalReturn.complete(worker);
        var direction=Vec3.atCenterOf(pos).subtract(worker.getEyePosition());
        float yaw=(float)Math.toDegrees(Math.atan2(direction.z,direction.x))-90F;
        float turn=net.minecraft.util.Mth.approachDegrees(worker.getYRot(),yaw,25F);
        worker.setYRot(turn);
        worker.setYBodyRot(turn);
        worker.getLookControl().setLookAt(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,30F,30F);
        var progress=WorkforceData.get(level).progress(worker.getUUID(),Profession.BUILDER.id());
        int duration=ticksPerBlock(progress.level())*targets.size();
        if(ticks==0)return;
        task.lastActive=level.getGameTime();
        task.elapsed=Math.min(duration,task.elapsed+ticks);
        data.setDirty();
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
        if(placed==0){
            defer(level,data,job,task,"Colocação impedida em "+pos.toShortString()+".");
            return;
        }
        job.tasks.remove(index);
        job.placed+=placed;
        job.lastPlacementAt=level.getGameTime();
        job.nextMaterialCheck=0;
        int earned=0;
        for(int part:parts)if(!job.creditedPlacements.get(part)){
            job.creditedPlacements.set(part);
            earned++;
        }
        if(earned>0)
            WorkforceData.get(level).setProgress(worker.getUUID(),Profession.BUILDER.id(),progress.level(),progress.xp()+earned);
        data.setDirty();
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

    private static int primary(Blueprint blueprint,int index){
        int peer=blueprint.peer(index);
        return peer>=0&&!blueprint.primary(index)?peer:index;
    }

    private static boolean worldMatches(ServerLevel level,BuilderData.Job job,Blueprint blueprint,int index){
        var at=target(blueprint,job,index);
        return level.hasChunkAt(at)&&installed(level,at,level.getBlockState(at),expected(blueprint,job,index));
    }

    private static List<Integer> group(ServerLevel level,Blueprint blueprint,BuilderData.Job job,int index){
        int peer=blueprint.peer(index);
        if(peer<0||worldMatches(level,job,blueprint,peer))return List.of(index);
        return blueprint.primary(index)?List.of(index,peer):List.of(peer,index);
    }

    private static List<BlockPos> positions(ServerLevel level,Blueprint blueprint,BuilderData.Job job,int index){
        return group(level,blueprint,job,index).stream().map(i->target(blueprint,job,i)).toList();
    }

    private static boolean canPlaceGroup(ServerLevel level,BuilderData.Job job,Blueprint blueprint,int index){
        for(int part:group(level,blueprint,job,index)){
            var pos=target(blueprint,job,part);
            if(!level.hasChunkAt(pos)||level.isOutsideBuildHeight(pos)||!level.getWorldBorder().isWithinBounds(pos))return false;
            var desired=expected(blueprint,job,part);
            var old=level.getBlockState(pos);
            if(!BuilderPlanning.replaceable(level,pos,old))return false;
            if(!available(old,desired)&&(!job.replace||old!=job.approved.get(pos)))return false;
        }
        return true;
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
            var blueprint=paper==null?null:data.library.get(paper.schema);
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
    private static boolean ready(ServerLevel l,BuilderData.Job job,Blueprint blueprint,int index){
        var p=target(blueprint,job,index);
        var state=expected(blueprint,job,index);
        if(state.getBlock() instanceof FallingBlock&&!l.getBlockState(p.below()).isFaceSturdy(l,p.below(),Direction.UP))return false;
        for(var side:Direction.values())if(!l.hasChunkAt(p.relative(side)))return false;
        if(state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF)&&state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF)==net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER)return l.getBlockState(p.below()).getBlock()==state.getBlock();
        if(state.getBlock() instanceof BedBlock&&state.getValue(BedBlock.PART)==net.minecraft.world.level.block.state.properties.BedPart.HEAD)return l.getBlockState(p.relative(state.getValue(BedBlock.FACING).getOpposite())).getBlock()==state.getBlock();
        if(!state.canSurvive(l,p))return false;
        if(state.getCollisionShape(l,p).isEmpty()||state.getMaterial().isLiquid())return true;
        for(var side:Direction.values()){
            var neighbor=p.relative(side);
            var support=l.getBlockState(neighbor);
            if(support.isFaceSturdy(l,neighbor,side.getOpposite())||support.getMaterial().blocksMotion()
                    &&!support.getCollisionShape(l,neighbor).isEmpty())return true;
        }
        if(!(state.getBlock() instanceof LeavesBlock)||!state.getValue(LeavesBlock.PERSISTENT))return false;
        // A captured canopy can touch the rest of its leaves at an edge or corner.
        // Require a matching, already installed leaf from this same schematic.
        for(var neighbor:BlockPos.betweenClosed(p.offset(-1,-1,-1),p.offset(1,1,1))){
            var local=blueprint.untransform(neighbor.subtract(job.origin),job.rotation,job.mirror);
            var leaf=blueprint.indices.get(local);
            if(leaf!=null&&leaf!=index&&expected(blueprint,job,leaf).getBlock() instanceof LeavesBlock
                    &&worldMatches(l,job,blueprint,leaf))return true;
        }
        return false;
    }
    private static int place(ServerLevel level,BuilderData data,BuilderData.Job job,Blueprint blueprint,EmploymentData.Station station,
                             Villager worker,BuilderData.Task task){
        var parts=group(level,blueprint,job,task.index);
        var targets=positions(level,blueprint,job,task.index);
        var realOwner=level.getServer().getPlayerList().getPlayer(job.owner);
        var owner=realOwner!=null?realOwner:net.minecraftforge.common.util.FakePlayerFactory.get(level,new com.mojang.authlib.GameProfile(job.owner,"KCBuilder"));
        if(!owner.mayBuild()||!ForgeEventFactory.getMobGriefingEvent(level,worker))return 0;
        var actor=net.minecraftforge.common.util.FakePlayerFactory.get(level,owner.getGameProfile());
        actor.setPos(worker.position());
        for(var pos:targets){
            if(!level.mayInteract(owner,pos)||!IndustrialWork.allowed(level,station,worker,pos,null,"builder_place"))return 0;
            var previous=level.getBlockState(pos);
            if(job.approved.get(pos)==previous&&!BuilderPlanning.mayInspect(level,owner,pos,BuilderPlanning.Access.TERRAIN))return 0;
            if(!previous.isAir()&&MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level,pos,previous,actor)))return 0;
        }
        if(!canReplaceAfterCallbacks(level,job,blueprint,station,worker,task,targets))return 0;
        var costs=materials(level,job,blueprint,task.index);
        if(data.charge<costs.blocks()||debitedStock(data,costs)==null)return 0;
        var drops=new ArrayList<List<ItemStack>>();
        for(var pos:targets){
            var previous=level.getBlockState(pos);
            drops.add(!previous.isAir()&&job.approved.get(pos)==previous&&!previous.requiresCorrectToolForDrops()
                ?Block.getDrops(previous,level,pos,null,actor,ItemStack.EMPTY):List.of());
        }
        var snapshots=new ArrayList<BlockSnapshot>();
        boolean committed=false;
        try{
            for(int i=0;i<parts.size();i++){
                var pos=targets.get(i);
                snapshots.add(BlockSnapshot.create(level.dimension(),level,pos));
                if(!level.setBlock(pos,expected(blueprint,job,parts.get(i)),Block.UPDATE_KNOWN_SHAPE))return 0;
            }
            boolean veto=snapshots.size()==1?ForgeEventFactory.onBlockPlace(actor,snapshots.get(0),Direction.UP)
                    :ForgeEventFactory.onMultiBlockPlace(actor,snapshots,Direction.UP);
            if(veto||job.paused||job.cancelled||job.tasks.get(task.index)!=task
                    ||!Employment.valid(level,worker.getUUID())||!worker.getUUID().equals(station.worker)
                    ||!BuilderAccess.atStand(level,job,worker)||parts.stream().anyMatch(part->!worldMatches(level,job,blueprint,part))
                    ||BuilderSafety.occupied(level,BuilderSafety.area(job,blueprint))
                    ||!safePlacement(level,job,blueprint,worker,parts))return 0;
            var finalStock=debitedStock(data,costs);
            if(finalStock==null||data.charge<costs.blocks())return 0;
            refreshMissing(data,job);
            for(int k=0;k<BuilderData.STORAGE;k++)data.stock.setItem(k,finalStock.getItem(k));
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
                level.sendBlockUpdated(at,snapshots.get(i).getReplacedBlock(),state,Block.UPDATE_ALL);
                level.updateNeighborsAt(at,state.getBlock());
                for(var drop:drops.get(i))Block.popResource(level,at,drop);
            }
            return parts.size();
        }finally{
            if(!committed)for(int i=snapshots.size()-1;i>=0;i--)snapshots.get(i).restore(true,false);
        }
    }

    private static boolean canReplaceAfterCallbacks(ServerLevel level,BuilderData.Job job,Blueprint blueprint,
                                                      EmploymentData.Station station,Villager worker,BuilderData.Task task,
                                                      List<BlockPos> original){
        return !job.paused&&!job.cancelled&&job.tasks.get(task.index)==task
                &&Employment.valid(level,worker.getUUID())&&worker.getUUID().equals(station.worker)
                &&positions(level,blueprint,job,task.index).equals(original)
                &&canPlaceGroup(level,job,blueprint,task.index)&&ready(level,job,blueprint,task.index)
                &&structureReady(level,job,blueprint,task.index)&&BuilderAccess.atStand(level,job,worker)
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
    public static boolean insert(Container c,ItemStack incoming,boolean commit){var stack=incoming.copy();for(int pass=0;pass<2;pass++)for(int i=0;i<BuilderData.STORAGE&&!stack.isEmpty();i++){var at=c.getItem(i);if(pass==0&&ItemStack.isSameItemSameTags(at,stack)&&!at.isEmpty()){int n=Math.min(stack.getCount(),Math.min(c.getMaxStackSize(),at.getMaxStackSize())-at.getCount());if(n>0){if(commit){at.grow(n);c.setChanged();}stack.shrink(n);}}else if(pass==1&&at.isEmpty()){int n=Math.min(stack.getCount(),stack.getMaxStackSize());if(commit){var copy=stack.copy();copy.setCount(n);c.setItem(i,copy);}stack.shrink(n);}}return stack.isEmpty();}
    private static boolean resupply(ServerLevel level,BuilderData data,BuilderData.Job job,Blueprint blueprint,
                                    EmploymentData.Station station,Villager worker){
        if(job.needsCharge&&data.charge>400)job.needsCharge=false;
        if(job.needsCharge&&BuilderSupply.refuel(level,data,station,worker)){
            job.status="Repondo energia.";
            return true;
        }
        String remembered=station.industry.getString("builder_fetch");
        var key=net.minecraft.resources.ResourceLocation.tryParse(remembered);
        var previous=key==null?null:net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(key);
        var requested=new LinkedHashSet<Item>();
        if(previous!=null&&job.shortage.contains(previous))requested.add(previous);
        requested.addAll(job.shortage);
        for(var item:requested){
            if(BuilderSupply.coolingDown(level,worker,item))continue;
            if(level.getGameTime()>=job.nextMaterialCheck){
                job.materialNeeds=requirements(level,job,blueprint);
                job.nextMaterialCheck=level.getGameTime()+20;
            }
            int amount=Math.min(item.getMaxStackSize(),Math.max(0,job.materialNeeds.getOrDefault(item,0)-data.stock.countItem(item)));
            if(amount<=0){job.shortage.remove(item);continue;}
            if(supply(level,data,station,worker,item,amount)){
                refreshMissing(data,job);
                station.industry.putString("builder_fetch",net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(item).toString());
                station.setChanged();
                job.status="Buscando "+item.getDescription().getString()+".";
                return true;
            }
            BuilderSupply.defer(level,worker,item);
        }
        if(!remembered.isEmpty()){
            station.industry.remove("builder_fetch");
            station.setChanged();
        }
        if(materialWaiting(data,job)!=null)job.status="Aguardando material: "+job.blocked.item().getDescription().getString();
        return false;
    }
    static boolean needsWater(ServerLevel l,BlockPos pos,BlockState state){
        var waterlogged=net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;
        if(!state.hasProperty(waterlogged)||!state.getValue(waterlogged))return false;
        if(!l.hasChunkAt(pos))return true;
        var fluid=l.getFluidState(pos);
        return !(fluid.is(Fluids.WATER)&&fluid.isSource());
    }
    private static boolean supply(ServerLevel level,BuilderData data,EmploymentData.Station station,Villager worker,Item item,int amount){
        return BuilderSupply.get(level,data,station,worker,item,amount);
    }
    public static Map<Item,Integer> requirements(ServerLevel l,BuilderData.Job j,Blueprint b){var result=new LinkedHashMap<Item,Integer>();var groups=new HashSet<Integer>();for(int i=0;i<b.cells.size();i++)if(!j.done.get(i)){var state=expected(b,j,i);if(l!=null&&worldMatches(l,j,b,i))continue;if(!j.credits.get(i)){int peer=b.peer(i);if(peer<0||groups.add(Math.min(i,peer))){var item=Blueprint.material(state);if(item!=Items.AIR)result.merge(item,Blueprint.materialAmount(state),Integer::sum);}}if(state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)&&state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)){var pos=target(b,j,i);if(l==null||!l.hasChunkAt(pos)||!l.getFluidState(pos).is(Fluids.WATER)||!l.getFluidState(pos).isSource())result.merge(Items.WATER_BUCKET,1,Integer::sum);}}return result;}
    private static void alert(ServerLevel l,BuilderData.Job j,String kind,String message){long now=l.getGameTime();if(now>=j.alertAt&&now-j.alertAt<300)return;j.alertAt=now;j.alert=kind;var p=l.getServer().getPlayerList().getPlayer(j.owner);if(p!=null){var d=BuilderData.get(l);var b=d.library.get(d.papers.get(j.paper).schema);p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[KraftCity] Construção "+b.name+": "+message));}}
    public static void stop(){CLOCKS.clear();MISSING.clear();BuilderSafety.stop();}
}
