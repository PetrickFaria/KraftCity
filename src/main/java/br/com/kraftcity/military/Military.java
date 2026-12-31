package br.com.kraftcity.military;

import net.minecraft.core.registries.BuiltInRegistries;

import br.com.kraftcity.equipment.MaterialBow;

import br.com.kraftcity.employment.*;
import br.com.kraftcity.industry.ProfessionalReturn;
import br.com.kraftcity.logistics.ProfessionalSupply;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.data.ResidenceData;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.*;
import net.minecraft.world.damagesource.DamageSource;

/** Server authority. Existing worker UUID, residential claim and station inventory are retained. */
public final class Military {
    public enum Mode { FREE, GUARD, FOLLOW }
    public enum Shift {
        DAY, NIGHT, INTEGRAL;

        static Shift read(String name) {
            return switch (name) {
                case "NIGHT" -> NIGHT;
                case "INTEGRAL" -> INTEGRAL;
                default -> DAY;
            };
        }
    }
    private static final String INTEGRAL_RECOVERY = "KCIntegralRecovery";
    public static final EquipmentSlot[] GEAR={EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND,EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET};
    private static final Set<UUID> TRANSFERRING=new HashSet<>();
    private static final Map<Villager,BlockPos> WEAPON_ROUTES=new WeakHashMap<>();
    public static boolean transferring(UUID id){return TRANSFERRING.contains(id);}
    public static EmploymentData.Station station(LivingEntity v){if(!(v.level() instanceof ServerLevel l))return null;var data=EmploymentData.get(l);var active=data.assigned(v.getUUID());if(active!=null)return active;
        return v instanceof SoldierZombie?data.stations().stream().filter(s->s.military.getBooleanOr("zombie", false)&&s.military.read("identity", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&s.military.read("identity", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(v.getUUID())).findFirst().orElse(null):null;}
    public static boolean military(EmploymentData.Station s){return s!=null&&s.profession==Profession.SOLDIER;}
    public static boolean isSoldier(LivingEntity v){return military(station(v));}
    public static Mode mode(EmploymentData.Station s){String value=s.military.getStringOr("mode", "");if(value.equals("KEEP")||value.equals("MANTER"))return Mode.GUARD;try{return Mode.valueOf(value);}catch(Exception e){return Mode.FREE;}}
    public static Shift shift(EmploymentData.Station s){return Shift.read(s.military.getStringOr("shift", ""));}
    public static int level(long milliXp){return 1+(int)Math.min(4,milliXp/75000);}
    public static int level(ServerLevel l,UUID id){
        var data = WorkforceData.get(l);
        var post = EmploymentData.get(l).assigned(id);
        if (military(post)) {
            var progress = progress(l, post, id);
            return Math.max(levelForKills(progress.kills()), Math.min(5, progress.level()));
        }
        return Math.max(levelForKills(data.soldierKills(id)), Math.min(5, data.progress(id, Profession.SOLDIER.id()).level()));
    }
    public static WorkforceData.Progress progress(ServerLevel level, EmploymentData.Station post, UUID id) {
        var data = WorkforceData.get(level);
        var role = MilitaryRole.of(post);
        data.migrateMilitary(id, role);
        return data.progress(id, role.historyKey());
    }

    public static int levelForKills(long kills){return kills>=125?5:kills>=100?4:kills>=75?3:kills>=50?2:1;}
    public static int progressWidth(int level,long kills,int width){
        if(level>=5)return width;
        int start=level==1?0:level*25;
        int end=level==1?50:start+25;
        return (int)(width*Math.max(0,Math.min(end-start,kills-start))/(end-start));
    }
    static ItemStack weapon(EmploymentData.Station station) {
        var item = station.equipment.getItem(0);
        var role = MilitaryRole.stored(station);
        return item.isEmpty() || role == null || role.acceptsWeapon(item) ? item : ItemStack.EMPTY;
    }

    static boolean rangedWeapon(ItemStack stack){return stack.getItem() instanceof BowItem||stack.getItem() instanceof CrossbowItem;}

    private static boolean rangedGuard(EmploymentData.Station station,ItemStack weapon){
        return mode(station)==Mode.GUARD&&rangedWeapon(weapon);
    }

    private static final int BOW_RANGE=19;
    private static final int GUARD_BOW_RANGE=15;

    private static boolean stationaryArcher(EmploymentData.Station station){
        return rangedGuard(station,weapon(station));
    }

    private static boolean inTargetArea(EmploymentData.Station station,MilitaryArea area,Vec3 target){
        if(!rangedGuard(station, weapon(station)))return area.contains(target);
        return guardPost(station).distanceToSqr(target)<=GUARD_BOW_RANGE*GUARD_BOW_RANGE;
    }

    private static boolean inGuardRange(EmploymentData.Station station,Villager guard,LivingEntity target){
        return withinWeaponRange(weapon(station),guard.distanceToSqr(target));
    }

    private static Vec3 guardPost(EmploymentData.Station station){
        return Vec3.atBottomCenterOf(station.pos.above());
    }

    private static boolean atGuardPost(EmploymentData.Station station,Villager soldier){
        return soldier.distanceToSqr(guardPost(station))<=.0025;
    }

    static boolean atStationaryGuard(EmploymentData.Station station,Villager soldier){
        return rangedGuard(station,weapon(station))&&atGuardPost(station,soldier);
    }

    static boolean defenseAttacker(ServerLevel level,EmploymentData.Station station,Villager soldier,LivingEntity attacker){
        return attacker instanceof Mob&&attacker.level()==level
                &&attacker.isAlive()&&!attacker.isInvulnerable()&&!ally(level,soldier,attacker)
                &&selected(station,attacker)&&mayFight(station,attacker);
    }

    public static boolean defendingDuringTravel(Villager soldier){
        return MilitaryTravelDefense.active(soldier);
    }

    public static boolean defendingResidence(Villager soldier) { return ResidentialDefense.active(soldier); }

    private static boolean withinWeaponRange(ItemStack weapon,double distanceSquared){
        double range=guardWeaponRange(weapon);
        return distanceSquared<=range*range;
    }

    private static int guardWeaponRange(ItemStack weapon){
        return GUARD_BOW_RANGE;
    }

    public static boolean mustEvadeCreeper(EmploymentData.Station station){
        return military(station) && MilitaryRole.of(station) != MilitaryRole.ARCHER;
    }

    public static boolean unpreparedArcher(ServerLevel level, EmploymentData.Station station) {
        return military(station) && MilitaryRole.of(station) == MilitaryRole.ARCHER
                && !MilitaryAmmo.hasShot(level, station);
    }

    public static boolean seekingArcherShelter(Villager soldier) { return MilitaryAmmo.sheltering(soldier); }

    public static void resumeAfterEscape(EmploymentData.Station station,Villager rider) {
        MilitaryMount.stop(rider);
        if(mode(station)==Mode.GUARD) orderGuardReturn(station,rider);
        else if(mode(station)==Mode.FREE) station.military.putBoolean("start_patrol",true);
    }

    public static void evadeMounted(ServerLevel level, EmploymentData.Station station, Villager rider,
                                    List<? extends LivingEntity> threats) {
        var horse=MilitaryMount.ridden(rider);
        if (horse==null || !military(station)) return;
        if (ResidentThreats.safePath(rider,threats,horse.getNavigation().getPath())) return;
        var origin=horse.position();
        var away=origin.subtract(threats.getFirst().position()).multiply(1,0,1).normalize();
        var space=new MilitaryArea(horse.getBoundingBox().inflate(15,4,15));
        var side=new Vec3(-away.z,0,away.x);
        var paths=List.of(away.scale(9), away.scale(7).add(side.scale(4)), away.scale(7).add(side.scale(-4)));
        for (var offset:paths) {
            if (MilitaryMount.move(level,horse,space,origin.add(offset),MilitaryMount.runningSpeed(horse),
                    point->threats.stream().allMatch(threat->point.distanceToSqr(threat.position())+0.03>=
                            Math.min(25,origin.distanceToSqr(threat.position()))))) return;
        }
        MilitaryMount.brake(horse);
    }

    private static boolean mayFight(EmploymentData.Station station,LivingEntity target){
        return !MilitaryHostility.creeper(target)||!mustEvadeCreeper(station);
    }
    public static double health(int level){return 14+4*(Math.min(5,Math.max(1,level))-1);}
    public static void trained(ServerLevel l,EmploymentData.Station s,Villager v,ServerPlayer player){
        if(!s.military.read("player", net.minecraft.core.UUIDUtil.CODEC).isPresent())s.military.store("player", net.minecraft.core.UUIDUtil.CODEC,player.getUUID());
        s.military.store("identity", net.minecraft.core.UUIDUtil.CODEC,v.getUUID());s.military.putBoolean("specialty_history",true);s.military.remove("target");s.military.remove("zombie");v.getPersistentData().putBoolean("KCSoldier",true);
        if(!v.getPersistentData().contains("KraftCityOriginalHealth"))v.getPersistentData().putDouble("KraftCityOriginalHealth",v.getAttribute(Attributes.MAX_HEALTH).getBaseValue());
        stats(l,v);bind(s,v);s.setChanged();
    }
    public static void stats(ServerLevel l,LivingEntity v){
        if(v instanceof Villager&&!v.getPersistentData().contains("KraftCityOriginalHealth"))
            v.getPersistentData().putDouble("KraftCityOriginalHealth",20);
        var a=v.getAttribute(Attributes.MAX_HEALTH);if(a!=null)a.setBaseValue(health(level(l,v.getUUID()))*(MilitaryMount.knight(station(v))?1.5:1));if(v.getHealth()>v.getMaxHealth())v.setHealth(v.getMaxHealth());}
    public static boolean onDuty(ServerLevel l,EmploymentData.Station s){
        long t=Math.floorMod(l.getDayTime(),24000);
        return switch (shift(s)) {
            case DAY -> VillagerResidenceEvents.civilianWorkHours(t);
            case NIGHT -> t >= VillagerResidenceEvents.SUNSET && t < VillagerResidenceEvents.NIGHT_END;
            case INTEGRAL -> true;
        };
    }

    public static boolean restTransition(ServerLevel level,EmploymentData.Station station){
        return switch (shift(station)) {
            case DAY -> VillagerResidenceEvents.sunsetHours(level.getDayTime());
            case NIGHT -> Math.floorMod(level.getDayTime(), 24000) >= VillagerResidenceEvents.NIGHT_END;
            case INTEGRAL -> false;
        };
    }

    public static boolean preparingNightShift(ServerLevel level,EmploymentData.Station station){
        return military(station)&&shift(station)==Shift.NIGHT&&VillagerResidenceEvents.sunsetHours(level.getDayTime());
    }

    public static boolean recovering(EmploymentData.Station station, Villager soldier) {
        return military(station) && shift(station) == Shift.INTEGRAL
            && soldier.getHealth() < soldier.getMaxHealth()
            && (soldier.getHealth() * 2 < soldier.getMaxHealth()
                || soldier.getPersistentData().getBooleanOr(INTEGRAL_RECOVERY, false));
    }

    public static boolean interruptsResidentialRoutine(ServerLevel level, EmploymentData.Station station, Villager soldier) {
        return military(station) && (ResidentialDefense.active(soldier) || MilitaryTravelDefense.active(soldier)
            || ResidentialDefense.find(level, station, soldier) != null);
    }

    private static boolean updateRecovery(EmploymentData.Station station, Villager soldier) {
        var data = soldier.getPersistentData();
        boolean recovering = recovering(station, soldier);
        if (recovering == data.getBooleanOr(INTEGRAL_RECOVERY, false)) return recovering;
        clearTask(soldier, station);
        data.remove(INTEGRAL_RECOVERY);
        if (recovering) {
            data.putBoolean(INTEGRAL_RECOVERY, true);
            ResidentialLadderRoute.cancelCommute(soldier);
        } else {
            if (soldier.isSleeping()) soldier.stopSleeping();
            VillagerResidenceEvents.finishMilitaryRest(soldier);
            resumeAfterMeal(station, soldier);
        }
        return recovering;
    }

    public static boolean canCarryResidentialSupplies(EmploymentData.Station station){
        return !stationaryArcher(station)&&mode(station)!=Mode.FOLLOW;
    }
    public static void residentHealth(ServerLevel level,Villager villager){
        if(isSoldier(villager)){
            stats(level,villager);
            return;
        }
        var data=villager.getPersistentData();
        var health=villager.getAttribute(Attributes.MAX_HEALTH);
        if(health==null)return;
        boolean managed=ResidenceData.get(level).owner(villager.getUUID())!=null||Employment.active(villager);
        if(managed){
            if(!data.contains("KraftCityOriginalHealth"))data.putDouble("KraftCityOriginalHealth",health.getBaseValue());
            health.setBaseValue(14);
        }else if(data.contains("KraftCityOriginalHealth")){
            health.setBaseValue(data.getDoubleOr("KraftCityOriginalHealth", 0D));
            data.remove("KraftCityOriginalHealth");
        }
        if(villager.getHealth()>villager.getMaxHealth())villager.setHealth(villager.getMaxHealth());
    }
    public static void bind(EmploymentData.Station station, Mob worker) {
        for (int index = 0; index < GEAR.length; index++) {
            var stored = station.equipment.getItem(index);
            if (stored.isDamageableItem() && stored.getDamageValue() >= stored.getMaxDamage())
                station.equipment.setItem(index,ItemStack.EMPTY);
            var gear = index == 0 ? weapon(station) : station.equipment.getItem(index);
            if (worker.getItemBySlot(GEAR[index]) != gear) {
                if (index == 0) {
                    worker.stopUsingItem();
                    station.military.remove("drawAt");
                }
                worker.setItemSlot(GEAR[index],gear);
            }
            worker.setDropChance(GEAR[index],0);
        }
        worker.setCanPickUpLoot(false);
        worker.setLeftHanded(false);
    }
    public static void release(ServerLevel l,UUID worker){var s=EmploymentData.get(l).assigned(worker);if(!military(s))return;s.military.remove("target");
        if(MilitaryMount.knight(s)) {
            var world = l.getServer().getLevel(s.dimension);
            if (world != null) MilitaryMount.remove(world,s);
        }
        for(var world:l.getServer().getAllLevels())if(world.getEntity(worker) instanceof SoldierZombie z){for(var slot:GEAR)z.setItemSlot(slot,ItemStack.EMPTY);}else if(world.getEntity(worker) instanceof Villager v){
            v.stopUsingItem();
            for(var slot:GEAR)v.setItemSlot(slot,ItemStack.EMPTY);
            v.getPersistentData().remove("KCSoldier");
            v.getPersistentData().remove(INTEGRAL_RECOVERY);
            MilitaryTravelDefense.remove(v);
            ResidentialDefense.release(v);
        }
        s.setChanged();
    }
    public static boolean selected(EmploymentData.Station station, EntityType<?> type) {
        return selected(station, type, null);
    }

    static boolean selected(EmploymentData.Station station, LivingEntity entity) {
        return selected(station, entity.getType(), entity);
    }

    private static boolean selected(EmploymentData.Station station, EntityType<?> type, LivingEntity entity) {
        var key = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        if (key == null) return false;
        var choices = station.military.getCompoundOrEmpty("blacklist");
        if (choices.contains(key.toString())) return choices.getBooleanOr(key.toString(), false);
        // Keep the existing ranged policy for vanilla Creepers, including charged ones.
        if (type == EntityType.CREEPER) return rangedWeapon(weapon(station));
        if (entity != null) return MilitaryHostility.automaticallyHostile(entity);
        return !type.is(MilitaryHostility.creeperTag()) && !MilitaryHostility.neutral(type, null)
                && MilitaryHostility.hostileType(type);
    }

    public static void select(EmploymentData.Station station, EntityType<?> type, boolean selected) {
        var key = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        if (key == null) return;
        var choices = station.military.getCompoundOrEmpty("blacklist");
        choices.putBoolean(key.toString(), selected);
        station.military.put("blacklist", choices);
        station.setChanged();
    }
    public static boolean protectedArea(ServerLevel level,LivingEntity target){
        return protectedArea(level,target,null,9);
    }

    private static boolean protectedArea(ServerLevel level,LivingEntity target,MilitaryArea area,int workMargin){
        for(var home:ResidenceData.get(level).homes()){
            if(!home.dimension.equals(level.dimension())||level.hasChunkAt(home.pos)
                &&!(level.getBlockEntity(home.pos) instanceof br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity))continue;
            var bounds=home.bounds();
            if((area==null||area.intersects(bounds))&&distanceTo(bounds,target.position())<=25)return true;
        }
        for(var post:EmploymentData.get(level).stations()){
            if(!post.active||post.worker==null||post.sector==Profession.Sector.MILITARY||!post.dimension.equals(level.dimension())
                ||level.hasChunkAt(post.pos)&&(!(level.getBlockEntity(post.pos) instanceof WorkBlockEntity be)||!post.id.equals(be.identity())))continue;
            var bounds = post.sector == Profession.Sector.INDUSTRIAL
                    || workMargin == 9 && post.sector == Profession.Sector.COMMERCIAL
                    ? br.com.kraftcity.industry.IndustrialWork.area(level, post)
                    : AABB.unitCubeFromLowerCorner(Vec3.atLowerCornerOf(post.pos));
            if (protectsWork(area, bounds, target.position(), workMargin)) return true;
            var work=WorkforceData.get(level).worker(post.worker).flatMap(br.com.kraftcity.workforce.WorkerRecord::area);
            if(work.isPresent()&&work.get().dimension().equals(level.dimension())){
                var region=new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(work.get().min()),net.minecraft.world.phys.Vec3.atLowerCornerOf(work.get().max().offset(1,1,1)));
                if (protectsWork(area, region, target.position(), workMargin)) return true;
            }
        }
        var construction=br.com.kraftcity.builder.BuilderData.get(level);
        for(var job:construction.jobs.values()){
            if(job.cancelled||!job.dimension.equals(level.dimension()))continue;
            var paper=construction.papers.get(job.paper);
            var blueprint=paper==null?null:construction.library.get(paper.schema);
            if(blueprint==null||job.done.cardinality()>=blueprint.cells.size())continue;
            var bounds=new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(job.origin),net.minecraft.world.phys.Vec3.atLowerCornerOf(job.origin.offset(blueprint.transformedSize(job.rotation))));
            if (protectsWork(area, bounds, target.position(), workMargin)) return true;
        }
        return false;
    }

