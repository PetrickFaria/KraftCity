package br.com.residenciasaldeoes;

import br.com.kraftcity.builder.BuilderSafety;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.ResidentWaterEscape;
import br.com.kraftcity.employment.ResidentWorkplaceRoutes;
import br.com.kraftcity.industry.FarmerLogistics;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Observes real push contacts. No scheduled resident scans or path recomputation. */
public final class ResidentPassage {
    private static final int OBSERVE_TICKS=10;
    private static final int PASS_TICKS=20;
    private static final int MAX_CONTACTS=4;
    private static final WeakHashMap<Villager,List<Contact>> CONTACTS=new WeakHashMap<>();

    private record Intent(Vec3 target, Vec3 heading) {}

    private static final class Contact {
        final UUID other;
        Vec3 firstStart, secondStart;
        long since, seen, passUntil, steppedAt=-1;
        int winnerId;
        BlockPos siding;
        Contact(Villager first,Villager second,long now){
            other=second.getUUID();
            observe(first,second,now);
        }
        void observe(Villager first,Villager second,long now){
            firstStart=first.position();
            secondStart=second.position();
            since=seen=now;
        }
    }

    public static boolean yieldPush(ServerLevel level,Villager one,Villager two){
        if(one.isSleeping()||two.isSleeping()||one.isPassenger()||two.isPassenger()
                ||one.isNoAi()||two.isNoAi()||!one.isAlive()||!two.isAlive()
                ||one.isInWaterOrBubble()||two.isInWaterOrBubble()
                ||Math.abs(one.getY()-two.getY())>.85)return false;
        var first=one.getId()<two.getId()?one:two;
        var second=first==one?two:one;
        long now=level.getGameTime();
        var records=CONTACTS.get(first);
        Contact contact=null;
        if(records!=null){
            records.removeIf(entry->now-entry.seen>PASS_TICKS);
            for(var entry:records)if(entry.other.equals(second.getUUID())){contact=entry;break;}
        }
        if(contact!=null&&now<contact.passUntil){
            contact.seen=now;
            var yielding=contact.winnerId==first.getId()?second:first;
            if(contact.steppedAt!=now){
                contact.steppedAt=now;
                if(contact.siding!=null)stepAside(level,yielding,contact.siding);
                else if(now-contact.since<5)yielding.setDeltaMovement(yielding.getDeltaMovement().multiply(.25,1,.25));
            }
            // With no siding, allow this pair to finish walking along their existing paths
            // without repeatedly repelling each other. Terrain collisions stay active.
            return true;
        }

        var firstIntent=intent(first);
        var secondIntent=intent(second);
        if(firstIntent==null||secondIntent==null||firstIntent.target.distanceToSqr(secondIntent.target)<1
                ||firstIntent.heading.dot(secondIntent.heading)>-.45)return false;
        var between=second.position().subtract(first.position()).multiply(1,0,1).normalize();
        if(firstIntent.heading.dot(between)<.2||secondIntent.heading.dot(between)>-.2)return false;
        var residences=ResidenceData.get(level);
        if(residences.owner(first.getUUID())==null||residences.owner(second.getUUID())==null)return false;

        if(contact==null){
            if(records==null){
                records=new ArrayList<>(MAX_CONTACTS);
                CONTACTS.put(first,records);
            }
            if(records.size()==MAX_CONTACTS)return false;
            records.add(new Contact(first,second,now));
            return false;
        }
        contact.seen=now;
        double advance=first.position().subtract(contact.firstStart).dot(firstIntent.heading);
        double otherAdvance=second.position().subtract(contact.secondStart).dot(secondIntent.heading);
        if(advance>.32||otherAdvance>.32){
            contact.observe(first,second,now);
            return false;
        }
        if(now-contact.since<OBSERVE_TICKS)return false;
        int a=priority(first),b=priority(second);
        boolean firstWins=a>b||a==b&&first.getUUID().compareTo(second.getUUID())<0;
        var yielding=firstWins?second:first;
        var heading=firstWins?secondIntent.heading:firstIntent.heading;
        contact.winnerId=firstWins?first.getId():second.getId();
        contact.siding=findSiding(level,yielding,heading);
        contact.passUntil=now+PASS_TICKS;
        contact.observe(first,second,now);
        return true;
    }

