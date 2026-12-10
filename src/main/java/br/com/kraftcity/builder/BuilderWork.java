package br.com.kraftcity.builder;

import br.com.kraftcity.employment.ResidentialRoutes;

import br.com.kraftcity.employment.*;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.kraftcity.industry.IndustrialWork;
import br.com.kraftcity.industry.FarmerLogistics;
import br.com.kraftcity.logistics.DiscardChests;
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
    private static final Map<UUID,Integer> STALLED=new HashMap<>();
    private static final Map<UUID,Integer> MISSING=new HashMap<>();
    public static boolean builder(EmploymentData.Station s){return s!=null&&s.profession==Profession.BUILDER;}
    public static boolean ownsNavigation(Villager v){return !br.com.kraftcity.employment.ResidentWaterEscape.active(v)&&!br.com.residenciasaldeoes.ResidentialMeals.ownsNavigation(v)&&v.level instanceof ServerLevel l&&builder(EmploymentData.get(l).assigned(v.getUUID()))&&IndustrialWork.day(l)&&!l.isThundering()&&!Employment.fleeing(v)&&!v.isSleeping()&&!v.getPersistentData().contains("residenciasaldeoes_emerald_transfer")&&!v.getPersistentData().contains("residenciasaldeoes_night_door_task")&&!v.getPersistentData().getBoolean("residenciasaldeoes_home_return_forced");}
    public static int level(long xp){return xp>=500?5:xp>=300?4:xp>=150?3:xp>=50?2:1;}
    public static int levelGoal(int level){return switch(level){case 1->50;case 2->150;case 3->300;case 4->500;default->0;};}
    public static int duration(long xp){return (6-level(xp))*20;}
    public static void release(ServerLevel l,UUID worker){var d=BuilderData.get(l);for(var j:d.jobs.values()){j.workers.remove(worker);j.passages.remove(worker);suspend(j,worker);}CLOCKS.remove(worker);MISSING.remove(worker);STALLED.remove(worker);d.setDirty();}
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
            if(blueprint==null||level==null||job.cancelled||job.verified)continue;
            if(!blueprint.problems.isEmpty()){job.status=blueprint.problems.get(0);continue;}
            if(job.paused){
                for(UUID worker:job.workers.keySet())CLOCKS.remove(worker);
                continue;
            }
            if(!level.hasChunkAt(job.origin)){
                for(UUID worker:job.workers.keySet())CLOCKS.remove(worker);
                job.status="Chunk da obra indisponível.";
                continue;
            }
            if(job.reconcileCursor>=0){
                budget-=audit(level,data,job,blueprint,budget,false);
                if(job.reconcileCursor>=0)continue;
            }
            if(job.done.cardinality()==blueprint.cells.size()){
                budget-=audit(level,data,job,blueprint,budget,true);
                continue;
            }
            reconcile(level,data,job);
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
            if(job.workers.isEmpty()||job.status.startsWith("Construindo"))job.status="Aguardando trabalhadores disponíveis.";
            for(var entry:List.copyOf(job.workers.entrySet())){
                var station=EmploymentData.get(level).assigned(entry.getKey());
                if(!builder(station)||!(level.getEntity(entry.getKey()) instanceof Villager worker))continue;
                var previous=CLOCKS.remove(worker.getUUID());
                if(worker.isNoAi()||!ownsNavigation(worker)){
                    suspend(job,worker.getUUID());
                    continue;
                }
                var now=level.getGameTime();
                if(now<job.passages.getOrDefault(worker.getUUID(),0L)){
                    job.status="Liberando espaço para outro Construtor.";
                    continue;
                }
                job.passages.remove(worker.getUUID());
                var task=current(job,worker);
                if(task==null&&BuilderSupply.fetching(worker)){
                    if(resupply(level,data,job,blueprint,station,worker))continue;
                    BuilderSupply.stopFetching(worker);
                }
                if(task==null&&BuilderSupply.clearStock(level,data,station,worker)){
                    job.status="Depositando excedentes.";
                    continue;
                }
                if(entry.getValue()<0){
                    int role=0;
                    while(role<4&&job.workers.containsValue(role))role++;
                    if(role==4){if(task==null)resupply(level,data,job,blueprint,station,worker);continue;}
                    var front=spot(level,blueprint,job,role,worker);
                    // Login or chunk recovery can leave a worker already inside the footprint.
                    boolean atSite=worker.blockPosition().distSqr(job.origin)<=16;
                    if(!atSite&&(front==null||!reach(worker,front,1.12))){
                        job.status="Aguardando acesso à obra.";
                        if(worker.getNavigation().isDone()&&STALLED.merge(worker.getUUID(),1,Integer::sum)>=40){
                            job.workers.remove(worker.getUUID());
                            station.industry.putLong("builder_retry",now+200);
                            station.setChanged();
                            STALLED.remove(worker.getUUID());
                            data.setDirty();
                        }
                        continue;
                    }
                    job.workers.put(worker.getUUID(),role);
                    STALLED.remove(worker.getUUID());
                    data.setDirty();
                }
                if(task==null&&budget>0){
                    int inspected=assign(level,data,job,blueprint,worker,Math.min(budget,32));
                    budget-=inspected;
                    task=current(job,worker);
                }
                if(task==null){
                    if(data.charge<=100)job.needsCharge=true;
                    resupply(level,data,job,blueprint,station,worker);
                    continue;
                }
                int delta=previous==null||now-previous.time!=1?0:Math.max(0,Math.min(1,worker.tickCount-previous.age));
                step(level,data,job,blueprint,station,worker,task,delta);
                if(job.tasks.get(task.index)==task&&task.presentAt==now)
                    CLOCKS.put(worker.getUUID(),new Sample(now,worker.tickCount));
            }
            if(job.tasks.values().stream().anyMatch(task->task.lastActive>=level.getGameTime()-1))job.status="Construindo "+blueprint.name+".";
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
                job.completionCursor=0;
                data.setDirty();
                if(closing)return i-start+1;
            }
        }
        if(closing){
            job.completionCursor=stop;
            if(stop==blueprint.cells.size()){
                job.verified=true;
                job.status="Concluída.";
                job.workers.keySet().forEach(id->returnToPost(level,id));
                job.workers.clear();
                job.tasks.clear();
                job.passages.clear();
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

    private static int assign(ServerLevel level,BuilderData data,BuilderData.Job job,Blueprint blueprint,Villager worker,int budget){
        int selected=-1,inspected=0;
        double nearest=Double.MAX_VALUE;
        int size=blueprint.cells.size();
        int first=job.done.nextClearBit(0);
        if(job.cursor<first||job.cursor>=size)job.cursor=first;
        while(inspected<Math.min(size-first,budget)){
            if(job.cursor>=size)job.cursor=first;
            int i=job.cursor++;
            inspected++;
            if(job.done.get(i)||job.tasks.containsKey(i)||job.retry.getOrDefault(i,0L)>level.getGameTime())continue;
            int primary=primary(blueprint,i);
            if(primary!=i&&!job.done.get(primary)&&!worldMatches(level,job,blueprint,primary))continue;
            int peer=blueprint.peer(i);
            if(peer>=0&&job.tasks.containsKey(peer))continue;
            var pos=target(blueprint,job,i);
            if(!level.hasChunkAt(pos)){
                job.status="Aguardando chunk do bloco "+pos.toShortString()+".";
                continue;
            }
            var state=expected(blueprint,job,i);
            if(installed(level.getBlockState(pos),state)){
                job.done.set(i);
                job.suspended.remove(i);
                data.setDirty();
                continue;
            }
            if(!canPlaceGroup(level,job,blueprint,i)){
                job.status="Conflito preservado em "+pos.toShortString()+".";
                continue;
            }
            if(!ready(level,pos,state)||!structureReady(level,job,blueprint,i)){
                job.status="Aguardando suporte em "+pos.toShortString()+".";
                continue;
            }
            var missing=unavailable(level,data,job,blueprint,i);
            if(missing!=Items.AIR){
                job.shortage.add(missing);
                job.status="Aguardando material: "+missing.getDescription().getString();
                continue;
            }
            if(data.charge<reservedCharge(level,data,job,i)+group(level,blueprint,job,i).size()){
                job.needsCharge=true;
                job.status="Aguardando esmeraldas.";
                continue;
            }
            // Within a tier, prefer stair access and nearby supported work.
            double distance=(double)(pos.getY()-job.origin.getY())*4096
                    +(state.getBlock() instanceof StairBlock?0:256)+pos.distToCenterSqr(worker.position());
            if(distance<nearest){nearest=distance;selected=i;}
        }
        if(selected>=0){
            job.cursor=job.done.nextClearBit(0);
            var task=new BuilderData.Task(selected,worker.getUUID());
            var elapsed=job.suspended.remove(selected);
            task.elapsed=elapsed==null?0:elapsed;
            job.tasks.put(selected,task);
            data.setDirty();
        }
        return inspected;
    }

    private static boolean structureReady(ServerLevel level,BuilderData.Job job,Blueprint blueprint,int index){
        var cell=blueprint.cells.get(index);
        if(cell.pos().getY()==0||!cell.state().getMaterial().blocksMotion())return true;
        Integer below=blueprint.indices.get(cell.pos().below());
        if(below!=null&&!worldMatches(level,job,blueprint,below))return false;
        if(cell.pos().getY()<4)return true;
        boolean roof=cell.pos().getY()==blueprint.highestSolidLayer;
        boolean corner=convexCorner(blueprint,cell.pos());
        boolean innerRoof=roof&&interior(blueprint,cell.pos());
        for(var direction:Direction.Plane.HORIZONTAL){
            var adjacent=cell.pos().relative(direction);
            var neighbor=blueprint.indices.get(adjacent);
            // A wall corner must stay exposed until an adjoining wall can cover its face.
            if(!corner&&neighbor!=null&&plannedSolid(blueprint,adjacent)&&convexCorner(blueprint,adjacent)
                    &&anchored(level,job,blueprint,adjacent)&&!worldMatches(level,job,blueprint,neighbor))return false;
            if(!roof)continue;
            if(!plannedSolidMatches(level,job,blueprint,adjacent.below()))return false;
            if(!innerRoof)continue;
            // Build the supported rim while the ceiling is open for line of sight.
            for(int distance=1;distance<=2;distance++){
                var rim=cell.pos().relative(direction,distance);
                if(!interior(blueprint,rim)&&plannedSolid(blueprint,rim)&&anchored(level,job,blueprint,rim)
                        &&!plannedSolidMatches(level,job,blueprint,rim))return false;
            }
        }
        return true;
    }

    private static boolean anchored(ServerLevel level,BuilderData.Job job,Blueprint blueprint,BlockPos cell){
        var below=blueprint.indices.get(cell.below());
        return below!=null&&worldMatches(level,job,blueprint,below);
    }

    private static boolean plannedSolidMatches(ServerLevel level,BuilderData.Job job,Blueprint blueprint,BlockPos cell){
        return !plannedSolid(blueprint,cell)||worldMatches(level,job,blueprint,blueprint.indices.get(cell));
    }

    private static boolean plannedSolid(Blueprint blueprint,BlockPos cell){
        var index=blueprint.indices.get(cell);
        return index!=null&&blueprint.cells.get(index).state().getMaterial().blocksMotion();
    }

    private static boolean interior(Blueprint blueprint,BlockPos cell){
        for(var direction:Direction.Plane.HORIZONTAL)if(!plannedSolid(blueprint,cell.relative(direction)))return false;
        return true;
    }

    private static boolean convexCorner(Blueprint blueprint,BlockPos cell){
        boolean north=plannedSolid(blueprint,cell.north()),south=plannedSolid(blueprint,cell.south());
        boolean east=plannedSolid(blueprint,cell.east()),west=plannedSolid(blueprint,cell.west());
        return north!=south&&east!=west;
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
                job.passages.remove(id);
                suspend(job,id);
                CLOCKS.remove(id);
                MISSING.remove(id);
                STALLED.remove(id);
                data.setDirty();
            }else if(entity==null)suspend(job,id);
        }
    }
    public static void recruit(ServerLevel l,BuilderData d,BuilderData.Job j,Blueprint b){if(j.workers.size()>=6||!IndustrialWork.day(l))return;
        EmploymentData.get(l).stations().stream().filter(s->s.active&&s.profession==Profession.BUILDER&&s.worker!=null&&s.dimension.equals(l.dimension())&&s.pos.distSqr(j.origin)<=22500&&s.industry.getLong("builder_retry")<=l.getGameTime()&&d.assigned(s.worker)==null&&l.getEntity(s.worker) instanceof Villager v&&v.isAlive()&&!v.isSleeping()&&!v.isNoAi()&&Employment.valid(l,s.worker)).sorted(Comparator.<EmploymentData.Station>comparingDouble(s->s.pos.distSqr(j.origin)).thenComparing(s->s.id.toString())).limit(6-j.workers.size()).forEach(s->{j.workers.put(s.worker,-1);d.setDirty();});
    }
    public static BlockPos spot(ServerLevel l,Blueprint b,BuilderData.Job j,int role,Villager v){var size=b.transformedSize(j.rotation);int front=Math.floorMod(j.rotation,4);int[][] directions={{0,-1},{-1,0},{1,0},{0,1}};int dx=directions[role][0],dz=directions[role][1];if(j.mirror==1)dx=-dx;if(j.mirror==2)dz=-dz;for(int i=0;i<front;i++){int old=dx;dx=-dz;dz=old;}int x=dx<0?-2:dx>0?size.getX()+1:size.getX()/2,z=dz<0?-2:dz>0?size.getZ()+1:size.getZ()/2;
        var base=j.origin.offset(x,0,z);for(int y=2;y>=-3;y--){var at=base.offset(0,y,0);if(l.hasChunkAt(at)&&l.getBlockState(at).getCollisionShape(l,at).isEmpty()&&l.getBlockState(at.above()).getCollisionShape(l,at.above()).isEmpty()&&l.getBlockState(at.below()).isFaceSturdy(l,at.below(),Direction.UP))return at;}return null;
    }
    private static boolean reach(Villager v,BlockPos p,double speed){if(v.distanceToSqr(Vec3.atBottomCenterOf(p))<=2.25){v.getNavigation().stop();return true;}v.getNavigation().moveTo(p.getX()+.5,p.getY(),p.getZ()+.5,speed);return false;}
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
        if(installed(level.getBlockState(pos),state)){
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
        if(!ready(level,pos,state)||!structureReady(level,job,blueprint,index)){
            defer(level,data,job,task,"Aguardando suporte em "+pos.toShortString()+".");
            return;
        }
        var missing=unavailable(level,data,job,blueprint,index);
        if(missing!=Items.AIR){
            job.shortage.add(missing);
            defer(level,data,job,task,"Aguardando material: "+missing.getDescription().getString());
            return;
        }
        if(data.charge<reservedCharge(level,data,job,index)+group(level,blueprint,job,index).size()){
            job.needsCharge=true;
            defer(level,data,job,task,"Aguardando esmeraldas.");
            return;
        }
        var targets=positions(level,blueprint,job,index);
        // Close an elevated roof from the floor underneath. Walking across finished
        // roof cells can leave a worker with no way down after the last opening closes.
        int aboveBase=pos.getY()-job.origin.getY();
        int highestFooting=aboveBase<=3?Integer.MAX_VALUE:pos.getY();
        if(aboveBase>=4&&aboveBase==blueprint.highestSolidLayer&&state.getMaterial().blocksMotion())highestFooting--;
        int travel=BuilderAccess.approach(level,job,task,worker,targets,highestFooting);
        if(travel<0)defer(level,data,job,task,"Aguardando acesso seguro a "+pos.toShortString()+".");
        if(travel!=1){
            task.flightAt=-1;
            if(travel==0)job.status="Caminhando até "+pos.toShortString()+".";
            return;
        }
        task.presentAt=level.getGameTime();
        if(br.com.kraftcity.industry.ProfessionalReturn.pending(station,worker))
            br.com.kraftcity.industry.ProfessionalReturn.complete(worker);
        worker.getLookControl().setLookAt(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,30F,30F);
        var progress=WorkforceData.get(level).progress(worker.getUUID(),Profession.BUILDER.id());
        int duration=(6-progress.level())*20;
        if(ticks>0){
            task.lastActive=level.getGameTime();
            task.elapsed=Math.min(duration,task.elapsed+ticks);
            data.setDirty();
        }
        if(task.elapsed>=Math.max(0,duration-20)&&task.flightAt<0&&ticks>0){
            task.flightAt=level.getGameTime();
            BuilderNetwork.flight(level,worker,pos,state,Math.max(1,duration-task.elapsed));
        }
        if(task.elapsed<duration)return;
        if(!BuilderAccess.canWork(level,worker,targets)||!safePlacement(level,job,worker,targets,state)){
            defer(level,data,job,task,"A saída precisa ficar livre em "+pos.toShortString()+".");
            return;
        }
        int placed=place(level,data,job,blueprint,station,worker,task);
        if(placed==0){
            defer(level,data,job,task,"Colocação impedida em "+pos.toShortString()+".");
            return;
        }
        job.tasks.remove(index);
        job.placed+=placed;
        job.nextMaterialCheck=0;
        WorkforceData.get(level).setProgress(worker.getUUID(),Profession.BUILDER.id(),progress.level(),progress.xp()+placed);
        data.setDirty();
    }

    private static boolean safePlacement(ServerLevel level,BuilderData.Job job,Villager worker,List<BlockPos> targets,BlockState state){
        if(state.getCollisionShape(level,targets.get(0)).isEmpty())return true;
        for(var target:targets){
            var blockers=level.getEntities(worker,new AABB(target),entity->entity.isAlive()&&entity.isPickable());
            if(blockers.isEmpty())continue;
            for(var blocker:blockers)if(blocker instanceof Villager colleague&&job.workers.containsKey(colleague.getUUID()))
                makeRoom(level,job,colleague,targets);
            return false;
        }
        if(!BuilderAccess.leavesExit(level,worker,targets))return false;
        for(var id:job.workers.keySet()){
            if(id.equals(worker.getUUID())||!(level.getEntity(id) instanceof Villager colleague))continue;
            if(!BuilderAccess.leavesExit(level,colleague,targets))return false;
        }
        return true;
    }

    private static void makeRoom(ServerLevel level,BuilderData.Job job,Villager colleague,List<BlockPos> targets){
        var id=colleague.getUUID();
        if(level.getGameTime()<job.passages.getOrDefault(id,0L)||!ownsNavigation(colleague)||colleague.isNoAi())return;
        if(BuilderAccess.stepAside(level,colleague,targets)){
            suspend(job,id);
            job.passages.put(id,level.getGameTime()+35);
        }
    }

    private static int primary(Blueprint blueprint,int index){
        int peer=blueprint.peer(index);
        return peer>=0&&!blueprint.primary(index)?peer:index;
    }

    private static boolean worldMatches(ServerLevel level,BuilderData.Job job,Blueprint blueprint,int index){
        var at=target(blueprint,job,index);
        return level.hasChunkAt(at)&&installed(level.getBlockState(at),expected(blueprint,job,index));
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
            if(level.getBlockEntity(pos)!=null||old.getDestroySpeed(level,pos)<0||!job.replace&&!available(old,desired))return false;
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
        var result=new ArrayList<Materials>();
        for(var other:data.jobs.values()){
            if(other.cancelled||other.paused||other.verified)continue;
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
        job.passages.clear();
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
        job.status="Cancelada. Blocos colocados preservados.";
        for(var id:List.copyOf(job.workers.keySet())){
            CLOCKS.remove(id);
            suspend(job,id);
            returnToPost(level,id);
        }
        job.workers.clear();
        job.tasks.clear();
        job.passages.clear();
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
    private static boolean ready(ServerLevel l,BlockPos p,BlockState state){if(state.getBlock() instanceof FallingBlock&&!l.getBlockState(p.below()).isFaceSturdy(l,p.below(),Direction.UP))return false;for(var side:Direction.values())if(!l.hasChunkAt(p.relative(side)))return false;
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
            if(!previous.isAir()&&MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level,pos,previous,actor)))return 0;
        }
        if(!canReplaceAfterCallbacks(level,job,blueprint,station,worker,task,targets))return 0;
        var costs=materials(level,job,blueprint,task.index);
        if(data.charge<costs.blocks()||debitedStock(data,costs)==null)return 0;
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
                    ||parts.stream().anyMatch(part->!worldMatches(level,job,blueprint,part)))return 0;
            var finalStock=debitedStock(data,costs);
            if(finalStock==null||data.charge<costs.blocks())return 0;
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
                &&canPlaceGroup(level,job,blueprint,task.index)&&BuilderAccess.canWork(level,worker,original);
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
        if(!job.shortage.isEmpty())job.status="Aguardando materiais.";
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
    public static void stop(){CLOCKS.clear();MISSING.clear();STALLED.clear();}
}