    private static boolean protectsWork(MilitaryArea patrol, AABB workplace, Vec3 target, int margin) {
        return (patrol == null || patrol.intersects(margin == 9 ? workplace.inflate(margin) : workplace))
                && distanceTo(workplace, target) <= margin * margin;
    }

    private static double distanceTo(AABB box,Vec3 p){
        double dx=Math.max(0,Math.max(box.minX-p.x,p.x-box.maxX));
        double dy=Math.max(0,Math.max(box.minY-p.y,p.y-box.maxY));
        double dz=Math.max(0,Math.max(box.minZ-p.z,p.z-box.maxZ));
        return dx*dx+dy*dy+dz*dz;
    }

    static Player linkedPlayer(ServerLevel level,EmploymentData.Station station){
        return station.military.read("player", net.minecraft.core.UUIDUtil.CODEC).isPresent()?level.getPlayerByUUID(station.military.read("player", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()):null;
    }

    private static boolean struck(LivingEntity victim,LivingEntity attacker){
        return victim.getLastHurtByMob()==attacker&&victim.tickCount-victim.getLastHurtByMobTimestamp()<100;
    }

    private static boolean ally(ServerLevel level,Villager soldier,LivingEntity candidate){
        return candidate==soldier||candidate==soldier.getVehicle()||candidate instanceof Player||soldier.isAlliedTo(candidate)||candidate.isAlliedTo(soldier)
            ||candidate instanceof Villager&&(ResidenceData.get(level).owner(candidate.getUUID())!=null||Employment.active((Villager)candidate));
    }

    private static int priority(ServerLevel level,EmploymentData.Station station,Villager soldier,LivingEntity candidate,MilitaryArea area){
        if(!(candidate instanceof Mob)||!candidate.isAlive()||candidate.isInvulnerable()||!inTargetArea(station,area,candidate.position())||ally(level,soldier,candidate))
            return Integer.MAX_VALUE;
        if(!selected(station,candidate)||!mayFight(station,candidate)
                ||MilitaryTravelDefense.rejects(soldier,candidate))return Integer.MAX_VALUE;
        if(mode(station)==Mode.FOLLOW){
            var player=linkedPlayer(level,station);
            if(player!=null&&area.contains(player.position())){
                if(struck(player,candidate))return 0;
                var orders=station.military.getCompoundOrEmpty("orders");
                String key=candidate.getUUID().toString();
                if(candidate.distanceToSqr(player)<=100&&orders.contains(key)&&level.getGameTime()-orders.getLongOr(key, 0L)>=0
                    &&level.getGameTime()-orders.getLongOr(key, 0L)<=MilitaryModule.CONTRIBUTION_TICKS.get())return 0;
            }
            if(struck(soldier,candidate))return 1;
            return player!=null&&area.contains(player.position())&&candidate.distanceToSqr(player)<=100?2:Integer.MAX_VALUE;
        }
        boolean nearResident=false;
        for(var resident:level.getEntitiesOfClass(Villager.class,candidate.getBoundingBox().inflate(10),
            villager->villager!=soldier&&villager.isAlive()&&area.contains(villager.position())&&villager.distanceToSqr(candidate)<=100
                &&(ResidenceData.get(level).owner(villager.getUUID())!=null||Employment.active(villager)))){
            if (struck(resident, candidate)
                    || ((Mob) candidate).getTarget() == resident) return 0;
            nearResident=true;
        }
        if (protectedArea(level, candidate, area, stationaryArcher(station) ? 5 : 9)) return 1;
        if(struck(soldier,candidate))return 2;
        if(nearResident)return 3;
        if(stationaryArcher(station))return 4;
        int localRange=weapon(station).getItem() instanceof BowItem
            ?BOW_RANGE:Math.min(10,MilitaryModule.DETECTION.get());
        return soldier.distanceToSqr(candidate)<=localRange*localRange?4:Integer.MAX_VALUE;
    }

    public static boolean authorized(ServerLevel l,EmploymentData.Station s,Villager v,LivingEntity target){
        if (military(s) && (ResidentialDefense.authorizes(l, s, v, target)
                || MilitaryTravelDefense.authorizes(l, s, v, target))) return Employment.valid(l, v);
        var area=new MilitaryArea(s);
        return area.contains(v.position())&&onDuty(l,s)&&!v.isSleeping()&&Employment.valid(l, v)
            &&priority(l,s,v,target,area)!=Integer.MAX_VALUE;
    }

    public static LivingEntity target(ServerLevel l,EmploymentData.Station s,Villager v){
        var area=new MilitaryArea(s);
        LivingEntity best=null;
        int rank=Integer.MAX_VALUE;
        var weapon=weapon(s);
        boolean ranged=rangedWeapon(weapon);
        boolean stationary=rangedGuard(s,weapon)&&onDuty(l,s);
        if(stationary&&!atGuardPost(s,v))return null;
        UUID previous=s.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent()?s.military.read("target", net.minecraft.core.UUIDUtil.CODEC).orElseThrow():null;
        double distance=Double.POSITIVE_INFINITY;
        var mode=mode(s);
        boolean protectsTerritory=mode==Mode.FREE||mode==Mode.GUARD;
        var search=stationary?v.getBoundingBox().inflate(guardWeaponRange(weapon))
            :protectsTerritory?area.bounds():v.getBoundingBox().inflate(Math.min(32,MilitaryModule.DETECTION.get()));
        for(var candidate:l.getEntitiesOfClass(Mob.class,search,mob->mob!=v&&selected(s,mob))){
            if(!eligible(l,s,v,candidate,area))continue;
            boolean visible=v.hasLineOfSight(candidate);
            if(stationary&&(!visible||!inGuardRange(s,v,candidate)))continue;
            int nextRank=priority(l,s,v,candidate,area);
            boolean remembered=!visible&&candidate.getUUID().equals(previous)&&MilitaryPursuit.remembered(v,candidate);
            if(nextRank==Integer.MAX_VALUE&&!remembered)continue;
            // A threat near a protected resident remains eligible for pursuit around obstacles.
            boolean territorial=protectsTerritory&&nextRank<=3;
            boolean mountedRetaliation=MilitaryMount.ridden(v)!=null&&struck(v,candidate);
            if(!visible&&!remembered&&!mountedRetaliation&&(!territorial||MilitaryPursuit.seenBefore(v,candidate)))continue;
            double nextDistance=v.distanceToSqr(candidate);
            if(ranged&&candidate.getUUID().equals(previous))nextDistance=Math.max(0,nextDistance-2);
            boolean better=nextRank<rank||nextRank==rank&&nextDistance<distance;
            if(best==null||better){
                if(!stationary&&!territorial&&!remembered&&!mountedRetaliation&&!canEngage(s,v,candidate,area,nextDistance,true))continue;
                best=candidate;rank=nextRank;distance=nextDistance;
            }
        }
        return best;
    }

    private static boolean eligible(ServerLevel level,EmploymentData.Station station,Villager soldier,LivingEntity candidate,MilitaryArea area){
        return candidate instanceof Mob&&candidate.isAlive()&&!candidate.isInvulnerable()&&inTargetArea(station,area,candidate.position())
            &&!ally(level,soldier,candidate)&&selected(station,candidate)&&mayFight(station,candidate)
            &&!MilitaryTravelDefense.rejects(soldier,candidate);
    }

    private static boolean canEngage(EmploymentData.Station station,Villager soldier,LivingEntity target,
                                     MilitaryArea area,double distance,boolean visible){
        if(visible&&distance<=4)return true;
        var weapon=weapon(station);
        boolean ranged=weapon.getItem() instanceof BowItem||weapon.getItem() instanceof CrossbowItem;
        double reach=weapon.getItem() instanceof BowItem?BOW_RANGE*BOW_RANGE:36;
        if(visible&&ranged&&distance<=reach&&MilitaryAmmo.hasShot((ServerLevel) soldier.level(),station))return true;
        var mount = MilitaryMount.ridden(soldier);
        if (mount == null) return area.canReach(soldier,target.position());
        return visible || MilitaryMount.canApproach(mount, area, target);
    }

    public static Vec3 limitMovement(Villager soldier,Vec3 movement){
        if(!(soldier.level() instanceof ServerLevel level)||!soldier.getPersistentData().getBooleanOr("KCSoldier", false))return movement;
        var station=station(soldier);
        if (ResidentialDefense.active(soldier) && !Employment.fleeing(soldier)
                && !br.com.kraftcity.employment.ResidentWaterEscape.active(soldier))
            return ResidentialDefense.limit(soldier, movement);
        if(MilitaryTravelDefense.active(soldier)&&!Employment.fleeing(soldier)
                &&!br.com.kraftcity.employment.ResidentWaterEscape.active(soldier))
            return MilitaryTravelDefense.limit(soldier,movement);
        if(!military(station)||!onDuty(level,station)||recovering(station,soldier)
                ||br.com.residenciasaldeoes.ResidentialMeals.eating(soldier)||Employment.fleeing(soldier)
                || MilitaryAmmo.sheltering(soldier))return movement;
        if(!station.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent()
                &&(br.com.kraftcity.employment.ResidentialLadderRoute.walkingOut(soldier,station.pos.above())
                    ||ResidentialLadderRoute.marchingToDuty(soldier)
                    ||br.com.kraftcity.employment.ResidentialLadderRoute.active(soldier)))
            return MilitaryLoot.limitMovement(soldier,movement);
        if (MilitaryAmmo.travelling(soldier)) return MilitaryAmmo.limit(soldier, movement);
        var supply=WEAPON_ROUTES.get(soldier);
        if(supply!=null&&station.military.getBooleanOr("wooden_weapon_trip", false)
                &&!station.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&!soldier.getNavigation().isDone()
                &&supply.equals(soldier.getNavigation().getTargetPos())){
            // Detection still uses the chest. Its walking position may be just outside that volume.
            var access=ProfessionalSupply.detectionBounds(station.pos).inflate(1,2,1);
            if(access.contains(Vec3.atBottomCenterOf(supply))&&access.contains(soldier.position().add(movement)))
                return MilitaryLoot.limitMovement(soldier,movement);
        }
        return MilitaryLoot.limitMovement(soldier,new MilitaryArea(station).limit(soldier,movement));
    }

    public static AABB areaBounds(BlockPos post){
        return MilitaryArea.boundsAt(post);
    }

    public static boolean insideArea(EmploymentData.Station station,Vec3 point){
        return military(station)&&new MilitaryArea(station).contains(point);
    }

    public static void clearTask(Villager soldier,EmploymentData.Station station){
        MilitaryLoot.finish(soldier);
        MilitaryAmmo.cancel(soldier);
        MilitaryCombatMovement.clear(soldier);
        MilitaryMelee.clear(soldier);
        MilitaryArea.clearRoutes(soldier);
        soldier.getNavigation().stop();
        MilitaryMount.stop(soldier);
        soldier.stopUsingItem();
        station.military.remove("target");
        station.military.remove("drawAt");
        station.military.remove("retreatUntil");
    }

    public static boolean discardBeforeRest(ServerLevel level,Villager worker){
        var station=station(worker);
        if(!military(station)||onDuty(level,station)||worker.isSleeping()||worker.isTrading()
                ||worker.isNoAi()||worker.isPassenger()||Employment.fleeing(worker)
                ||guardThreatAtRest(level,station,worker)!=null)return false;
        var state=station.military;
        if(!state.getBooleanOr("resting", false)){
            clearTask(worker,station);
            state.putBoolean("resting",true);
        }
        long day=Math.floorDiv(level.getDayTime()+1000L,24000L);
        if(state.contains("discard_rest_day")&&state.getLongOr("discard_rest_day", 0L)==day)
            return continueRestDiscard(level,station,worker);
        state.putLong("discard_rest_day",day);
        state.putLong("discard_rest_until",level.getGameTime()+300);
        station.setChanged();
        return continueRestDiscard(level,station,worker);
    }

    private static boolean continueRestDiscard(ServerLevel level,EmploymentData.Station station,Villager worker){
        var state=station.military;
        if(!state.contains("discard_rest_until"))return false;
        if(restTransition(level,station)&&level.getGameTime()<state.getLongOr("discard_rest_until", 0L)
                &&MilitaryDiscard.tick(level,station,worker,new MilitaryArea(station),null,true))return true;
        state.remove("discard_rest_until");
        station.setChanged();
        return false;
    }

    public static boolean guardReturning(ServerLevel level, Villager soldier) {
        var station=station(soldier);
        return military(station)&&onDuty(level,station)&&mode(station)==Mode.GUARD
                &&station.military.getBooleanOr("guard_order", false)&&!soldier.isSleeping();
    }

    public static boolean defendingDuringRest(ServerLevel level,EmploymentData.Station station,Villager soldier){
        return guardThreatAtRest(level,station,soldier)!=null;
    }

    private static LivingEntity guardThreatAtRest(ServerLevel level,EmploymentData.Station station,Villager soldier){
        if(mode(station)!=Mode.GUARD||soldier.isSleeping()||onDuty(level,station)
                ||stationaryArcher(station)&&!atGuardPost(station,soldier))return null;
        var area=new MilitaryArea(station);
        return level.getEntitiesOfClass(Mob.class,soldier.getBoundingBox().inflate(8),candidate->
                eligible(level,station,soldier,candidate,area)
                    &&soldier.distanceToSqr(candidate)<=64
                    &&priority(level,station,soldier,candidate,area)<=2&&soldier.hasLineOfSight(candidate))
            .stream().min(java.util.Comparator.comparingDouble(soldier::distanceToSqr)).orElse(null);
    }

    public static boolean mealIsSafe(ServerLevel level, EmploymentData.Station station, Villager soldier) {
        if(!onDuty(level,station))return guardThreatAtRest(level,station,soldier)==null;
        var area=new MilitaryArea(station);
        return level.getEntitiesOfClass(Mob.class,soldier.getBoundingBox().inflate(8),candidate->
                soldier.distanceToSqr(candidate)<=64&&eligible(level,station,soldier,candidate,area)
                &&(candidate.getTarget()==soldier||priority(level,station,soldier,candidate,area)<=2)
                &&soldier.hasLineOfSight(candidate)).isEmpty();
    }

    public static boolean supplyIsSafe(ServerLevel level,EmploymentData.Station station,Villager soldier){
        return !station.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent() && target(level, station, soldier) == null;
    }

    public static void prepareMealNavigation(Villager resident) {
        if (isSoldier(resident)) MilitaryArea.ensureGroundContact(resident);
    }

    public static boolean leaveGuardPostForMeal(ServerLevel level,Villager soldier){
        var station=station(soldier);
        return military(station)&&mode(station)==Mode.GUARD
                &&(ResidentialLadderRoute.leavingWorkplace(soldier)
                    ||ResidentialLadderRoute.startWorkplace(level,soldier,station.pos.above(),false,MilitaryArea.WALK));
    }

    public static void returnFromMeal(ServerLevel level, Villager soldier) {
        var station = station(soldier);
        if(!military(station)||!onDuty(level,station)||recovering(station,soldier))return;
        if(mode(station)==Mode.GUARD){
            clearTask(soldier,station);
            ResidentialLadderRoute.cancelCommute(soldier);
            soldier.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
            soldier.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.PATH);
        }
        resumeAfterMeal(station,soldier);
    }

