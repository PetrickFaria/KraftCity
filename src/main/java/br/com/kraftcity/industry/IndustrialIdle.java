package br.com.kraftcity.industry;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.ResidentialRoutes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class IndustrialIdle {
    private record Walk(Path path,long resumeAfter,long deadline){}
    static final int WALK_TICKS=100;
    static final int REST_TICKS=60;
    private static final Map<Villager,Walk> WALKS=new WeakHashMap<>();

    private static final Map<Villager,Deque<BlockPos>> RECENT=new WeakHashMap<>();

    private IndustrialIdle(){}

    public static void interrupt(Villager worker){
        var walk=WALKS.remove(worker);
        if(walk!=null&&walk.path()!=null&&worker.getNavigation().getPath()==walk.path())
            worker.getNavigation().stop();
    }

    static void enforceDeadline(Villager worker){
        var walk=WALKS.get(worker);
        if(walk==null||walk.deadline()==0||worker.level().getGameTime()<walk.deadline())return;
        boolean walking=walk.path()!=null&&worker.getNavigation().getPath()==walk.path();
        interrupt(worker);
        if(!(IndustrialWork.ownsNavigation(worker)||br.com.kraftcity.commerce.CommercialWork.ownsNavigation(worker))||!walking&&!worker.getNavigation().isDone())return;
        if(walking)worker.getMoveControl().setWantedPosition(worker.getX(),worker.getY(),worker.getZ(),0);
        pause(worker,worker.level().getGameTime(),true);
    }

    public static void tick(ServerLevel level,EmploymentData.Station station,Villager worker){
        if(worker.isNoAi()||worker.isTrading()||worker.isPassenger()||worker.isInWater())return;
        var area=IndustrialWork.area(level,station);
        if(station.profession==Profession.BEEKEEPER)area=area.expandTowards(0,-1,0);
        var navigation=worker.getNavigation();
        var walk=WALKS.get(worker);
        long now=level.getGameTime();
        if(!area.contains(worker.position().add(0,.01,0))){
            interrupt(worker);
            ProfessionalReturn.recover(level,station,worker,area);
            return;
        }
        boolean industrial=IndustrialWork.industrial(station)||station.profession==Profession.BAKER||station.profession==Profession.GRILL_COOK;
        long deadline=0;
        if(walk!=null&&walk.deadline()>0){
            if(now>=walk.deadline()){
                interrupt(worker);
                pause(worker,now,industrial);
                return;
            }
            deadline=walk.deadline();
        }
        if(walk!=null&&walk.path()!=null){
            if(navigation.getPath()==walk.path()&&!navigation.isDone()
                    &&area.contains(Vec3.atBottomCenterOf(walk.path().getTarget())))return;
            interrupt(worker);
            if(!industrial){
                pause(worker,now,false);
                return;
            }
        }
        if(!navigation.isDone())return;
        if(walk!=null&&now<walk.resumeAfter())return;
        if(walk==null&&!industrial){
            pause(worker,now,false);
            return;
        }
        if(industrial&&deadline==0)deadline=now+WALK_TICKS;
        var recent=RECENT.computeIfAbsent(worker,key->new ArrayDeque<>());
        var start=worker.blockPosition();
        var candidates=new ArrayList<BlockPos>(18);
        boolean preferExterior=ResidentialRoutes.prefersExterior(level,worker);
        for(int i=0;i<18;i++){
            int radius=i<9?5:i<15?9:3;
            var destination=start.offset(worker.getRandom().nextInt(2*radius+1)-radius,
                worker.getRandom().nextInt(3)-1,worker.getRandom().nextInt(2*radius+1)-radius);
            if(destination.distSqr(start)>=4&&valid(level,destination,area)
                    &&(!preferExterior||!ResidentialRoutes.inside(level,destination)))candidates.add(destination);
        }
        candidates.sort(Comparator.comparingDouble(pos->recent.stream()
            .mapToDouble(pos::distSqr).min().orElse(0)*-1));
        for(var destination:candidates){
            var path=navigation.createPath(destination,0);
            if(path!=null&&path.canReach()&&validPath(level,path,area)
                    &&(!preferExterior||!ResidentialRoutes.entersResidence(level,start,path))
                    &&navigation.moveTo(path,Employment.WALK_SPEED)){
                recent.addLast(destination);
                if(recent.size()>6)recent.removeFirst();
                WALKS.put(worker,new Walk(path,0,deadline));
                return;
            }
        }
        if(industrial)WALKS.put(worker,new Walk(null,now+10,deadline));
        else pause(worker,now,false);
    }

    private static void pause(Villager worker,long now,boolean industrial){
        WALKS.put(worker,new Walk(null,now+(industrial?REST_TICKS:35+worker.getRandom().nextInt(66)),0));
        if(worker.getRandom().nextBoolean())
            worker.getLookControl().setLookAt(worker.getX()+worker.getRandom().nextInt(7)-3,
                worker.getEyeY(),worker.getZ()+worker.getRandom().nextInt(7)-3);
    }

    private static boolean validPath(ServerLevel level,Path path,AABB area){
        for(int i=0;i<path.getNodeCount();i++){
            var node=path.getNode(i);
            if(!valid(level,new BlockPos(node.x,node.y,node.z),area))return false;
        }
        return true;
    }

    private static boolean valid(ServerLevel level,BlockPos pos,AABB area){
        var center=Vec3.atBottomCenterOf(pos);
        if(!area.contains(center)||!level.hasChunkAt(pos))return false;
        var feet=level.getBlockState(pos);
        var floor=level.getBlockState(pos.below());
        return !(feet.getBlock() instanceof BushBlock)&&!(floor.getBlock() instanceof FarmlandBlock)
            &&!floor.is(Blocks.MAGMA_BLOCK)&&!feet.is(Blocks.POWDER_SNOW)
            &&!(floor.getBlock() instanceof net.minecraft.world.level.block.CampfireBlock)
            &&!feet.isBurning(level,pos)&&!floor.isBurning(level,pos.below())
            &&level.getFluidState(pos).isEmpty()&&feet.getCollisionShape(level,pos).isEmpty()
            &&level.getBlockState(pos.above()).getCollisionShape(level,pos.above()).isEmpty()
            &&floor.isFaceSturdy(level,pos.below(),Direction.UP);
    }
}
