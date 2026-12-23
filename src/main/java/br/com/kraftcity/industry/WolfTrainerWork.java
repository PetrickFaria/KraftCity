package br.com.kraftcity.industry;

import net.minecraft.core.registries.BuiltInRegistries;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.aquarium.AquariumAnimals;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.residenciasaldeoes.data.ResidenceData;
import br.com.residenciasaldeoes.mixin.MobGoalsAccessor;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class WolfTrainerWork {
    public static final int RADIUS=50;
    private static final long BITE_INTERVAL=200;
    private static final long EXIT_GRACE=100;
    private static final double BARK_RANGE_SQ=12.25;
    private static final double INTIMIDATION_DISTANCE_SQ=4.41;
    private static final int DEFENSE_RADIUS=RADIUS+6;
    static final String CARETAKER="KraftCityCaretaker";
    private static final String POST = "KCIndustryStation";
    private static final String BLACKLIST="wolf_blacklist";
    private static final String COLLAR="wolf_collar";
    private static final String APPLIED_COLLAR="KraftCityAppliedWolfCollar";
    private static final Map<Wolf,Control> CONTROLS=new WeakHashMap<>();
    private static final Map<Mob,Flight> FLIGHTS=new WeakHashMap<>();
    private static final Map<ServerLevel,Map<UUID,Reservation>> RESERVATIONS=new WeakHashMap<>();
    private static final Map<EmploymentData.Station,Long> NEXT_SCAN=new WeakHashMap<>();
    private record Reservation(UUID wolf,long until){}
    private record Pair(Wolf wolf,Mob target,double distance){}

    private static final class Control {
        UUID defense;
        UUID intimidation;
        boolean assigned;
        long defendedAt;
        long outsideSince=-1;
        long nextPatrol;
        long nextApproach;
        long nextBark;
        long approachProgress;
        double closest;
        UUID unreachable;
        long retryTargetAt;
        BlockPos refusedGate;
        long gateRetry;
        java.lang.ref.WeakReference<WolfRest> rest;
    }

    public static boolean hasProfessionalBond(Wolf wolf) {
        return wolf.isTame() && wolf.getOwnerReference() == null && wolf.getPersistentData().read(CARETAKER, net.minecraft.core.UUIDUtil.CODEC).isPresent();
    }

    static boolean linkedTo(EmploymentData.Station station, Wolf wolf) {
        var saved = wolf.getPersistentData();
        return station.profession == Profession.WOLF_TRAINER && station.worker != null
                && wolf.getOwnerReference() == null && wolf.isTame()
                && saved.read(CARETAKER, net.minecraft.core.UUIDUtil.CODEC).isPresent() && station.worker.equals(saved.read(CARETAKER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow())
                && (!saved.read(POST, net.minecraft.core.UUIDUtil.CODEC).isPresent() || station.id.equals(saved.read(POST, net.minecraft.core.UUIDUtil.CODEC).orElseThrow()));
    }

    static EmploymentData.Station liveAssignment(ServerLevel level, Wolf wolf) {
        var saved = wolf.getPersistentData();
        if (!hasProfessionalBond(wolf)) return null;
        var owner = saved.read(CARETAKER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
        var station = EmploymentData.get(level).assigned(owner);
        return station != null && station.at(level, station.pos) && linkedTo(station, wolf)
                && !ButcherWork.wolfOrphan(station, wolf.getUUID()) ? station : null;
    }

    private static EmploymentData.Station station(ServerLevel level, Wolf wolf) {
        var station = liveAssignment(level, wolf);
        return station != null && Employment.valid(level, station.worker) ? station : null;
    }

    private static EmploymentData.Station orphanPost(ServerLevel level, Wolf wolf) {
        var saved = wolf.getPersistentData();
        if (!saved.read(POST, net.minecraft.core.UUIDUtil.CODEC).isPresent() || liveAssignment(level, wolf) != null) return null;
        var post = EmploymentData.get(level).station(saved.read(POST, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        return post != null && post.profession == Profession.WOLF_TRAINER && post.at(level, post.pos) ? post : null;
    }

    public static boolean managed(ServerLevel level, Wolf wolf){
        return station(level,wolf)!=null;
    }

    public static boolean orphanAt(ServerLevel level, EmploymentData.Station post, Wolf wolf) {
        return wolf.isAlive() && hasProfessionalBond(wolf) && orphanPost(level,wolf) == post;
    }

    public static void releaseTrainer(ServerLevel origin, EmploymentData.Station post) {
        var level = origin.getServer().getLevel(post.dimension);
        if (level != null) {
            for (var wolf : level.getEntitiesOfClass(Wolf.class, AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(post.pos)).inflate(DEFENSE_RADIUS),
                    candidate -> candidate.isAlive() && linkedTo(post, candidate)))
                ButcherWork.recordLinkedWolf(level, post, wolf);
        }
        ButcherWork.orphanWolfRecords(post);
        WolfTerritory.policyChanged();
    }

    public static String populationLabel(ServerLevel level, EmploymentData.Station post) {
        return post.worker == null ? "Lobos em espera: "+ButcherWork.recordedWolfIds(post).size()
                : "Lobos "+ButcherWork.linkedWolfCount(level,post)+"/"+IndustrialRules.husbandryCapacity(level,post);
    }

    public static boolean restoreTaming(Wolf wolf){
        if(wolf.getOwnerReference()!=null||wolf.getPersistentData().read(CARETAKER, net.minecraft.core.UUIDUtil.CODEC).isEmpty())return false;
        if(!wolf.isTame())wolf.setTame(true, false);
        return true;
    }

    static boolean availableForWork(ServerLevel level, EmploymentData.Station station, Wolf wolf) {
        return wolf.getOwnerReference() == null && (!wolf.isTame() && !wolf.getPersistentData().read(CARETAKER, net.minecraft.core.UUIDUtil.CODEC).isPresent()
                || liveAssignment(level, wolf) == station || orphanAt(level, station, wolf));
    }

    public static void tick(ServerLevel level,Wolf wolf){
        if (!hasProfessionalBond(wolf)) return;
        var station=station(level,wolf);
        var control=CONTROLS.get(wolf);
        if (station != null && (control == null || !control.assigned || wolf.tickCount % 20 == 0)) {
            ButcherWork.recordLinkedWolf(level,station,wolf);
            if (ButcherWork.wolfOrphan(station,wolf.getUUID())) station = null;
        }
        if (station == null) {
            var post = orphanPost(level, wolf);
            if (control == null || control.assigned) {
                control = control(wolf);
                release(level,wolf,control);
                control.defense = null;
                control.assigned = false;
                wolf.getNavigation().stop();
                if (post != null) wolf.setOrderedToSit(false);
            }
            if (wolf.getTarget() != null) wolf.setTarget(null);
            if (post != null) ButcherWork.recordOrphanWolf(post, wolf);
            if (post == null || !level.hasChunkAt(post.pos)) WolfRest.settle(wolf,!IndustrialWork.day(level));
            return;
        }
        if (wolf.isOrderedToSit()) {
            if (control != null) {
                release(level,wolf,control);
                control.defense=null;
                if (control.assigned) {
                    wolf.setTarget(null);
                    wolf.getNavigation().stop();
                }
                control.assigned=false;
            }
            WolfRest.wake(wolf);
            return;
        }
        control=control(wolf);
        control.assigned=true;
        boolean working=IndustrialWork.day(level);
        if(working||wolf.getTarget()!=null)WolfRest.wake(wolf);
        if(station.industry.contains(COLLAR)){
            int color=station.industry.getIntOr(COLLAR, 0);
            var saved=wolf.getPersistentData();
            if(!saved.contains(APPLIED_COLLAR)||saved.getIntOr(APPLIED_COLLAR, 0)!=color){
                ((br.com.residenciasaldeoes.mixin.WolfCollarAccessor)wolf).kraftcity$setCollar(DyeColor.byId(color));
                saved.putInt(APPLIED_COLLAR,color);
            }
        }
        var center=Vec3.atCenterOf(station.pos);
        var defense=control.defense!=null&&level.getEntity(control.defense) instanceof LivingEntity living?living:null;
        if(defensiveTarget(level,control,center,defense)&&defenseRange(center,wolf.position())){
            if(wolf.getTarget()!=defense)wolf.setTarget(defense);
        }else{
            if(control.defense!=null){
                control.defense=null;
                wolf.getNavigation().stop();
            }
            var target=control.intimidation!=null&&level.getEntity(control.intimidation) instanceof Mob mob?mob:null;
            if(!working||!within(center,wolf.position())||target==null||!selected(station,target.getType())||!validTarget(center,target)
                    ||!reserve(level,wolf,target)){
                release(level,wolf,control);
                if(wolf.getTarget()!=null){
                    wolf.setTarget(null);
                    wolf.getNavigation().stop();
                }
                if(working&&within(center,wolf.position())&&wolf.tickCount%10==0)assign(level,station,center);
            }else{
                if(wolf.getTarget()!=target)wolf.setTarget(target);
            }
        }
        if(working&&control.defense==null)openPatrolGate(level,station,wolf,control);
        if(wolf.tickCount%10==0&&!permitsPath(level,wolf,wolf.getNavigation().getPath()))wolf.getNavigation().stop();
    }

    private static Control control(Wolf wolf){
        return CONTROLS.computeIfAbsent(wolf,key->{
            var created=new Control();
            installPatrol(key,created);
            return created;
        });
    }

    private static boolean eligible(LivingEntity entity){
        return entity instanceof Mob mob&&mob.isAlive()&&notProtectedKinds(mob)
            &&(!(mob.level() instanceof ServerLevel level)||!protectedTarget(level,mob));
    }

    static boolean protectedTarget(ServerLevel level, Mob mob) {
        if (mob instanceof Bee bee) return ApiaryWork.protectedFromWolves(level, bee);
        if (AquariumAnimals.protectedFromWolves(level, mob)) return true;
        return mob instanceof Animal animal && ButcherWork.protectedFromWolves(level, animal);
    }

    private static boolean validTarget(Vec3 center,LivingEntity entity){
        return entity instanceof Mob mob&&catalogTarget(mob)&&within(center,entity.position())&&eligible(entity);
    }

    private static Map<UUID,Reservation> reservations(ServerLevel level){
        return RESERVATIONS.computeIfAbsent(level,key->new HashMap<>());
    }

    private static boolean reserved(ServerLevel level,UUID target){
        var claims=reservations(level);
        var reservation=claims.get(target);
        if(reservation==null)return false;
        if(reservation.until()>level.getGameTime()&&level.getEntity(reservation.wolf()) instanceof Wolf wolf
                &&wolf.isAlive()&&!wolf.isRemoved()&&!wolf.isOrderedToSit()&&station(level,wolf)!=null)return true;
        claims.remove(target);
        return false;
    }

    private static boolean reserve(ServerLevel level,Wolf wolf,Mob target){
        var claims=reservations(level);
        if(reserved(level,target.getUUID())&&!claims.get(target.getUUID()).wolf().equals(wolf.getUUID()))return false;
        claims.put(target.getUUID(),new Reservation(wolf.getUUID(),level.getGameTime()+EXIT_GRACE));
        return true;
    }

    private static void release(ServerLevel level,Wolf wolf,Control control){
        if(control.intimidation==null)return;
        var claims=reservations(level);
        var reservation=claims.get(control.intimidation);
        if(reservation!=null&&wolf.getUUID().equals(reservation.wolf())){
            claims.remove(control.intimidation);
            if(level.getEntity(control.intimidation) instanceof Mob target)endFlight(target,true);
        }
        control.intimidation=null;
        control.nextBark=0;
        control.nextApproach=0;
    }

    private static void assign(ServerLevel level,EmploymentData.Station station,Vec3 center){
        long now=level.getGameTime();
        if(now<NEXT_SCAN.getOrDefault(station,Long.MIN_VALUE))return;
        NEXT_SCAN.put(station,now+10);
        var search=AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(station.pos)).inflate(RADIUS);
        var wolves=level.getEntitiesOfClass(Wolf.class,search,wolf->wolf.isAlive()&&!wolf.isOrderedToSit()
                &&within(center,wolf.position())&&station(level,wolf)==station);
        if (wolves.stream().allMatch(wolf -> control(wolf).intimidation != null || control(wolf).defense != null)) return;
        // Purge abandoned claims when another pack needs targets, including after a chunk unload.
        reservations(level).values().removeIf(reservation -> reservation.until() <= level.getGameTime());
        var targets=level.getEntitiesOfClass(Mob.class,search,target->selected(station,target.getType())
                &&validTarget(center,target)&&!reserved(level,target.getUUID()));
        var pairs=new ArrayList<Pair>();
        for(var wolf:wolves){
            var state=control(wolf);
            if(state.intimidation!=null||state.defense!=null)continue;
            for(var target:targets){
                if(target.getUUID().equals(state.unreachable)&&now<state.retryTargetAt)continue;
                double distance=wolf.distanceToSqr(target);
                pairs.add(new Pair(wolf,target,distance+(wolf.hasLineOfSight(target)?0:36)));
            }
        }
        pairs.sort(Comparator.comparingDouble(Pair::distance).thenComparing(pair->pair.wolf().getUUID())
                .thenComparing(pair->pair.target().getUUID()));
        for(var pair:pairs){
            var state=control(pair.wolf());
            if(state.intimidation==null&&reserve(level,pair.wolf(),pair.target())){
                state.intimidation=pair.target().getUUID();
                state.closest=pair.wolf().distanceToSqr(pair.target());
                state.approachProgress=now;
                pair.wolf().setTarget(pair.target());
            }
        }
    }

    private static boolean defenseRange(Vec3 center,Vec3 position){
        return center.distanceToSqr(position)<=DEFENSE_RADIUS*(double)DEFENSE_RADIUS;
    }

    private static boolean defensiveTarget(ServerLevel level,Control control,Vec3 center,LivingEntity target){
        if(control==null||!eligible(target)||!target.getUUID().equals(control.defense)
                ||level.getGameTime()-control.defendedAt>BITE_INTERVAL||!defenseRange(center,target.position()))return false;
        if(within(center,target.position()))control.outsideSince=-1;
        else if(control.outsideSince<0)control.outsideSince=level.getGameTime();
        return control.outsideSince<0||level.getGameTime()-control.outsideSince<EXIT_GRACE;
    }

    public static void defend(ServerLevel level,LivingEntity victim,LivingEntity aggressor){
        if(victim instanceof Wolf wolf){
            var station=station(level,wolf);
            if(station==null)return;
            var center=Vec3.atCenterOf(station.pos);
            var state=CONTROLS.get(wolf);
            boolean retaliation=selected(station,aggressor.getType())
                    ||state!=null&&(aggressor.getUUID().equals(state.intimidation)||aggressor.getUUID().equals(state.defense));
            if(retaliation&&eligible(aggressor)&&defenseRange(center,aggressor.position())){
                for(var member:level.getEntitiesOfClass(Wolf.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(station.pos)).inflate(DEFENSE_RADIUS),
                        candidate->candidate.isAlive()&&station(level,candidate)==station))
                    defend(level,member,station,aggressor);
            }else defend(level,wolf,station,aggressor);
            return;
        }
        if(!(victim instanceof Villager villager)
                ||ResidenceData.get(level).owner(villager.getUUID())==null&&!Employment.active(villager))return;
        for(var protector:level.getEntitiesOfClass(Wolf.class,villager.getBoundingBox().inflate(10),
                candidate->candidate.isTame()&&!candidate.isOrderedToSit())){
            var station=station(level,protector);
            if(station!=null&&within(Vec3.atCenterOf(station.pos),villager.position()))
                defend(level,protector,station,aggressor);
        }
    }

    private static void defend(ServerLevel level,Wolf wolf,EmploymentData.Station station,LivingEntity aggressor){
        var center=Vec3.atCenterOf(station.pos);
        if(wolf.isOrderedToSit()||!eligible(aggressor)||!defenseRange(center,wolf.position())
                ||!defenseRange(center,aggressor.position()))return;
        var control=control(wolf);
        release(level,wolf,control);
        if(!aggressor.getUUID().equals(control.defense))control.outsideSince=-1;
        control.defense=aggressor.getUUID();
        control.defendedAt=level.getGameTime();
        WolfRest.wake(wolf);
        if(wolf.getTarget()!=aggressor)wolf.setTarget(aggressor);
    }

    /** Null keeps the wolf's normal bite for defense and for wolves outside KraftCity management. */
    public static Boolean territorialBite(Wolf wolf,Entity target){
        if(!(wolf.level() instanceof ServerLevel level)||wolf.getOwnerReference()!=null||!wolf.isTame()
            ||!wolf.getPersistentData().read(CARETAKER, net.minecraft.core.UUIDUtil.CODEC).isPresent())return null;
        var station=station(level,wolf);
        if(station==null)return false;
        if(wolf.isOrderedToSit()||!(target instanceof LivingEntity victim))return false;
        var center=Vec3.atCenterOf(station.pos);
        var control=control(wolf);
        if(defensiveTarget(level,control,center,victim))
            return defenseRange(center,wolf.position())&&authorizedBite(level,station,victim,"wolf_defense")?null:false;
        return false;
    }

    private static boolean authorizedBite(ServerLevel level,EmploymentData.Station station,LivingEntity victim,String action){
        return level.getEntity(station.worker) instanceof Villager trainer
            &&IndustrialWork.allowed(level,station,trainer,victim.blockPosition(),victim,action)
            &&eligible(victim);
    }

    private static void installPatrol(Wolf wolf,Control control){
        var goals = ((MobGoalsAccessor)wolf).kraftcity$goals();
        var rest=new WolfRest(wolf, level -> {
            var post = station(level, wolf);
            return post == null ? orphanPost(level, wolf) : post;
        }, level -> liveAssignment(level, wolf) == null);
        control.rest=new java.lang.ref.WeakReference<>(rest);
        goals.addGoal(2,rest);
        goals.addGoal(3,new Goal(){
            {setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));}
            @Override public boolean canUse(){
                return control.defense==null&&control.intimidation!=null
                        &&wolf.getTarget() instanceof Mob mob&&control.intimidation.equals(mob.getUUID());
            }
            @Override public boolean canContinueToUse(){return canUse();}
            @Override public void tick(){
                if(wolf.level() instanceof ServerLevel level&&wolf.getTarget() instanceof Mob mob)
                    intimidate(level,wolf,mob,control);
            }
            @Override public void stop(){wolf.getNavigation().stop();}
        });
        goals.addGoal(5,new Goal(){
            {setFlags(EnumSet.of(Flag.MOVE));}
            @Override public boolean canUse(){
                return wolf.level() instanceof ServerLevel level&&IndustrialWork.day(level)&&station(level,wolf)!=null
                    &&!wolf.isOrderedToSit()&&wolf.getTarget()==null;
            }
            @Override public boolean canContinueToUse(){return canUse();}
            @Override public void tick(){
                if(!(wolf.level() instanceof ServerLevel level)||!wolf.getNavigation().isDone()
                        ||level.getGameTime()<control.nextPatrol)return;
                var station=station(level,wolf);
                if(station==null)return;
                var center=Vec3.atCenterOf(station.pos);
                boolean returning=!within(center,wolf.position());
                control.nextPatrol=level.getGameTime()+20+wolf.getRandom().nextInt(30);
                for(int tries=0;tries<6;tries++){
                    var target=returning?DefaultRandomPos.getPosTowards(wolf,16,5,center,Math.PI/3)
                        :DefaultRandomPos.getPos(wolf,16,5);
                    if(target==null||!returning&&!within(center,target)
                        ||returning&&center.distanceToSqr(target)>=center.distanceToSqr(wolf.position()))continue;
                    var path=wolf.getNavigation().createPath(BlockPos.containing(target),0);
                    if(path!=null&&path.canReach()&&(returning||permits(center,path))
                        &&wolf.getNavigation().moveTo(path,1))return;
                }
                // Short supported patrols still work in small pens where the
                // normal, wider random search can miss the available floor.
                int firstDirection = wolf.getRandom().nextInt(4);
                for (int offset = 0; offset < 4; offset++) {
                    var direction = Direction.from2DDataValue((firstDirection + offset) % 4);
                    var candidate = wolf.blockPosition().relative(direction, 2);
                    var feet = Vec3.atBottomCenterOf(candidate);
                    if ((!returning && !within(center, feet))
                            || (returning && center.distanceToSqr(feet) >= center.distanceToSqr(wolf.position()))) continue;
                    var path = wolf.getNavigation().createPath(candidate, 0);
                    if (path != null && path.canReach() && permitsPath(level, wolf, path)
                            && wolf.getNavigation().moveTo(path, 1)) return;
                }
            }
            @Override public void stop(){wolf.getNavigation().stop();}
        });
    }

    private static void intimidate(ServerLevel level, Wolf wolf, Mob target, Control control) {
        var station = station(level, wolf);
        if (station == null || !IndustrialWork.day(level) || !selected(station, target.getType())
                || !validTarget(Vec3.atCenterOf(station.pos), target)) return;
        long now = level.getGameTime();
        double distance = wolf.distanceToSqr(target);
        if(distance+.5<control.closest){
            control.closest=distance;
            control.approachProgress=now;
        }
        boolean stalled=now-control.approachProgress>=60;
        double barkRange=stalled?BARK_RANGE_SQ:INTIMIDATION_DISTANCE_SQ;
        if (distance > barkRange || !wolf.hasLineOfSight(target)) {
            if(stalled){
                control.unreachable=target.getUUID();
                control.retryTargetAt=now+100;
                release(level,wolf,control);
                wolf.setTarget(null);
                wolf.getNavigation().stop();
                return;
            }
            if (now < control.nextApproach) return;
            control.nextApproach = now + 10;
            var towardWolf = wolf.position().subtract(target.position()).multiply(1,0,1).normalize();
            var stop = BlockPos.containing(target.position().add(towardWolf.scale(1.25)));
            var path = wolf.getNavigation().createPath(stop,0);
            // A wolf can finish a waypoint short of its center. Leave room for
            // that tolerance so a completed route reaches the actual bark range.
            double centeredReach = 1.45;
            if(path==null||!path.canReach()||path.getNodeCount()==0
                    ||path.getEntityPosAtNode(wolf,path.getNodeCount()-1).distanceToSqr(target.position())>centeredReach*centeredReach)
                path=wolf.getNavigation().createPath(target,0);
            if (path != null && path.canReach() && permitsPath(level,wolf,path)) wolf.getNavigation().moveTo(path,1.1);
            return;
        }
        if(distance<=INTIMIDATION_DISTANCE_SQ){
            control.approachProgress=now;
            control.closest=distance;
        }
        wolf.getNavigation().stop();
        wolf.getLookControl().setLookAt(target,30,30);
        if (now >= control.nextBark) {
            wolf.playAmbientSound();
            control.nextBark = now + 35;
            WolfTerritory.mark(level,target,station);
        }
        startFlight(target,wolf,station);
    }

    private static void openPatrolGate(ServerLevel level,EmploymentData.Station station,Wolf wolf,Control control){
        var navigation=wolf.getNavigation();
        var path=navigation.getPath();
        if(path==null||path.isDone())return;
        for(int i=path.getNextNodeIndex();i<Math.min(path.getNodeCount(),path.getNextNodeIndex()+3);i++){
            var pos=path.getNode(i).asBlockPos();
            if(!level.hasChunkAt(pos)||wolf.distanceToSqr(Vec3.atCenterOf(pos))>4)continue;
            var state=level.getBlockState(pos);
            if(!(state.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock)
                    ||state.getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN))continue;
            if(!canCrossGate(level,wolf,pos)||!br.com.kraftcity.employment.WorkerGates.openForProfessionalWolf(level,station,wolf,pos)){
                control.refusedGate=pos;
                control.gateRetry=level.getGameTime()+100;
                navigation.stop();
            }
            return;
        }
    }

    public static boolean canCrossGate(ServerLevel level,Wolf wolf,BlockPos pos){
        var control=CONTROLS.get(wolf);
        var rest=control==null?null:control.rest.get();
        if(rest!=null&&rest.canCrossGate(level,pos))return true;
        if(control==null||!control.assigned||control.defense!=null||!IndustrialWork.day(level)
                ||wolf.isOrderedToSit()||wolf.isLeashed()||wolf.isPassenger()
                ||level.getGameTime()<control.gateRetry&&pos.equals(control.refusedGate))return false;
        var station=liveAssignment(level,wolf);
        return station!=null&&IndustrialWork.area(level,station).inflate(1,0,1).contains(Vec3.atBottomCenterOf(pos));
    }

    public static boolean permitsPath(ServerLevel level,Wolf wolf,Path path){
        var station=station(level,wolf);
        if(station==null||path==null)return true;
        var center=Vec3.atCenterOf(station.pos);
        if(defensiveTarget(level,CONTROLS.get(wolf),center,wolf.getTarget())){
            for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++)
                if(!defenseRange(center,Vec3.atCenterOf(path.getNode(i).asBlockPos())))return false;
            return true;
        }
        if(within(center,wolf.position()))return permits(center,path);
        double distance=center.distanceToSqr(wolf.position());
        boolean returningToRest = !IndustrialWork.day(level) && wolf.getTarget()==null;
        double detourLimit = Math.pow(Math.sqrt(distance) + 6, 2);
        double last = distance;
        for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++){
            var node=Vec3.atCenterOf(path.getNode(i).asBlockPos());
            if(within(center,node)){
                for(int j=i+1;j<path.getNodeCount();j++)
                    if(!within(center,Vec3.atCenterOf(path.getNode(j).asBlockPos())))return false;
                return true;
            }
            double next=node.distanceToSqr(center);
            if(next>(returningToRest ? detourLimit : last))return false;
            last=next;
        }
        return last<distance;
    }

    private static boolean permits(Vec3 center,Path path){
        if(path==null)return true;
        for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++)
            if(!within(center,Vec3.atCenterOf(path.getNode(i).asBlockPos())))return false;
        return true;
    }

    private static final class Flight extends Goal {
        private final Mob target;
        private final UUID source;
        private final Vec3 center;
        private Path path;
        private long retryAt;

        Flight(Mob target,Wolf wolf,BlockPos post){
            this.target=target;
            source=wolf.getUUID();
            center=Vec3.atCenterOf(post);
            setFlags(EnumSet.of(Flag.MOVE));
        }

        boolean active(){
            if(!(target.level() instanceof ServerLevel level)||!validTarget(center,target)||!IndustrialWork.day(level))return false;
            var claim=reservations(level).get(target.getUUID());
            return claim!=null&&source.equals(claim.wolf())&&reserved(level,target.getUUID());
        }

        @Override public boolean canUse(){
            if(!active()||target.level().getGameTime()<retryAt)return false;
            retryAt=target.level().getGameTime()+25;
            double distance=target.position().distanceToSqr(center);
            var outward=target.position().subtract(center).multiply(1,0,1).normalize();
            if(outward.lengthSqr()<.001&&target.level() instanceof ServerLevel level&&level.getEntity(source) instanceof Wolf wolf)
                outward=target.position().subtract(wolf.position()).multiply(1,0,1).normalize();
            if(outward.lengthSqr()<.001)outward=new Vec3(1,0,0);
            int paths=0;
            for(int offset:new int[]{0,35,-35,70,-70,100,-100}){
                var heading=outward.yRot((float)Math.toRadians(offset));
                for(int length:new int[]{14,9,5,3,2}){
                    var end=target.position().add(heading.scale(length));
                    if(center.distanceToSqr(end)<=distance)continue;
                    for(int height:new int[]{0,1,-1,2,-2}){
                        var pos=BlockPos.containing(end).above(height);
                        if(!target.level().hasChunkAt(pos)||!target.level().getWorldBorder().isWithinBounds(pos)
                                ||!target.level().getFluidState(pos).isEmpty()
                                ||!target.level().getBlockState(pos).getCollisionShape(target.level(),pos).isEmpty()
                                ||target.level().getBlockState(pos.below()).getCollisionShape(target.level(),pos.below()).isEmpty())continue;
                        if(++paths>8)return false;
                        var candidate=target.getNavigation().createPath(pos,0);
                        if(candidate!=null&&candidate.canReach()&&safe(candidate)&&candidate.getEndNode()!=null
                                &&center.distanceToSqr(Vec3.atBottomCenterOf(candidate.getEndNode().asBlockPos()))>distance+1){
                            path=candidate;
                            return true;
                        }
                    }
                }
            }
            return false;
        }

        private boolean safe(Path candidate){
            BlockPos previous=target.blockPosition();
            for(int index=candidate.getNextNodeIndex();index<candidate.getNodeCount();index++){
                var node=candidate.getNode(index).asBlockPos();
                if(!target.level().hasChunkAt(node)||previous.getY()-node.getY()>2
                        ||!target.level().getFluidState(node).isEmpty()||target.level().getBlockState(node).isBurning(target.level(),node)
                        ||target.level().getBlockState(node.below()).isBurning(target.level(),node.below()))return false;
                previous=node;
            }
            return true;
        }

        @Override public void start(){target.getNavigation().moveTo(path,1.25);}
        @Override public boolean canContinueToUse(){return active()&&!target.getNavigation().isDone();}
        @Override public void stop(){if(target.getNavigation().getPath()==path)target.getNavigation().stop();}
    }

    private static void startFlight(Mob target,Wolf wolf,EmploymentData.Station station){
        if(target.isNoAi()||target.isPassenger()||target.isLeashed()||FLIGHTS.containsKey(target))return;
        var goal=new Flight(target,wolf,station.pos);
        ((MobGoalsAccessor)target).kraftcity$goals().addGoal(0,goal);
        FLIGHTS.put(target,goal);
    }

    static void endFlight(Mob target,boolean removed){
        var goal=FLIGHTS.get(target);
        if(goal!=null&&(removed||!goal.active())){
            ((MobGoalsAccessor)target).kraftcity$goals().removeGoal(goal);
            FLIGHTS.remove(target);
        }
    }

    static boolean within(Vec3 center,Vec3 position){
        return center.distanceToSqr(position)<=RADIUS*(double)RADIUS;
    }

    public static boolean catalogTarget(Mob entity){
        return notProtectedKinds(entity)&&entity.getNavigation() instanceof GroundPathNavigation
                &&(entity.getType().getCategory()!=MobCategory.MONSTER||entity instanceof NeutralMob)
                &&(!(entity instanceof net.minecraft.world.entity.monster.Enemy)||entity instanceof NeutralMob);
    }

    private static boolean notProtectedKinds(Mob entity){
        return !(entity instanceof TamableAnimal||entity instanceof AbstractHorse||entity instanceof AbstractVillager
            ||entity instanceof br.com.kraftcity.military.SoldierZombie);
    }

    public static boolean toggleEnemy(EmploymentData.Station station,Identifier type){
        var entry=net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(type).orElse(null);
        return entry!=null&&entry!=net.minecraft.world.entity.EntityType.PLAYER&&entry.getCategory()!=MobCategory.MONSTER&&toggle(station,type);
    }

    static boolean toggleEnemy(EmploymentData.Station station,Identifier type,Mob probe){
        return catalogTarget(probe)&&toggle(station,type);
    }

    private static boolean toggle(EmploymentData.Station station,Identifier type){
        var list=station.industry.getCompoundOrEmpty(BLACKLIST);
        if(list.contains(type.toString()))list.remove(type.toString());
        else {
            if(list.size()>=128)return false;
            list.putBoolean(type.toString(),true);
        }
        station.industry.put(BLACKLIST,list);
        station.setChanged();
        WolfTerritory.policyChanged();
        return true;
    }

    static void migrateBlacklist(ServerLevel level,EmploymentData.Station station){
        var list=station.industry.getCompoundOrEmpty(BLACKLIST);
        for(var key:List.copyOf(list.keySet())){
            var id=Identifier.tryParse(key);
            var type=id==null?null:net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
            // Retain unavailable mod registrations in case the mod is added back.
            if(type==null&&id!=null&&!id.getNamespace().equals("minecraft"))continue;
            boolean allowed=false;
            if(type!=null)try{allowed=type.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND) instanceof Mob mob&&catalogTarget(mob);}
            catch(RuntimeException ignored){continue;}
            if(!allowed){
                list.remove(key);
                station.setChanged();
                WolfTerritory.policyChanged();
            }
        }
    }

    public static boolean selected(EmploymentData.Station station,EntityType<?> type){
        var key=net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type);
        return key!=null&&station.industry.getCompoundOrEmpty(BLACKLIST).getBooleanOr(key.toString(), false);
    }

    static void preserveCollarOnReassociation(EmploymentData.Station station, Wolf wolf) {
        if (station.industry.contains(COLLAR))
            wolf.getPersistentData().putInt(APPLIED_COLLAR, station.industry.getIntOr(COLLAR, 0));
    }

    public static DyeColor changeCollar(EmploymentData.Station station,int direction){
        int color=station.industry.contains(COLLAR)?station.industry.getIntOr(COLLAR, 0):DyeColor.RED.getId();
        if(direction!=0){
            color=Math.floorMod(color+Integer.signum(direction),DyeColor.values().length);
            station.industry.putInt(COLLAR,color);
            station.setChanged();
        }
        return DyeColor.byId(color);
    }

    private WolfTrainerWork(){}
}
