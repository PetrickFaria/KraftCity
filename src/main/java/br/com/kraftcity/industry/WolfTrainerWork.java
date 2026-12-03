package br.com.kraftcity.industry;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class WolfTrainerWork {
    public static final int RADIUS=100;
    private static final String CARETAKER="KraftCityCaretaker";
    private static final String BLACKLIST="wolf_blacklist";
    private static final String COLLAR="wolf_collar";
    private static final Map<Wolf,UUID> TARGETS=new WeakHashMap<>();

    public static void tick(ServerLevel level,Wolf wolf){
        var saved=wolf.getPersistentData();
        if(wolf.getOwnerUUID()!=null||!wolf.isTame()||!saved.hasUUID(CARETAKER))return;
        var worker=saved.getUUID(CARETAKER);
        var station=EmploymentData.get(level).assigned(worker);
        var assigned=station!=null&&station.profession==Profession.WOLF_TRAINER&&station.dimension.equals(level.dimension())
            &&Employment.valid(level,worker);
        if(!assigned||!(level.getEntity(worker) instanceof Villager trainer)||!trainer.isAlive()||wolf.isOrderedToSit()){
            clearTarget(wolf);
            return;
        }
        if(station.industry.contains(COLLAR))wolf.setCollarColor(DyeColor.byId(station.industry.getInt(COLLAR)));
        var center=Vec3.atCenterOf(station.pos);
        if(!within(center,wolf.position())){
            clearTarget(wolf);
            wolf.getNavigation().moveTo(center.x,center.y+1,center.z,1);
            return;
        }
        var previous=TARGETS.get(wolf);
        var threat=previous!=null&&level.getEntity(previous) instanceof LivingEntity living?living:null;
        if(!isThreat(station,center,threat)){
            clearTarget(wolf);
            threat=level.getEntitiesOfClass(Mob.class,new AABB(station.pos).inflate(RADIUS),
                mob->isThreat(station,center,mob)).stream()
                .min(Comparator.comparingDouble(wolf::distanceToSqr)).orElse(null);
        }
        if(threat!=null){
            wolf.setTarget(threat);
            if(wolf.getTarget()==threat)TARGETS.put(wolf,threat.getUUID());
        }else if(wolf.distanceToSqr(trainer)>16&&!wolf.isAngry()&&within(center,trainer.position())){
            wolf.getNavigation().moveTo(trainer,1);
        }
    }

    private static boolean isThreat(EmploymentData.Station station,Vec3 center,LivingEntity entity){
        if(!(entity instanceof Mob mob)||!mob.isAlive()||!within(center,mob.position())
                ||mob instanceof TamableAnimal||mob instanceof AbstractHorse||mob instanceof AbstractVillager
                ||mob instanceof br.com.kraftcity.military.SoldierZombie)return false;
        String type=Registry.ENTITY_TYPE.getKey(mob.getType()).toString();
        return station.industry.getCompound(BLACKLIST).getBoolean(type)
            ||mob instanceof Enemy&&!(mob instanceof Creeper);
    }

    static boolean within(Vec3 center,Vec3 position){
        return center.distanceToSqr(position)<=RADIUS*(double)RADIUS;
    }

    private static void clearTarget(Wolf wolf){
        var previous=TARGETS.remove(wolf);
        if(previous!=null&&wolf.getTarget()!=null&&previous.equals(wolf.getTarget().getUUID())){
            wolf.setTarget(null);
            wolf.getNavigation().stop();
        }
    }

    public static boolean toggleEnemy(EmploymentData.Station station,ResourceLocation type){
        if(!Registry.ENTITY_TYPE.containsKey(type))return false;
        var list=station.industry.getCompound(BLACKLIST);
        if(list.contains(type.toString()))list.remove(type.toString());
        else {
            if(list.size()>=128)return false;
            list.putBoolean(type.toString(),true);
        }
        station.industry.put(BLACKLIST,list);
        station.setChanged();
        return true;
    }

    public static String enemies(EmploymentData.Station station){
        return String.join(", ",station.industry.getCompound(BLACKLIST).getAllKeys().stream().sorted().toList());
    }

    public static DyeColor changeCollar(EmploymentData.Station station,int direction){
        int color=station.industry.contains(COLLAR)?station.industry.getInt(COLLAR):DyeColor.RED.getId();
        if(direction!=0){
            color=Math.floorMod(color+Integer.signum(direction),DyeColor.values().length);
            station.industry.putInt(COLLAR,color);
            station.setChanged();
        }
        return DyeColor.byId(color);
    }

    private WolfTrainerWork(){}
}
