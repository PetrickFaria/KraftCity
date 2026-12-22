package br.com.kraftcity.industry;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** A bark marks its target for this trainer's territory, independently of pursuit. */
public final class WolfTerritory {
    private static final String MARKS="KraftCityWolfTerritories";
    private static final int MAX_MARKS=16;
    private static final Map<Mob,Policy> MARKED=new WeakHashMap<>();
    private static long revision;

    private static final class Policy {
        long updatedAt=Long.MIN_VALUE;
        long revision=-1;
        List<Vec3> centers=List.of();
    }

    private WolfTerritory(){}

    static void mark(ServerLevel level,Mob target,EmploymentData.Station post){
        var data=target.getPersistentData();
        var marks=data.getCompoundOrEmpty(MARKS);
        var id=post.id.toString();
        var policy=MARKED.computeIfAbsent(target,key->new Policy());
        if(!br.com.kraftcity.persistence.NbtTypes.contains(marks, id, Tag.TAG_LONG)&&marks.size()>=MAX_MARKS){
            policy.updatedAt=Long.MIN_VALUE;
            centers(level,target);
            if(marks.size()>=MAX_MARKS)return;
        }
        if(!br.com.kraftcity.persistence.NbtTypes.contains(marks, id, Tag.TAG_LONG)||marks.getLongOr(id, 0L)!=Employment.epoch(post)){
            marks.putLong(id,Employment.epoch(post));
            data.put(MARKS,marks);
            MARKED.put(target,policy);
            policy.updatedAt=Long.MIN_VALUE;
        }
    }

    static void joined(Mob target){
        if(br.com.kraftcity.persistence.NbtTypes.contains(target.getPersistentData(),MARKS,Tag.TAG_COMPOUND))MARKED.put(target,new Policy());
    }

    static void removed(Mob target){
        MARKED.remove(target);
    }

    static void policyChanged(){
        revision++;
    }

    static void tick(ServerLevel level,Mob target){
        if(MARKED.containsKey(target)&&target.tickCount%20==0)centers(level,target);
    }

    private static List<Vec3> centers(ServerLevel level,Mob target){
        var policy=MARKED.get(target);
        if(policy==null)return List.of();
        long now=level.getGameTime();
        if(policy.revision==revision&&policy.updatedAt!=Long.MIN_VALUE&&now>=policy.updatedAt
                &&now-policy.updatedAt<20)return policy.centers;
        var data=target.getPersistentData();
        var marks=data.getCompoundOrEmpty(MARKS);
        var active=new ArrayList<Vec3>();
        var posts=EmploymentData.get(level);
        boolean eligible=WolfTrainerWork.catalogTarget(target)&&!WolfTrainerWork.protectedTarget(level,target);
        for(var key:List.copyOf(marks.keySet())){
            var post=eligible?station(posts,key):null;
            boolean valid=post!=null&&post.active&&post.worker!=null&&post.profession==Profession.WOLF_TRAINER
                    &&post.dimension.equals(level.dimension())&&br.com.kraftcity.persistence.NbtTypes.contains(marks, key, Tag.TAG_LONG)
                    &&marks.getLongOr(key, 0L)==Employment.epoch(post)&&WolfTrainerWork.selected(post,target.getType())
                    &&ButcherWork.hasLinkedWolves(post)
                    &&(!level.hasChunkAt(post.pos)||post.at(level,post.pos));
            if(valid)active.add(Vec3.atCenterOf(post.pos));
            else marks.remove(key);
        }
        policy.revision=revision;
        policy.updatedAt=now;
        policy.centers=List.copyOf(active);
        if(marks.isEmpty()){
            data.remove(MARKS);
            MARKED.remove(target);
        }
        return policy.centers;
    }

    private static EmploymentData.Station station(EmploymentData data,String key){
        try{return data.station(UUID.fromString(key));}
        catch(IllegalArgumentException ignored){return null;}
    }

    public static boolean blocksStep(Mob target,int x,int y,int z){
        if(!MARKED.containsKey(target)||!(target.level() instanceof ServerLevel level))return false;
        return crosses(centers(level,target),target.position(),new Vec3(x+.5,y,z+.5));
    }

    public static boolean permitsPath(Mob target,Path path){
        if(path==null||!MARKED.containsKey(target)||!(target.level() instanceof ServerLevel level))return true;
        var areas=centers(level,target);
        var previous=target.position();
        for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++){
            var point=Vec3.atBottomCenterOf(path.getNode(i).asBlockPos());
            if(crosses(areas,previous,point))return false;
            previous=point;
        }
        return true;
    }

    public static Vec3 limitMovement(Mob target,Vec3 movement){
        if(!MARKED.containsKey(target)||!(target.level() instanceof ServerLevel level))return movement;
        var areas=centers(level,target);
        var at=target.position();
        if(!crosses(areas,at,at.add(movement)))return movement;
        var alongX=new Vec3(movement.x,movement.y,0);
        var alongZ=new Vec3(0,movement.y,movement.z);
        var preferred=Math.abs(movement.x)>=Math.abs(movement.z)?alongX:alongZ;
        var other=preferred==alongX?alongZ:alongX;
        if(!crosses(areas,at,at.add(preferred)))return preferred;
        if(!crosses(areas,at,at.add(other)))return other;
        var vertical=new Vec3(0,movement.y,0);
        if(!crosses(areas,at,at.add(vertical)))return vertical;
        return Vec3.ZERO;
    }

    private static boolean crosses(List<Vec3> areas,Vec3 from,Vec3 to){
        for(var center:areas){
            if(WolfTrainerWork.within(center,from))continue;
            if(WolfTrainerWork.within(center,to))return true;
            // A line between two exterior waypoints may clip the curved boundary.
            var step=to.subtract(from);
            double length=step.lengthSqr();
            if(length>0){
                double offset=center.subtract(from).dot(step)/length;
                if(offset>0&&offset<1&&WolfTrainerWork.within(center,from.add(step.scale(offset))))return true;
            }
        }
        return false;
    }
}
