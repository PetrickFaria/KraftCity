package br.com.kraftcity.industry;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.residenciasaldeoes.data.ResidenceData;
import br.com.residenciasaldeoes.mixin.MobGoalsAccessor;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class WolfTrainerWork {
    public static final int RADIUS=50;
    private static final long BITE_INTERVAL=200;
    private static final long EXIT_GRACE=100;
    private static final String CARETAKER="KraftCityCaretaker";
    private static final String BLACKLIST="wolf_blacklist";
    private static final String COLLAR="wolf_collar";
    private static final String BITES="wolf_intimidation";
    private static final Map<Wolf,Control> CONTROLS=new WeakHashMap<>();
    private static final Map<Animal,Flight> FLIGHTS=new WeakHashMap<>();

    private static final class Control {
        UUID defense;
        boolean assigned;
        long defendedAt;
        long nextPatrol;
    }

    private static EmploymentData.Station station(ServerLevel level,Wolf wolf){
        var saved=wolf.getPersistentData();
        if(wolf.getOwnerUUID()!=null||!wolf.isTame()||!saved.hasUUID(CARETAKER))return null;
        var owner=saved.getUUID(CARETAKER);
        var station=EmploymentData.get(level).assigned(owner);
        return station!=null&&station.profession==Profession.WOLF_TRAINER&&station.at(level,station.pos)
            &&Employment.valid(level,owner)?station:null;
    }

    public static boolean managed(ServerLevel level,Wolf wolf){
        return station(level,wolf)!=null;
    }

    static void restoreTaming(Wolf wolf){
        if(wolf.isTame()||wolf.getOwnerUUID()!=null||!wolf.getPersistentData().hasUUID(CARETAKER))return;
        // Vanilla restores taming from a player owner. Professional wolves store the caretaker instead.
        var maximumHealth=wolf.getAttribute(Attributes.MAX_HEALTH);
        var attackDamage=wolf.getAttribute(Attributes.ATTACK_DAMAGE);
        double savedMaximum=maximumHealth.getBaseValue();
        double savedDamage=attackDamage.getBaseValue();
        float savedHealth=wolf.getHealth();
        wolf.setTame(true);
        maximumHealth.setBaseValue(savedMaximum);
        attackDamage.setBaseValue(savedDamage);
        wolf.setHealth(savedHealth);
    }

    static boolean availableForWork(EmploymentData.Station station, Wolf wolf) {
        return wolf.getOwnerUUID() == null && (!wolf.isTame() && !wolf.getPersistentData().hasUUID(CARETAKER)
                || wolf.isTame() && wolf.getPersistentData().hasUUID(CARETAKER)
                    && station.worker.equals(wolf.getPersistentData().getUUID(CARETAKER)));
    }

    public static void tick(ServerLevel level,Wolf wolf){
        if(wolf.getOwnerUUID()!=null||!wolf.isTame()||!wolf.getPersistentData().hasUUID(CARETAKER))return;
        var station=station(level,wolf);
        var control=CONTROLS.get(wolf);
        if(station==null){
            if(control!=null&&control.assigned){
                control.assigned=false;
                control.defense=null;
                WolfRest.wake(wolf);
                wolf.setTarget(null);
                wolf.getNavigation().stop();
            }
            return;
        }
        ButcherWork.recordLinkedWolf(level, station, wolf);
        if(wolf.isOrderedToSit()){
            WolfRest.wake(wolf);
            if(wolf.getTarget()!=null)wolf.setTarget(null);
            return;
        }
        if(control==null){
            control=new Control();
            CONTROLS.put(wolf,control);
            installPatrol(wolf,control);
        }
        control.assigned=true;
        if (IndustrialWork.day(level) || wolf.getTarget() != null) WolfRest.wake(wolf);
        if(station.industry.contains(COLLAR))wolf.setCollarColor(DyeColor.byId(station.industry.getInt(COLLAR)));
        var center=Vec3.atCenterOf(station.pos);
        if(!within(center,wolf.position())){
            if(wolf.getTarget()!=null)wolf.setTarget(null);
            return;
        }
        var defense=control.defense!=null&&level.getEntity(control.defense) instanceof LivingEntity living?living:null;
        if(defensiveTarget(level,control,center,defense)){
            if(wolf.getTarget()!=defense)wolf.setTarget(defense);
            return;
        }
        control.defense=null;
        var previous=wolf.getTarget();
        boolean working=IndustrialWork.day(level);
        if(!working||!validTarget(center,previous)||!selected(station,previous.getType())){
            if(previous!=null){
                wolf.setTarget(null);
                wolf.getNavigation().stop();
            }
            if(working&&wolf.tickCount%10==0){
                var threat=level.getEntitiesOfClass(Mob.class,new AABB(station.pos).inflate(RADIUS),mob->
                    validTarget(center,mob)&&selected(station,mob.getType())&&wolf.hasLineOfSight(mob)).stream()
                    .min(Comparator.comparingDouble(wolf::distanceToSqr)).orElse(null);
                if(threat!=null)wolf.setTarget(threat);
            }
        }
        if(wolf.tickCount%10==0){
            var path=wolf.getNavigation().getPath();
            if(!permits(center,path))wolf.getNavigation().stop();
        }
        if(wolf.tickCount%40==0)prune(level,station,center);
    }

    private static boolean validTarget(Vec3 center,LivingEntity entity){
        return entity instanceof Mob mob&&mob.isAlive()&&within(center,mob.position())&&catalogTarget(mob)
            &&(!(mob instanceof Animal animal)||!(mob.level instanceof ServerLevel level)||!ButcherWork.protectedAnimal(level,animal));
    }

    private static boolean defensiveTarget(ServerLevel level,Control control,Vec3 center,LivingEntity target){
        return control!=null&&target!=null&&target.getUUID().equals(control.defense)
            &&level.getGameTime()-control.defendedAt<=BITE_INTERVAL&&validTarget(center,target);
    }

    public static void defend(ServerLevel level,LivingEntity victim,LivingEntity aggressor){
        if(victim instanceof Wolf wolf){
            defend(level,wolf,station(level,wolf),aggressor);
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
        if(station==null||wolf.isOrderedToSit()||!validTarget(Vec3.atCenterOf(station.pos),aggressor))return;
        var control=CONTROLS.get(wolf);
        if(control==null){
            control=new Control();
            CONTROLS.put(wolf,control);
            installPatrol(wolf,control);
        }
        control.defense=aggressor.getUUID();
        control.defendedAt=level.getGameTime();
        WolfRest.wake(wolf);
        if(wolf.getTarget()!=aggressor)wolf.setTarget(aggressor);
    }

    /** Null keeps the wolf's normal bite for defense and for wolves outside KraftCity management. */
    public static Boolean territorialBite(Wolf wolf,Entity target){
        if(!(wolf.level instanceof ServerLevel level)||wolf.getOwnerUUID()!=null||!wolf.isTame()
            ||!wolf.getPersistentData().hasUUID(CARETAKER))return null;
        var station=station(level,wolf);
        if(station==null)return null;
        if(wolf.isOrderedToSit()||!(target instanceof LivingEntity victim))return false;
        var center=Vec3.atCenterOf(station.pos);
        if(!within(center,wolf.position())||!validTarget(center,victim))return false;
        if(defensiveTarget(level,CONTROLS.get(wolf),center,victim))
            return authorizedBite(level,station,victim,"wolf_defense")?null:false;
        if(!IndustrialWork.day(level)||!selected(station,victim.getType())||!wolf.hasLineOfSight(victim))return false;

        var records=station.industry.getCompound(BITES);
        String key=victim.getStringUUID();
        var record=records.getCompound(key);
        long now=level.getGameTime();
        if(now<record.getLong("next"))return false;
        float maximum=(int)wolf.getAttributeValue(Attributes.ATTACK_DAMAGE);
        int step=Math.min(Integer.MAX_VALUE-1,record.getInt("step"))+1;
        float damage=Math.min(maximum,step);
        if(damage<=0||!authorizedBite(level,station,victim,"wolf_intimidate"))return false;
        if(!records.contains(key)&&records.size()>=128){
            String oldest=records.getAllKeys().stream().filter(id->records.getCompound(id).getLong("next")<=now)
                .min(Comparator.comparingLong(id->records.getCompound(id).getLong("last"))).orElse(null);
            if(oldest==null)return false;
            records.remove(oldest);
        }
        if(!validTarget(center,victim)||!victim.hurt(DamageSource.mobAttack(wolf),damage))return false;
        record.putInt("step",step);
        record.putUUID("wolf",wolf.getUUID());
        record.putLong("next",now+BITE_INTERVAL);
        record.putLong("last",now);
        record.remove("outside");
        records.put(key,record);
        station.industry.put(BITES,records);
        station.setChanged();
        if(step==1&&victim instanceof Animal animal&&!(animal instanceof Enemy||animal instanceof NeutralMob))
            startFlight(animal,wolf,now);
        return true;
    }

    private static boolean authorizedBite(ServerLevel level,EmploymentData.Station station,LivingEntity victim,String action){
        return level.getEntity(station.worker) instanceof Villager trainer
            &&IndustrialWork.allowed(level,station,trainer,victim.blockPosition(),victim,action)
            &&validTarget(Vec3.atCenterOf(station.pos),victim);
    }

    private static void prune(ServerLevel level,EmploymentData.Station station,Vec3 center){
        var records=station.industry.getCompound(BITES);
        long now=level.getGameTime();
        boolean changed=false;
        for(String key:java.util.Set.copyOf(records.getAllKeys())){
            var state=records.getCompound(key);
            var entity=level.getEntity(UUID.fromString(key));
            if(entity!=null&&entity.isAlive()&&within(center,entity.position())){
                if(state.contains("outside")){state.remove("outside");changed=true;}
            }else if(!state.contains("outside")){
                state.putLong("outside",now);
                changed=true;
            }else if(now-state.getLong("outside")>=EXIT_GRACE){
                records.remove(key);
                changed=true;
            }
        }
        if(changed)station.setChanged();
    }

    private static void installPatrol(Wolf wolf,Control control){
        var goals = ((MobGoalsAccessor)wolf).kraftcity$goals();
        goals.addGoal(2, new WolfRest(wolf, level -> station(level, wolf)));
        goals.addGoal(5,new Goal(){
            {setFlags(EnumSet.of(Flag.MOVE));}
            @Override public boolean canUse(){
                return wolf.level instanceof ServerLevel level&&IndustrialWork.day(level)&&station(level,wolf)!=null
                    &&!wolf.isOrderedToSit()&&wolf.getTarget()==null;
            }
            @Override public boolean canContinueToUse(){return canUse();}
            @Override public void tick(){
                if(!(wolf.level instanceof ServerLevel level)||!wolf.getNavigation().isDone()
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
                    var path=wolf.getNavigation().createPath(new BlockPos(target),0);
                    if(path!=null&&path.canReach()&&(returning||permits(center,path))
                        &&wolf.getNavigation().moveTo(path,1))return;
                }
            }
            @Override public void stop(){wolf.getNavigation().stop();}
        });
    }

    public static boolean permitsPath(ServerLevel level,Wolf wolf,Path path){
        var station=station(level,wolf);
        if(station==null||path==null)return true;
        var center=Vec3.atCenterOf(station.pos);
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
        private final Animal animal;
        private final UUID source;
        private final long until;
        private Path path;

        Flight(Animal animal,Wolf wolf,long until){
            this.animal=animal;
            this.source=wolf.getUUID();
            this.until=until;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override public boolean canUse(){
            if(!(animal.level instanceof ServerLevel level)||level.getGameTime()>=until
                ||ButcherWork.protectedAnimal(level,animal)||!(level.getEntity(source) instanceof Wolf wolf)||animal.distanceToSqr(wolf)>144)return false;
            var point=DefaultRandomPos.getPosAway(animal,12,5,wolf.position());
            if(point==null||point.distanceToSqr(wolf.position())<=animal.distanceToSqr(wolf))return false;
            path=animal.getNavigation().createPath(new BlockPos(point),0);
            return path!=null&&path.canReach();
        }

        @Override public void start(){animal.getNavigation().moveTo(path,1.25);}
        @Override public boolean canContinueToUse(){
            return animal.level.getGameTime()<until&&!animal.getNavigation().isDone()
                &&animal.level instanceof ServerLevel level&&!ButcherWork.protectedAnimal(level,animal)&&level.getEntity(source) instanceof Wolf wolf
                &&animal.distanceToSqr(wolf)<=144;
        }
    }

    private static void startFlight(Animal animal,Wolf wolf,long now){
        if(animal.isNoAi()||animal.isPassenger()||animal.isLeashed()||FLIGHTS.containsKey(animal))return;
        var goal=new Flight(animal,wolf,now+120);
        ((MobGoalsAccessor)animal).kraftcity$goals().addGoal(0,goal);
        FLIGHTS.put(animal,goal);
    }

    static void endFlight(Animal animal,boolean removed){
        var goal=FLIGHTS.get(animal);
        if(goal!=null&&(removed||animal.level.getGameTime()>=goal.until)){
            ((MobGoalsAccessor)animal).kraftcity$goals().removeGoal(goal);
            FLIGHTS.remove(animal);
        }
    }

    static boolean within(Vec3 center,Vec3 position){
        return center.distanceToSqr(position)<=RADIUS*(double)RADIUS;
    }

    public static boolean catalogTarget(Mob entity){
        return !(entity instanceof TamableAnimal||entity instanceof AbstractHorse||entity instanceof AbstractVillager
            ||entity instanceof br.com.kraftcity.military.SoldierZombie);
    }

    public static boolean toggleEnemy(EmploymentData.Station station,ResourceLocation type){
        if(!Registry.ENTITY_TYPE.containsKey(type)||type.equals(Registry.ENTITY_TYPE.getKey(EntityType.PLAYER)))return false;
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

    public static boolean selected(EmploymentData.Station station,EntityType<?> type){
        var key=Registry.ENTITY_TYPE.getKey(type);
        return key!=null&&station.industry.getCompound(BLACKLIST).getBoolean(key.toString());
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