    private static void resumeAfterMeal(EmploymentData.Station station,Villager soldier){
        if(shift(station)==Shift.INTEGRAL||mode(station)==Mode.GUARD||!insideArea(station,soldier.position()))
            station.military.putBoolean("meal_return",true);
        if(mode(station)==Mode.GUARD)orderGuardReturn(station,soldier);
        station.setChanged();
    }

    static void orderGuardReturn(EmploymentData.Station station,Villager soldier){
        station.military.putBoolean("guard_order",true);
        clearGuardExit(station);
        soldier.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
        soldier.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.PATH);
        station.setChanged();
    }

    private static void clearGuardExit(EmploymentData.Station station){
        station.military.remove("guard_exit_checked");
        station.military.remove("guard_residence_exit");
        station.military.remove("guard_residence_gate");
    }

    static void applyOrder(ServerPlayer player,EmploymentData.Station station,Mode mode){
        var previous = mode(station);
        station.military.putString("mode",mode.name());
        station.military.remove("meal_return");
        if (previous == Mode.GUARD && mode == Mode.FREE) station.military.putBoolean("start_patrol", true);
        else if (mode != Mode.FREE) station.military.remove("start_patrol");
        if(mode==Mode.FOLLOW)station.military.store("player", net.minecraft.core.UUIDUtil.CODEC,player.getUUID());
        if(mode==Mode.GUARD)station.military.putBoolean("guard_order",true);
        else station.military.remove("guard_order");
        clearGuardExit(station);
        if(station.worker!=null&&player.level().getEntity(station.worker) instanceof Villager soldier){
            clearTask(soldier,station);
            ResidentialLadderRoute.cancelCommute(soldier);
            soldier.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
            soldier.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.PATH);
        }
        station.military.remove("target");
        station.military.remove("orderedTarget");
        station.military.remove("orders");
    }

    static void resumeAfterAmmo(EmploymentData.Station station, Villager soldier) {
        if (mode(station) == Mode.GUARD) orderGuardReturn(station, soldier);
    }

    static void finishTravelDefense(ServerLevel level,EmploymentData.Station station,Villager soldier){
        clearTask(soldier,station);
        if (onDuty(level, station) && !recovering(station, soldier) && !soldier.isSleeping())
            resumeAfterMeal(station, soldier);
    }

    public static void tick(ServerLevel l,EmploymentData.Station s,Villager v){
        if(br.com.kraftcity.builder.BuilderSafety.evacuating(v))return;
        if(!Employment.valid(l, v))return;
        bind(s,v);
        stats(l,v);
        var area=new MilitaryArea(s);
        if (br.com.kraftcity.employment.ResidentWaterEscape.active(v)) {
            MilitaryAmmo.cancel(v);
            MilitaryMount.dismount(v);
            if(s.military.contains("drawAt")){s.military.remove("drawAt");s.setChanged();}
            heal(l,v);
            return;
        }
        if(Employment.fleeing(v)){
            MilitaryAmmo.cancel(v);
            heal(l,v);
            return;
        }
        if (unpreparedArcher(l,s) && recovering(s,v)) {
            updateRecovery(s,v);
            MilitaryAmmo.interruptShelter(v);
            MilitaryAmmo.cancel(v);
            return;
        }
        if (unpreparedArcher(l,s) && br.com.residenciasaldeoes.ResidentialMeals.ownsNavigation(v) && mealIsSafe(l,s,v)) {
            MilitaryAmmo.cancel(v);
            return;
        }
        if (MilitaryAmmo.handleShortage(l,s,v)) return;
        var recorded = s.military.read("target",net.minecraft.core.UUIDUtil.CODEC).map(l::getEntity).orElse(null);
        MilitaryCombatContinuation.defeated(l,v,recorded);
        if (v.tickCount % 20 == 0) MilitaryAmmo.notice(l, s, v);
        var mount = MilitaryMount.ridden(v);
        if (mount != null && MilitaryMount.advanceKick(l,s,v)) return;
        var immediate = v.getLastHurtByMob();
        if (mount!=null && onDuty(l,s) && recovering(s,v) && immediate!=null && struck(v,immediate)
                && eligible(l,s,v,immediate,area) && mount.distanceToSqr(immediate)<=81
                && MilitaryMount.attack(l,s,v,immediate,area)) {
            s.military.store("target",net.minecraft.core.UUIDUtil.CODEC,immediate.getUUID());
            MilitaryPursuit.observe(v,immediate,v.hasLineOfSight(immediate));
            return;
        }
        if (ResidentialDefense.tick(l, s, v)) return;
        var mountedThreat = mount != null && onDuty(l,s) ? dutyThreat(l,s,v,area,false) : null;
        boolean defendBeforeRecovery = mountedThreat != null && priority(l,s,v,mountedThreat,area)<=2
                && (mount.distanceToSqr(mountedThreat) <= 81 || struck(v,mountedThreat));
        if (MilitaryMount.beforeDuty(l,s,v,defendBeforeRecovery)) return;
        if (mount != null && MilitaryMount.ridden(v) == mount) {
            mountedDuty(l,s,v,mount,area,mountedThreat);
            return;
        }
        if (MilitaryTravelDefense.tick(l,s,v)) return;
        boolean recovering = updateRecovery(s, v);
        if(br.com.residenciasaldeoes.ResidentialMeals.ownsNavigation(v)){
            boolean eating=br.com.residenciasaldeoes.ResidentialMeals.eating(v);
            if(eating?mealIsSafe(l,s,v)
                    :area.contains(v.position())&&onDuty(l,s)&&mode(s)!=Mode.FOLLOW&&supplyIsSafe(l,s,v)){
                MilitaryAmmo.cancel(v);
                return;
            }
            br.com.residenciasaldeoes.ResidentialMeals.pause(v);
            if(eating&&onDuty(l,s))resumeAfterMeal(s,v);
        }
        if(br.com.residenciasaldeoes.VillagerResidenceEvents.deliveringFragments(v)){
            if(!recovering&&onDuty(l,s)&&mode(s)!=Mode.FOLLOW&&area.contains(v.position())&&target(l,s,v)==null)return;
            br.com.residenciasaldeoes.VillagerResidenceEvents.interruptFragmentDelivery(l,v);
        }
        if (recovering) {
            MilitaryAmmo.cancel(v);
            if(onDuty(l,s)&&!v.isSleeping()&&area.contains(v.position())){
                var emergency=dutyThreat(l,s,v,area,stationaryArcher(s));
                if(emergency!=null&&priority(l,s,v,emergency,area)<=2
                        &&(v.distanceToSqr(emergency)<=81||struck(v,emergency))&&v.hasLineOfSight(emergency)){
                    MilitaryDiscard.interrupt(v);
                    MilitaryLoot.finish(v);
                    s.military.store("target",net.minecraft.core.UUIDUtil.CODEC,emergency.getUUID());
                    MilitaryPursuit.observe(v,emergency,true);
                    combat(l,s,v,emergency);
                }
            }
            return;
        }
        if(!onDuty(l,s)){
            MilitaryAmmo.cancel(v);
            var immediateThreat=guardThreatAtRest(l,s,v);
            if(immediateThreat!=null){
                s.military.remove("resting");
                if(!s.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent()||!s.military.read("target", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(immediateThreat.getUUID())){
                    clearTask(v,s);
                    s.military.store("target", net.minecraft.core.UUIDUtil.CODEC,immediateThreat.getUUID());
                    s.setChanged();
                }
                MilitaryPursuit.observe(v,immediateThreat,true);
                combat(l,s,v,immediateThreat);
                return;
            }
            if(!s.military.getBooleanOr("offDuty", false)){
                s.military.putBoolean("offDuty",true);
                s.setChanged();
            }
            if (!br.com.residenciasaldeoes.VillagerResidenceEvents.ownsWorkerRest(v) && discardBeforeRest(l, v)) return;
            heal(l,v);
            return;
        }
        s.military.remove("resting");
        s.military.remove("discard_rest_until");
        if(s.military.getBooleanOr("offDuty", false)||v.isSleeping()){
            s.military.remove("offDuty");
            if(v.isSleeping())v.stopSleeping();
            clearTask(v,s);
            ResidentialLadderRoute.cancelCommute(v);
            br.com.residenciasaldeoes.VillagerResidenceEvents.finishMilitaryRest(v);
            if(mode(s)==Mode.GUARD)orderGuardReturn(s,v);
            s.setChanged();
        }
        heal(l,v);
        var navigation=v.getNavigation();
        if (MilitaryAmmo.travelling(v)) {
            var threat = MilitaryRole.of(s) == MilitaryRole.ARCHER
                    ? dutyThreat(l,s,v,area,false) : target(l,s,v);
            if (threat == null && MilitaryAmmo.tick(l,s,v)) return;
            MilitaryAmmo.cancel(v);
            resumeAfterAmmo(s,v);
        }
        if(mode(s)==Mode.GUARD&&!area.contains(v.position())&&s.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent()){
            clearTask(v,s);
            orderGuardReturn(s,v);
        }
        boolean availableForCommute=!Employment.fleeing(v)&&!s.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent();
        if(availableForCommute&&br.com.kraftcity.employment.ResidentialLadderRoute.tick(l,v,MilitaryArea.WALK))return;
        if (availableForCommute && s.military.getBooleanOr("meal_return", false)) {
            var post = s.pos.above();
            double speed = mode(s) == Mode.GUARD ? MilitaryArea.CHASE : MilitaryArea.WALK;
            if (v.onClimbable() && ResidentialLadderRoute.leaveForMilitaryDuty(l, v, post, speed)) return;
            boolean stillReturning = !area.contains(v.position()) || shift(s) == Shift.INTEGRAL
                && !post.closerToCenterThan(v.position(), 1.5);
            if (stillReturning) {
                // A safe direct walk on this floor takes priority over a basement detour.
                if (area.returnFromMeal(v, post, speed)) return;
                if (ResidentialLadderRoute.leaveForMilitaryDuty(l, v, post, speed)) return;
            } else {
                s.military.remove("meal_return");
                s.setChanged();
            }
        }
        if(s.military.getBooleanOr("wooden_weapon_trip", false)){
            if(SoldierMenu.validGear(0,weapon(s))){
                ProfessionalReturn.completeSupply(v,s,"soldier_craft_sword");
            }else if(target(l,s,v)==null){
                if(ProfessionalReturn.pending(s,v)&&ProfessionalReturn.toPost(l,s,v))return;
                if(prepareWeapon(l,s,v))return;
            }
            s.military.remove("wooden_weapon_trip");
            WEAPON_ROUTES.remove(v);
            s.setChanged();
        }
        var workFeet=s.pos.above();
        if(availableForCommute&&(ResidentialLadderRoute.walkingOut(v,workFeet)
                ||ResidentialLadderRoute.marchingToDuty(v)))return;
        if(availableForCommute&&departElevatedHome(l,s,v,area,workFeet))return;
        if(area.contains(v.position())&&!area.permits(navigation.getPath()))navigation.stop();
        if(!area.contains(v.position())){
            if(mode(s)==Mode.GUARD&&!s.military.getBooleanOr("guard_order", false))orderGuardReturn(s,v);
            if(availableForCommute&&ResidentialLadderRoute.leaveForMilitaryDuty(l,v,workFeet,
                    mode(s)==Mode.GUARD?MilitaryArea.CHASE:MilitaryArea.WALK))return;
            if(guardReturning(l,v)&&approachGuardPost(l,v,workFeet,area,MilitaryArea.CHASE))return;
            if(!area.move(v,area.nearest(v.position()),MilitaryArea.WALK)&&availableForCommute)
                br.com.kraftcity.employment.ResidentialLadderRoute.start(l,v,workFeet,MilitaryArea.WALK);
            return;
        }
        var weapon=weapon(s);
        boolean stationary=rangedGuard(s,weapon);
        var threat = dutyThreat(l,s,v,area,stationary);
        if(threat!=null){
            MilitaryDiscard.interrupt(v);
            if(!s.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent()||!s.military.read("target", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(threat.getUUID()))clearTask(v,s);
            s.military.store("target", net.minecraft.core.UUIDUtil.CODEC,threat.getUUID());
            if(v.hasLineOfSight(threat)){
                MilitaryPursuit.observe(v,threat,true);
                combat(l,s,v,threat);
            }else{
                if(!MilitaryPursuit.seenBefore(v,threat))MilitaryPursuit.observe(v,threat,false);
                v.stopUsingItem();
                s.military.remove("drawAt");
                var last=MilitaryPursuit.lastPosition(v,threat);
                boolean leavingPost=mode(s)==Mode.GUARD&&area.leaveGuardPost(s.pos,v,last);
                if(!leavingPost&&!area.approach(v,last,MilitaryArea.CHASE))v.getNavigation().stop();
            }
            s.setChanged();
            return;
        }
        if (MilitaryCombatContinuation.waiting(l,v)) {
            MilitaryCombatContinuation.hold(v);
            return;
        }
        if(s.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent()){
            clearTask(v,s);
        }
        if(MilitaryAmmo.tick(l,s,v))return;
        if(prepareWeapon(l,s,v))return;
        if(!stationary&&rangedWeapon(weapon)&&retreat(l,s,v,area))return;
        if (mode(s)==Mode.GUARD && MilitaryLoot.collecting(v) && !mealIsSafe(l,s,v)) {
            MilitaryLoot.finish(v);
            orderGuardReturn(s,v);
        }
        boolean returningToGuard=mode(s)==Mode.GUARD&&s.military.getBooleanOr("guard_order", false);
        if(returningToGuard&&!s.military.getBooleanOr("guard_exit_checked", false)&&area.leaveResidence(l,s,v))return;
        if (collectAndDiscard(l,s,v,area,returningToGuard)) return;
        if(returningToGuard){
            var post=guardPost(s);
            if(v.distanceToSqr(post)>.25){
                var home=ResidenceData.get(l).owner(v.getUUID());
                var otherFloor=home!=null&&home.dimension.equals(l.dimension())
                        &&Math.abs(workFeet.getY()-home.pos.getY()-1)>=3;
                if(availableForCommute&&otherFloor
                        &&ResidentialLadderRoute.leaveForMilitaryDuty(l,v,workFeet,MilitaryArea.CHASE))return;
                if (!approachGuardPost(l,v,workFeet,area,MilitaryArea.CHASE) && availableForCommute
                        && home!=null && home.dimension.equals(l.dimension()) && home.contains(v.blockPosition()))
                    ResidentialLadderRoute.leaveForMilitaryDuty(l,v,workFeet,MilitaryArea.CHASE);
                return;
            }
            s.military.remove("guard_order");
            clearGuardExit(s);
            s.setChanged();
        }
        if(mode(s)==Mode.FOLLOW){
            var owner=linkedPlayer(l,s);
            if(owner!=null){
                boolean inside=area.contains(owner.position());
                var destination=inside?owner.position():area.nearest(owner.position());
                if(v.position().distanceToSqr(destination)>(inside?49:1)){
                    if(v.getY()-destination.y>=2&&v.distanceToSqr(guardPost(s))<=16
                            &&ResidentialLadderRoute.startWorkplace(l,v,workFeet,false,MilitaryArea.WALK))return;
                    if(!area.approach(v,destination,MilitaryArea.WALK)&&v.tickCount%10==0)navigation.stop();
                    return;
                }
            }
            navigation.stop();
            MilitaryLoot.collect(l,s,v,area,false);
        }else if(mode(s)==Mode.GUARD){
            var point=guardPost(s);
            if(v.distanceToSqr(point)>.25){
                orderGuardReturn(s,v);
                approachGuardPost(l,v,workFeet,area,MilitaryArea.WALK);
            }
            else if(v.distanceToSqr(point)>1e-8){
                centerGuard(s,v);
            }else{
                navigation.stop();
                v.setDeltaMovement(Vec3.ZERO);
                if(l.hasChunkAt(s.pos)&&l.getBlockState(s.pos).hasProperty(WorkBlock.FACING)){
                    var facing=l.getBlockState(s.pos).getValue(WorkBlock.FACING);
                    float yaw=facing.toYRot();
                    v.setYRot(yaw);v.setYHeadRot(yaw);v.setYBodyRot(yaw);v.setXRot(0);
                    v.getLookControl().setLookAt(v.getX()+facing.getStepX()*5,v.getEyeY(),v.getZ()+facing.getStepZ()*5);
                }
            }
        }else if(navigation.isDone()&&v.tickCount%10==0){
            if (s.military.getBooleanOr("start_patrol", false)) {
                if (v.getBlockY() >= s.pos.getY() && v.distanceToSqr(guardPost(s)) <= 144
                        && ResidentialLadderRoute.startWorkplace(l, v, workFeet, false, MilitaryArea.WALK)) return;
                if (area.startPatrol(l, v, workFeet)) {
                    s.military.remove("start_patrol");
                    s.setChanged();
                    return;
                }
            }
            for(int attempt=0;attempt<6;attempt++){
                var destination=v.blockPosition().offset(v.getRandom().nextInt(25)-12,v.getRandom().nextInt(5)-2,v.getRandom().nextInt(25)-12);
                var point=area.nearest(Vec3.atBottomCenterOf(destination));
                if(area.patrol(l,v,point))break;
            }
        }
    }

    private static boolean departElevatedHome(ServerLevel level,EmploymentData.Station station,Villager soldier,
                                               MilitaryArea area,BlockPos workFeet){
        var home=ResidenceData.get(level).owner(soldier.getUUID());
        if(home==null||!home.dimension.equals(level.dimension())||!home.contains(soldier.blockPosition()))return false;
        var order=mode(station);
        var owner=order==Mode.FOLLOW?linkedPlayer(level,station):null;
        var goal=owner!=null&&area.contains(owner.position())?owner.blockPosition():workFeet;
        if(home.contains(goal)||Math.abs(soldier.getBlockY()-goal.getY())<3)return false;
        return ResidentialLadderRoute.leaveForMilitaryDuty(level,soldier,goal,
                order==Mode.GUARD?MilitaryArea.CHASE:MilitaryArea.WALK);
    }
    private static boolean approachGuardPost(ServerLevel level,Villager soldier,BlockPos post,MilitaryArea area,double speed){
        if(soldier.getBlockY()>=post.getY())
            return area.returnToGuard(soldier,post,speed)
                    ||ResidentialLadderRoute.startWorkplace(level,soldier,post,true,speed);
        return ResidentialLadderRoute.startWorkplace(level,soldier,post,true,speed)
                ||area.returnToGuard(soldier,post,speed);
    }

    private static void centerGuard(EmploymentData.Station station,Villager soldier){
        soldier.getNavigation().stop();
        soldier.getMoveControl().setWantedPosition(soldier.getX(),soldier.getY(),soldier.getZ(),0);
        var offset=guardPost(station).subtract(soldier.position());
        if(Math.abs(offset.y)<.15){
            var step=new Vec3(offset.x,0,offset.z);
            if(step.lengthSqr()>.0144)step=step.normalize().scale(.12);
            soldier.move(MoverType.SELF,step);
            soldier.setDeltaMovement(0,soldier.getDeltaMovement().y,0);
        }
    }

    private static LivingEntity dutyThreat(ServerLevel level, EmploymentData.Station station, Villager soldier,
                                           MilitaryArea area, boolean stationary) {
        var saved = station.military.read("target",net.minecraft.core.UUIDUtil.CODEC);
        var entity = saved.map(level::getEntity).orElse(null);
        LivingEntity threat = entity instanceof LivingEntity current && eligible(level,station,soldier,current,area)
                && (priority(level,station,soldier,current,area)!=Integer.MAX_VALUE || MilitaryPursuit.remembered(soldier,current))
                ? current : null;
        if (stationary && (!atGuardPost(station,soldier) || threat!=null
                && (!soldier.hasLineOfSight(threat) || !inGuardRange(station,soldier,threat)))) threat=null;
        if (threat!=null && !soldier.hasLineOfSight(threat) && MilitaryPursuit.seenBefore(soldier,threat)
                && !MilitaryPursuit.remembered(soldier,threat) && !struck(soldier,threat)) threat=null;
        if (soldier.tickCount%10==0 || threat==null && saved.isPresent()) {
            MilitaryPursuit.prune(soldier,level);
            return target(level,station,soldier);
        }
        return threat;
    }

    private static void mountedDuty(ServerLevel level, EmploymentData.Station station, Villager rider,
                                    net.minecraft.world.entity.animal.equine.Horse horse,
                                    MilitaryArea area, LivingEntity threat) {
        heal(level,rider);
        if (threat != null) {
            MilitaryAmmo.cancel(rider);
            station.military.remove("guard_order");
            MilitaryDiscard.interrupt(rider);
            MilitaryLoot.finish(rider);
            station.military.store("target",net.minecraft.core.UUIDUtil.CODEC,threat.getUUID());
            MilitaryPursuit.observe(rider,threat,rider.hasLineOfSight(threat));
            MilitaryMount.fight(level,station,rider,threat,area);
            return;
        }
        station.military.remove("target");
        MilitaryMount.lowerShield(rider);
        MilitaryMount.endPursuit(horse);
        if (MilitaryCombatContinuation.waiting(level,rider)) {
            MilitaryCombatContinuation.hold(rider);
            return;
        }
        if (MilitaryMount.meal(level,station,rider,horse,area)) {
            MilitaryAmmo.cancel(rider);
            return;
        }
        if (MilitaryAmmo.tick(level,station,rider)) return;
        var mode=mode(station);
        boolean returning=mode==Mode.GUARD&&station.military.getBooleanOr("guard_order",false)
                ||mode==Mode.FREE&&station.military.getBooleanOr("start_patrol",false);
        if (returning) MilitaryLoot.finish(rider);
        else if (collectAndDiscard(level,station,rider,area,false)) return;
        MilitaryMount.patrol(level,station,rider,horse,area);
        if (mode(station)==Mode.FOLLOW && horse.getNavigation().isDone())
            MilitaryLoot.collect(level,station,rider,area,false);
    }

    private static boolean collectAndDiscard(ServerLevel level, EmploymentData.Station station, Villager soldier,
                                             MilitaryArea area, boolean returningToGuard) {
        boolean following = mode(station)==Mode.FOLLOW;
        if (!following && (!returningToGuard || MilitaryLoot.collecting(soldier))
                && MilitaryLoot.collect(level,station,soldier,area,true)) return true;
        MilitaryLoot.finish(soldier);
        return !returningToGuard
                && MilitaryDiscard.tick(level,station,soldier,area,following ? linkedPlayer(level,station) : null,false);
    }

    private static boolean prepareWeapon(ServerLevel level, EmploymentData.Station station, Villager soldier){
        if (MilitaryRole.of(station) != MilitaryRole.WARRIOR) return false;
        if(soldier.isNoAi()||soldier.isTrading()||soldier.isPassenger()
                ||Employment.fleeing(soldier)||SoldierMenu.validGear(0,weapon(station)))return false;
        var result=br.com.kraftcity.industry.WorkerTools.obtain(level,station,soldier,station.equipment,0,
                br.com.kraftcity.industry.WorkerTools.Tool.SWORD,stack->SoldierMenu.validGear(0,stack),
                "soldier_craft_sword");
        if(result==br.com.kraftcity.industry.WorkerTools.Result.READY)bind(station,soldier);
        if(result!=br.com.kraftcity.industry.WorkerTools.Result.WORKING)return false;
        if(!soldier.getNavigation().isDone())
            WEAPON_ROUTES.put(soldier,soldier.getNavigation().getTargetPos());
        if(!station.military.getBooleanOr("wooden_weapon_trip", false)){
            station.military.putBoolean("wooden_weapon_trip",true);
            station.setChanged();
        }
        return true;
    }

    private static void heal(ServerLevel level,Villager villager){
        if (villager.isSleeping() || recovering(station(villager), villager)) return;
        healOnDuty(level,villager);
    }

    static void healOnDuty(ServerLevel level, Villager villager) {
        if (br.com.residenciasaldeoes.ResidentHunger.critical(level, villager)) return;
        int interval=MilitaryModule.HEAL_TICKS.get();
        if(villager.tickCount%interval==0&&villager.getHealth()<villager.getMaxHealth())villager.heal(1);
    }
    public static void combat(ServerLevel l,EmploymentData.Station s,Villager v,LivingEntity t){
        var area=new MilitaryArea(s);
        if(!area.contains(v.position())||!inTargetArea(s,area,t.position())||!mayFight(s,t))return;
        combat(l,s,v,t,area,false);
    }

    static void combat(ServerLevel l,EmploymentData.Station s,Villager v,LivingEntity t,MilitaryArea area,boolean travelling){
        if (MilitaryMount.ridden(v) != null) {
            MilitaryMount.attack(l,s,v,t,area);
            return;
        }
        if (travelling && v.getMainHandItem() != weapon(s)) bind(s, v);
        double distance=v.distanceToSqr(t);ItemStack weapon=weapon(s);
        boolean ranged=rangedWeapon(weapon);
        faceThreat(v,t,ranged||distance<=4);
        boolean stationary=!travelling&&rangedGuard(s,weapon)&&(onDuty(l,s)||stationaryArcher(s))&&!Employment.fleeing(v);
        boolean loaded=ranged&&MilitaryAmmo.hasShot(l,s);
        if(stationary){
            MilitaryLoot.finish(v);
            var post=guardPost(s);
            if(!atGuardPost(s,v)){
                stopAim(s,v);
                if(v.distanceToSqr(post)<=.25)centerGuard(s,v);
                else{
                    if(!s.military.getBooleanOr("guard_order", false))orderGuardReturn(s,v);
                    if(!ResidentialLadderRoute.tick(l,v,MilitaryArea.CHASE))
                        approachGuardPost(l,v,s.pos.above(),area,MilitaryArea.CHASE);
                }
                return;
            }
            v.getNavigation().stop();
            v.getMoveControl().setWantedPosition(v.getX(),v.getY(),v.getZ(),0);
            if(!loaded||!inGuardRange(s,v,t)||!v.hasLineOfSight(t)){
                stopAim(s,v);
                return;
            }
        }
        if(loaded){ranged(l,s,v,t,weapon,distance,area,stationary);return;}
        if (MilitaryRole.of(s) == MilitaryRole.ARCHER) {
            stopAim(s,v);
            if (!retreat(l,s,v,area)) v.getNavigation().stop();
            return;
        }
        if(MilitaryHostility.creeper(t)){
            stopAim(s,v);
            if(!retreat(l,s,v,area))v.getNavigation().stop();
            return;
        }
        if(!ranged&&SoldierMenu.validGear(0,weapon)){
            MilitaryMelee.tick(l,s,v,t,area,weapon);
            return;
        }
        MilitaryCombatMovement.clear(v);
        long now=l.getGameTime();
        if(now<s.military.getLongOr("retreatUntil", 0L)){Vec3 away=v.position().subtract(t.position()).normalize().scale(3);area.move(v,area.nearest(v.position().add(away.x,0,away.z)),MilitaryArea.CHASE);return;}
        if(distance>4){
            if(mode(s)!=Mode.GUARD||!area.leaveGuardPost(s.pos,v,t.position()))area.approach(v,t.position(),MilitaryArea.CHASE);
            shield(v,true);
            return;
        }
        if(!v.hasLineOfSight(t)){area.move(v,t.position(),MilitaryArea.CHASE);shield(v,true);return;}
        v.getNavigation().stop();if(now<s.military.getLongOr("attackAt", 0L)){shield(v,true);return;}
        v.stopUsingItem();MilitaryStrike.swing(l, v);
        if(v.doHurtTarget(l,t)){s.military.putLong("lastMeleeHitAt",now);if(weapon.is(net.minecraft.tags.ItemTags.SWORDS)||weapon.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SWORD_SWEEP))weapon.hurtAndBreak(1,v, EquipmentSlot.MAINHAND);s.setChanged();}
        s.military.putLong("attackAt",now+28);s.military.putLong("retreatUntil",now+10);
    }
    private static void faceThreat(Villager soldier,LivingEntity threat,boolean turnBody){
        var offset=threat.getEyePosition().subtract(soldier.getEyePosition());
        float yaw=(float)Math.toDegrees(Math.atan2(offset.z,offset.x))-90F;
        float pitch=(float)-Math.toDegrees(Math.atan2(offset.y,Math.sqrt(offset.horizontalDistanceSqr())));
        var look=soldier.getLookControl();
        look.setLookAt(threat,30,25);
        soldier.setYHeadRot(net.minecraft.util.Mth.approachDegrees(soldier.getYHeadRot(),yaw,30));
        soldier.setXRot(net.minecraft.util.Mth.approachDegrees(soldier.getXRot(),pitch,25));
        if(turnBody){
            float facing=net.minecraft.util.Mth.approachDegrees(soldier.getYRot(),yaw,30);
            soldier.setYRot(facing);
            soldier.setYBodyRot(facing);
        }
    }

    static void shield(Villager v,boolean enabled){if(enabled&&v.getOffhandItem().has(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS)&&!v.isUsingItem())v.startUsingItem(InteractionHand.OFF_HAND);}
    private static void stopAim(EmploymentData.Station station,Villager soldier){
        station.military.remove("drawAt");
        soldier.stopUsingItem();
        MilitaryCombatMovement.clear(soldier);
    }

    private static void ranged(ServerLevel l,EmploymentData.Station s,Villager v,LivingEntity t,ItemStack weapon,double distance,MilitaryArea area,boolean stationary){
        boolean retreating=!stationary&&(!ResidentialDefense.active(v)||v.distanceToSqr(t)<=4)&&retreat(l,s,v,area);
        MilitaryCombatMovement.aim(v,t);
        boolean usesBow=weapon.getItem() instanceof BowItem;
        if(usesBow&&distance>BOW_RANGE*BOW_RANGE){
            stopAim(s,v);
            if(!stationary&&!retreating)area.approach(v,t.position(),MilitaryArea.CHASE);
            return;
        }
        if(!stationary&&!retreating){
            MilitaryLoot.finish(v);
            if(!usesBow&&distance>36)area.approach(v,t.position(),MilitaryArea.CHASE);
            else v.getNavigation().stop();
        }
        if(!v.hasLineOfSight(t)){
            s.military.remove("drawAt");v.stopUsingItem();
            if(!stationary&&!retreating)area.approach(v,t.position(),MilitaryArea.CHASE);
            return;
        }
        if(weapon.getItem() instanceof BowItem&&l.getGameTime()<MilitaryBow.readyAt(s,v)-20){
            s.military.remove("drawAt");v.stopUsingItem();return;
        }
        boolean crossbow=weapon.getItem() instanceof CrossbowItem;
        if(crossbow&&l.getGameTime()<s.military.getLongOr("crossbowReadyAt", 0L)-CrossbowItem.getChargeDuration(weapon,v)){
            s.military.remove("drawAt");v.stopUsingItem();return;
        }
        int load=crossbow?CrossbowItem.getChargeDuration(weapon,v):20;
        if(stationary&&!(crossbow&&CrossbowItem.isCharged(weapon))){
            if(!s.military.contains("drawAt")){
                s.military.putLong("drawAt",l.getGameTime());
                v.stopUsingItem();v.startUsingItem(InteractionHand.MAIN_HAND);
                return;
            }
            if(l.getGameTime()-s.military.getLongOr("drawAt", 0L)<load)return;
        }
        float speed=crossbow?3.15F:1.6F;
        var direction=MilitaryAim.trajectory(l,v,t,speed);
        if(direction==null){
            s.military.remove("drawAt");v.stopUsingItem();
            if(!stationary&&!retreating)area.approach(v,t.position(),MilitaryArea.CHASE);
            return;
        }
        var lookPoint=v.getEyePosition().add(direction.scale(8));
        v.getLookControl().setLookAt(lookPoint.x,lookPoint.y,lookPoint.z,30,25);
        float pitch=(float)-Math.toDegrees(Math.atan2(direction.y,Math.sqrt(direction.horizontalDistanceSqr())));
        v.setXRot(net.minecraft.util.Mth.approachDegrees(v.getXRot(),pitch,25F));
        var line=v.getEyePosition();
        var end=t.getBoundingBox().getCenter();
        var box=new AABB(line,end).inflate(.5);
        if(l.getEntitiesOfClass(LivingEntity.class,box,entity->entity!=v&&entity!=t&&ally(l,v,entity)).stream()
            .anyMatch(entity->entity.getBoundingBox().inflate(.15).clip(line,end).isPresent()))return;
        if(crossbow&&CrossbowItem.isCharged(weapon)){
            if(l.getGameTime()<s.military.getLongOr("crossbowReadyAt", 0L))return;
            v.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,lookPoint);
            ((CrossbowItem)weapon.getItem()).performShooting(l,v,InteractionHand.MAIN_HAND,weapon,speed,.35F,null);
            s.military.putLong("crossbowReadyAt",l.getGameTime()+60);
            s.military.remove("drawAt");v.stopUsingItem();s.setChanged();return;
        }
        if(!s.military.contains("drawAt")){s.military.putLong("drawAt",l.getGameTime());v.stopUsingItem();v.startUsingItem(InteractionHand.MAIN_HAND);return;}
        int quick=enchantment(l,Enchantments.QUICK_CHARGE,weapon);
        load=crossbow?Math.max(5,25-5*quick):20;
        if(l.getGameTime()-s.military.getLongOr("drawAt", 0L)<load
            ||weapon.getItem() instanceof BowItem&&l.getGameTime()<MilitaryBow.readyAt(s,v)
            ||crossbow&&l.getGameTime()<s.military.getLongOr("crossbowReadyAt", 0L))return;
        boolean infinity=MilitaryAmmo.usesInfinity(l,s);
        int slot=infinity?-1:MilitaryAmmo.slot(s);
        if(!infinity&&slot<0)return;
        var ammunition=infinity?new ItemStack(Items.ARROW):s.getItem(slot);
        int shots=weapon.getItem() instanceof CrossbowItem&&enchantment(l,Enchantments.MULTISHOT,weapon)>0?3:1;
        int fired=0;
        for(int i=0;i<shots;i++){
            var arrow=((ArrowItem)ammunition.getItem()).createArrow(l,ammunition,v,weapon);if(crossbow)arrow.setBaseDamage(2);else arrow.setBaseDamageFromMob(1F);
            if (weapon.getItem() instanceof MaterialBow bow) bow.customArrow(arrow, ammunition, weapon);
            else if(stationary&&weapon.getItem() instanceof BowItem bow)arrow=bow.customArrow(arrow, ammunition, weapon);
            if(enchantment(l,Enchantments.FLAME,weapon)>0)arrow.igniteForSeconds(100);
            arrow.pickup=net.minecraft.world.entity.projectile.arrow.AbstractArrow.Pickup.DISALLOWED;
            arrow.shoot(direction.x,direction.y,direction.z,speed,.35F);
            if(shots>1)arrow.setDeltaMovement(arrow.getDeltaMovement().yRot((float)Math.toRadians((i-1)*10)));arrow.getPersistentData().store("KCSoldierShot",net.minecraft.core.UUIDUtil.CODEC,v.getUUID());
            if(weapon.getItem() instanceof BowItem)arrow.getPersistentData().putBoolean("KCSoldierBow",true);
            if(l.addFreshEntity(arrow))fired++;
        }
        if(fired==0){s.military.remove("drawAt");v.stopUsingItem();return;}
        if(crossbow)s.military.putLong("crossbowReadyAt",l.getGameTime()+60);
        if(!infinity)ammunition.shrink(1);MilitaryAmmo.notice(l,s,v);weapon.hurtAndBreak(fired,v, EquipmentSlot.MAINHAND);s.military.remove("drawAt");v.stopUsingItem();s.setChanged();
    }
    static int enchantment(ServerLevel level, net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment> key, ItemStack stack) {
        return EnchantmentHelper.getItemEnchantmentLevel(
                level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getOrThrow(key), stack);
    }

    private static boolean retreat(ServerLevel level,EmploymentData.Station station,Villager soldier,MilitaryArea area){
        var threats=level.getEntitiesOfClass(Mob.class,soldier.getBoundingBox().inflate(6),mob->
            mob!=soldier&&mob.isAlive()&&!ally(level,soldier,mob)&&mob.distanceToSqr(soldier)<=36
                &&!MilitaryTravelDefense.rejects(soldier,mob)
                &&(mob.getTarget()==soldier||struck(soldier,mob)
                    ||mob instanceof Creeper creeper&&creeper.getSwellDir()>0
                    ||mob.distanceToSqr(soldier)<16&&priority(level,station,soldier,mob,area)!=Integer.MAX_VALUE));
        if(threats.isEmpty())return false;
        var origin=soldier.position();
        var protectedAreas=MilitaryLoot.protectedAreas(level,area);
        // A soldier already defending a protected area may leave it during a retreat.
        var newlyEntered=protectedAreas.stream().filter(box->!box.contains(origin)).toList();
        var candidates=new ArrayList<Vec3>();
        for(int dx=-4;dx<=4;dx+=2)for(int dz=-4;dz<=4;dz+=2)
            if(dx!=0||dz!=0)candidates.add(Vec3.atBottomCenterOf(soldier.blockPosition().offset(dx,0,dz)));
        double current=clearance(origin,threats);
        candidates.sort(Comparator.comparingDouble((Vec3 point)->clearance(point,threats)).reversed());
        for(var point:candidates){
            if(clearance(point,threats)<=current+.5)break;
            if(area.move(soldier,point,MilitaryArea.CHASE,node->{
                var feet=BlockPos.containing(node);
                return !MilitaryLoot.blocked(newlyEntered,node)&&level.getFluidState(feet).isEmpty()
                    &&!level.getFluidState(feet.below()).is(net.minecraft.tags.FluidTags.LAVA)
                    &&Math.abs(node.y-origin.y)<=1&&clearance(node,threats)>=Math.min(current,4)-.25;
            })){
                MilitaryLoot.protectRoute(soldier,protectedAreas);
                return true;
            }
        }
        soldier.getNavigation().stop();
        return true;
    }

    private static double clearance(Vec3 point,List<? extends LivingEntity> threats){
        return threats.stream().mapToDouble(mob->mob.distanceToSqr(point)).min().orElse(Double.POSITIVE_INFINITY);
    }

    public static void contribute(ServerLevel level, LivingEntity target, UUID soldier) {
        var state = target.getPersistentData();
        var contributors = state.getCompoundOrEmpty("KCMilitaryContributors");
        String key = soldier.toString();
        contributors.putLong(key, level.getGameTime());
        state.put("KCMilitaryContributors", contributors);
        state.store("KCMilitaryLast", net.minecraft.core.UUIDUtil.CODEC, soldier);
        var post = EmploymentData.get(level).assigned(soldier);
        if (military(post)) {
            var careers = state.getCompoundOrEmpty("KCMilitaryContributorCareers");
            careers.putString(key, MilitaryRole.of(post).historyKey().toString());
            state.put("KCMilitaryContributorCareers", careers);
        }
    }
    public static void award(ServerLevel l,LivingEntity dead,Entity killer){
        var c=dead.getPersistentData().getCompoundOrEmpty("KCMilitaryContributors");
        if(c.isEmpty())return;
        dead.getPersistentData().remove("KCMilitaryContributors");
        var careers = dead.getPersistentData().getCompoundOrEmpty("KCMilitaryContributorCareers");
        dead.getPersistentData().remove("KCMilitaryContributorCareers");
        long now=l.getGameTime();int reward=l.getGameRules().get(GameRules.MOB_DROPS)?dead.getExperienceReward(l,killer):0;
        UUID finalSoldier=killer instanceof LivingEntity v&&isSoldier(v)?v.getUUID():null;
        UUID last=dead.getPersistentData().read("KCMilitaryLast", net.minecraft.core.UUIDUtil.CODEC).isPresent()?dead.getPersistentData().read("KCMilitaryLast", net.minecraft.core.UUIDUtil.CODEC).orElseThrow():null;
        for(String key:c.keySet())try{UUID id=UUID.fromString(key);if(now-c.getLongOr(key, 0L)>MilitaryModule.CONTRIBUTION_TICKS.get()||now<c.getLongOr(key, 0L))continue;
            int permille=id.equals(finalSoldier)?1000:killer instanceof Player&&id.equals(last)?500:finalSoldier!=null||killer instanceof Player?100:0;
            if(permille==0)continue;var data=WorkforceData.get(l);
            boolean kill = id.equals(finalSoldier) && !dead.getPersistentData().getBooleanOr("KCMilitaryKillRecorded", false);
            if (kill) dead.getPersistentData().putBoolean("KCMilitaryKillRecorded", true);
            long earned = (long) reward * permille;
            var mob = l.getEntity(id) instanceof Mob active ? active : null;
            var post = mob == null ? null : station(mob);
            var role = military(post) ? MilitaryRole.of(post) : null;
            var career = net.minecraft.resources.Identifier.tryParse(careers.getStringOr(key, ""));
            if (career == null || !MilitaryRole.isHistoryKey(career)) career = role == null ? null : role.historyKey();
            boolean currentRole = role != null && role.historyKey().equals(career);
            if (currentRole) {
                data.migrateMilitary(id, role);
                bind(post, mob);
                long remaining = MilitaryMending.repair(l, mob, earned);
                if (remaining != earned) post.setChanged();
                earned = remaining;
            }
            if (career != null) data.recordMilitaryWork(id, career, earned, kill);
            else {
                // Contributions saved before specialties were recorded retain their known shared total.
                if (kill) data.recordSoldierKill(id);
                long original = data.progress(id, Profession.SOLDIER.id()).xp();
                data.setProgress(id, Profession.SOLDIER.id(), level(l,id), original + Math.min(earned, Long.MAX_VALUE - original));
            }
            if (currentRole) stats(l, mob);
        }catch(IllegalArgumentException ignored){}
        dead.getPersistentData().remove("KCMilitaryContributors");
    }
    public static SoldierZombie zombify(ServerLevel l,Villager v){
        var s=station(v);if(!military(s))return null;var z=MilitaryModule.ZOMBIE.get().create(l, net.minecraft.world.entity.EntitySpawnReason.CONVERSION);if(z==null)return null;
        v.stopSleeping();z.setUUID(v.getUUID());z.snapTo(v.getX(),v.getY(),v.getZ(),v.getYRot(),v.getXRot());z.setVillagerData(v.getVillagerData());z.setCustomName(v.getCustomName());z.getPersistentData().merge(v.getPersistentData().copy());s.military.putBoolean("zombie",true);var snapshot=saveSoldier(l,v);s.military.put("villager",snapshot);s.military.remove("target");
        stats(l,z);z.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(v.getAttributeBaseValue(Attributes.ATTACK_DAMAGE));z.setHealth(Math.max(1,Math.min(v.getHealth(),z.getMaxHealth())));bind(s,z);TRANSFERRING.add(v.getUUID());try{for(var slot:GEAR)v.setItemSlot(slot,ItemStack.EMPTY);v.discard();l.addFreshEntity(z);}finally{TRANSFERRING.remove(v.getUUID());}s.setChanged();if(l.getEntity(z.getUUID())==z)notice(l,s,z,"zombified");return z;
    }
    private static CompoundTag saveSoldier(ServerLevel level, Villager villager) {
        var output=net.minecraft.world.level.storage.TagValueOutput.createWithContext(
                net.minecraft.util.ProblemReporter.DISCARDING,level.registryAccess());
        villager.saveWithoutId(output);
        var snapshot=output.buildResult();
        snapshot.remove("equipment");
        snapshot.remove("HandItems");
        snapshot.remove("ArmorItems");
        return snapshot;
    }

    public static void detachZombie(ServerLevel level,EmploymentData.Station station){
        if(!station.military.getBooleanOr("zombie", false))return;
        EmploymentData.get(level).saveDetachedSoldier(station.worker,station.military.getCompoundOrEmpty("villager"));
        station.military.remove("zombie");
        station.military.remove("villager");
        station.military.remove("identity");
        station.setChanged();
    }
    public static Villager cure(ServerLevel l,SoldierZombie z){
        var s=station(z);var data=EmploymentData.get(l);
        boolean attached=military(s)&&s.military.getBooleanOr("zombie", false);
        var nbt=attached?s.military.getCompoundOrEmpty("villager").copy():data.detachedSoldier(z.getUUID());
        if(!attached&&nbt.isEmpty())return null;
        var v=net.minecraft.world.entity.EntityType.VILLAGER.create(l, net.minecraft.world.entity.EntitySpawnReason.CONVERSION);if(v==null)return null;nbt.remove("UUID");nbt.remove("Passengers");nbt.remove("HandItems");nbt.remove("ArmorItems");nbt.remove("equipment");v.load(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,l.registryAccess(),nbt));v.setUUID(z.getUUID());v.snapTo(z.getX(),z.getY(),z.getZ(),z.getYRot(),z.getXRot());v.setNoAi(false);v.setVillagerData(z.getVillagerData().withProfession(l.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.VILLAGER_PROFESSION).getOrThrow(VillagerProfession.NONE)));
        if(attached){s.military.remove("zombie");s.military.remove("villager");s.setChanged();}
        data.forgetDetachedSoldier(z.getUUID());
        for(var slot:GEAR)z.setItemSlot(slot,ItemStack.EMPTY);
        z.discard();
        if(attached&&s.active&&v.getUUID().equals(s.worker)){stats(l,v);bind(s,v);}
        else{v.getPersistentData().remove("KCSoldier");residentHealth(l,v);}
        v.setHealth(Math.max(1,Math.min(v.getHealth(),v.getMaxHealth())));if(l.addFreshEntity(v))notice(l,s,v,"cured");return v;
    }
    public static void death(ServerLevel l,LivingEntity v){
        var s=station(v);if(!military(s))return;boolean drops=l.getGameRules().get(GameRules.MOB_DROPS);
        for(int i=0;i<6;i++){var stack=s.equipment.removeItemNoUpdate(i);if(drops&&!stack.isEmpty()&&!EnchantmentHelper.has(stack,net.minecraft.world.item.enchantment.EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP))v.spawnAtLocation((net.minecraft.server.level.ServerLevel)v.level(),stack);}
        if(v instanceof Mob mob)for(var slot:GEAR)mob.setItemSlot(slot,ItemStack.EMPTY);
        var message=noticeMessage(l,v,"died");
        if(v instanceof Villager villager)br.com.residenciasaldeoes.ResidentialMeals.cancel(l,villager);
        ResidenceData.get(l).forgetResidentHunger(v.getUUID());
        s.military.remove("zombie");s.military.remove("villager");s.setChanged();Employment.release(l,v.getUUID());ResidenceData.get(l).unlink(l,v.getUUID());
        sendNotice(l,s,v,message);
    }

    private static net.minecraft.network.chat.Component noticeMessage(ServerLevel level,LivingEntity soldier,String event){
        var residence=ResidenceData.get(level);
        String name=residence.owner(soldier.getUUID())!=null?residence.residentName(soldier.getUUID()):soldier.getDisplayName().getString();
        return net.minecraft.network.chat.Component.translatable("message.kraftcity.soldier."+event,name);
    }

    private static void notice(ServerLevel level,EmploymentData.Station station,LivingEntity soldier,String event){
        sendNotice(level,station,soldier,noticeMessage(level,soldier,event));
    }

    static boolean sendNotice(ServerLevel level,EmploymentData.Station station,LivingEntity soldier,
                                   net.minecraft.network.chat.Component message){
        UUID owner=station!=null&&station.military.read("player", net.minecraft.core.UUIDUtil.CODEC).isPresent()?station.military.read("player", net.minecraft.core.UUIDUtil.CODEC).orElseThrow():null;
        boolean delivered = false;
        for(var player:level.getServer().getPlayerList().getPlayers()){
            if(player.getUUID().equals(owner)||player.level()==level&&player.distanceToSqr(soldier)<=64*64){
                player.sendSystemMessage(message);
                delivered = true;
            }
        }
        return delivered;
    }
}
