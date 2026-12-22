package br.com.kraftcity.builder;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.ResidentialLadderRoute;
import br.com.kraftcity.employment.WorkBlock;
import br.com.kraftcity.industry.ProfessionalReturn;
import java.util.LinkedHashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;

public final class BuilderCrew {
    private BuilderCrew(){}

    public static List<BlockPos> idlePositions(BlockPos post,Direction front,int count){
        var left=front.getCounterClockWise();
        var right=front.getClockWise();
        return switch(count){
            case 1->List.of(post.above());
            case 2->List.of(post.relative(left),post.relative(right));
            case 3->List.of(post.relative(left),post.relative(right),post.above());
            case 4->List.of(post.relative(left),post.relative(right),post.relative(left,2),post.relative(right,2));
            default->List.of();
        };
    }

    static void idle(ServerLevel level,BuilderData data,EmploymentData.Station station){
        if(!level.hasChunkAt(station.pos))return;
        var state=level.getBlockState(station.pos);
        if(!state.hasProperty(WorkBlock.FACING))return;
        var front=state.getValue(WorkBlock.FACING);
        var workers=station.workers();
        var nominal=idlePositions(station.pos,front,workers.size());
        var reserved=new LinkedHashSet<>(nominal);
        for(int i=0;i<workers.size();i++){
            var id=workers.get(i);
            if(!(level.getEntity(id) instanceof Villager worker)||worker.isNoAi()
                    ||!Employment.valid(level,id)||!BuilderWork.ownsNavigation(worker))continue;
            var active=data.assigned(id);
            boolean building=active!=null&&!data.jobs.get(active).paused;
            // A job can recruit a worker midway through an existing ladder route.
            if(ResidentialLadderRoute.tick(level,worker,building?Employment.WORK_SPEED:Employment.WALK_SPEED)||building)continue;
            var preferred=nominal.get(i);
            BlockPos feet=preferred;
            if(!usable(level,worker,feet)){
                var fallbacks=new LinkedHashSet<BlockPos>();
                var lateral=front.getClockWise();
                int side=(preferred.getX()-station.pos.getX())*lateral.getStepX()
                    +(preferred.getZ()-station.pos.getZ())*lateral.getStepZ();
                Direction outward=side<0?lateral.getOpposite():lateral;
                for(int distance=1;distance<=2;distance++){
                    fallbacks.add(preferred.relative(outward,distance));
                    fallbacks.add(preferred.relative(front,distance));
                    fallbacks.add(preferred.relative(front.getOpposite(),distance));
                }
                var nearby=List.copyOf(fallbacks);
                fallbacks.add(preferred.above());
                fallbacks.add(preferred.below());
                for(var at:nearby){
                    fallbacks.add(at.above());
                    fallbacks.add(at.below());
                }
                feet=fallbacks.stream().filter(at->!reserved.contains(at)&&!at.equals(station.pos.above())
                    &&usable(level,worker,at)).findFirst().orElse(null);
            }
            if(feet==null)continue;
            reserved.add(feet);
            if(ProfessionalReturn.idleAt(level,worker,feet,front)){
                worker.getPersistentData().remove("KCIndustrialReturnToPost");
                if(station.industry.getBooleanOr("builder_return", false)){
                    station.industry.remove("builder_return");
                    station.setChanged();
                }
            }
        }
    }

    private static boolean usable(ServerLevel level,Villager worker,BlockPos feet){
        return ProfessionalReturn.reachableIdleSpot(level,worker,feet)
            &&level.getEntitiesOfClass(LivingEntity.class,
                worker.getBoundingBox().move(Vec3.atBottomCenterOf(feet).subtract(worker.position())).deflate(.03),
                entity->entity!=worker&&entity.isAlive()).isEmpty();
    }
}