    private static Intent intent(Villager villager){
        var path=villager.getNavigation().getPath();
        Vec3 from=villager.position();
        if(path!=null&&!path.isDone()){
            for(int i=path.getNextNodeIndex();i<Math.min(path.getNodeCount(),path.getNextNodeIndex()+3);i++){
                var heading=heading(from,path.getEntityPosAtNode(villager,i));
                if(heading.horizontalDistanceSqr()>.07)return new Intent(Vec3.atBottomCenterOf(path.getTarget()),heading.normalize());
            }
        }
        var control=villager.getMoveControl();
        if(!control.hasWanted()||control.getSpeedModifier()<=0)return null;
        var wanted=new Vec3(control.getWantedX(),control.getWantedY(),control.getWantedZ());
        var heading=heading(from,wanted);
        if(heading.horizontalDistanceSqr()<.07)return null;
        var target=villager.getBrain().getMemory(MemoryModuleType.WALK_TARGET)
            .map(walk->walk.getTarget().currentPosition()).orElse(wanted);
        return new Intent(target,heading.normalize());
    }

    private static Vec3 heading(Vec3 from,Vec3 to){return to.subtract(from).multiply(1,0,1);}

    private static int priority(Villager worker){
        if(Employment.fleeing(worker)||ResidentWaterEscape.active(worker)||BuilderSafety.evacuating(worker)
                ||worker.getBrain().hasMemoryValue(MemoryModuleType.IS_PANICKING))return 6;
        if(VillagerResidenceEvents.returningFromWork(worker))return 5;
        if(ResidentialMeals.eating(worker))return 4;
        if(ResidentialMeals.ownsNavigation(worker)||VillagerResidenceEvents.deliveringFragments(worker)
                ||FarmerLogistics.inventoryTrip(worker))return 3;
        return Employment.active(worker)?2:1;
    }

    private static BlockPos findSiding(ServerLevel level,Villager worker,Vec3 heading){
        if(!worker.isOnGround()||worker.onClimbable()||Employment.fleeing(worker)||BuilderSafety.evacuating(worker))return null;
        var forward=Direction.getNearest(heading.x,0,heading.z);
        var right=worker.blockPosition().relative(forward.getClockWise());
        if(clear(level,worker,right,Vec3.atBottomCenterOf(right)))return right;
        var left=worker.blockPosition().relative(forward.getCounterClockWise());
        return clear(level,worker,left,Vec3.atBottomCenterOf(left))?left:null;
    }

    private static boolean clear(ServerLevel level,Villager worker,BlockPos feet,Vec3 destination){
        if(!level.hasChunkAt(feet)||!level.getWorldBorder().isWithinBounds(feet)
                ||!level.getBlockState(feet.below()).isFaceSturdy(level,feet.below(),Direction.UP)
                ||WalkNodeEvaluator.getBlockPathTypeStatic(level,feet.mutable())!=BlockPathTypes.WALKABLE
                ||!ResidentWorkplaceRoutes.canStep(ResidentWorkplaceRoutes.exclusions(level,worker),worker.position(),destination))return false;
        var from=worker.position();
        if(BuilderSafety.hasProtectedSites(level)
                &&!ResidentWorkplaceRoutes.canStep(BuilderSafety.routingAreas(level,worker,new AABB(from,destination).inflate(1)),from,destination))
            return false;
        return level.noCollision(worker,worker.getBoundingBox().move(destination.subtract(from)));
    }

    private static void stepAside(ServerLevel level,Villager worker,BlockPos feet){
        if(!worker.isOnGround()||worker.onClimbable()||Employment.fleeing(worker)||BuilderSafety.evacuating(worker))return;
        var target=Vec3.atBottomCenterOf(feet);
        if(!clear(level,worker,feet,target))return;
        var toward=heading(worker.position(),target);
        if(toward.horizontalDistanceSqr()<.04)return;
        worker.move(MoverType.SELF,toward.normalize().scale(.13));
    }

    private ResidentPassage(){}
}
