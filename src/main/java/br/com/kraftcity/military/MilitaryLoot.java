package br.com.kraftcity.military;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.industry.ProfessionalLoot;
import java.util.Comparator;
import java.util.List;
import java.util.ArrayList;
import java.util.WeakHashMap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import br.com.kraftcity.employment.Profession;
import br.com.residenciasaldeoes.data.ResidenceData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;

final class MilitaryLoot {
    private record Survey(long tick,Military.Mode mode,List<ItemEntity> items,java.util.function.Predicate<ItemEntity> specialized){}
    private static final WeakHashMap<Villager,Survey> SURVEYS=new WeakHashMap<>();
    private static final WeakHashMap<Villager,List<AABB>> ROUTING=new WeakHashMap<>();
    private record Claim(java.util.UUID worker, long expires) {}
    private static final WeakHashMap<ItemEntity,Claim> CLAIMS = new WeakHashMap<>();
    private static final WeakHashMap<Villager,ItemEntity> DESTINATIONS = new WeakHashMap<>();
    private static final WeakHashMap<Villager,MountedLoot> MOUNTED_LOOT = new WeakHashMap<>();

    private static final class MountedLoot {
        final WeakHashMap<ItemEntity,Long> retry = new WeakHashMap<>();
        ItemEntity target;
        double closest;
        long lastProgress;

        boolean stalled(ItemEntity item, double distance, long now) {
            if(target!=item)return false;
            if(distance+.25<closest){
                closest=distance;
                lastProgress=now;
            }
            return now-lastProgress>=100;
        }

        void pursue(ItemEntity item,double distance,long now) {
            if(target==item)return;
            target=item;
            closest=distance;
            lastProgress=now;
        }
    }

    static boolean collecting(Villager soldier) {
        return DESTINATIONS.containsKey(soldier);
    }

    private static void release(Villager soldier) {
        var item = DESTINATIONS.remove(soldier);
        var mounted=MOUNTED_LOOT.get(soldier);
        if(mounted!=null)mounted.target=null;
        var claim = item == null ? null : CLAIMS.get(item);
        if (claim != null && claim.worker().equals(soldier.getUUID())) CLAIMS.remove(item);
    }

    static void finish(Villager soldier){
        boolean mounted=collecting(soldier);
        release(soldier);
        if(ROUTING.remove(soldier)!=null)soldier.getNavigation().stop();
        var horse=MilitaryMount.ridden(soldier);
        if(mounted&&horse!=null)MilitaryMount.brake(horse);
    }

    static void protectRoute(Villager soldier,List<AABB> areas){
        ROUTING.put(soldier,areas);
    }

    static Vec3 limitMovement(Villager soldier,Vec3 movement){
        var areas=ROUTING.get(soldier);
        if(areas==null)return movement;
        var from=soldier.position();
        var to=from.add(movement);
        for(var box:areas){
            if(!box.contains(from)&&(box.contains(to)||box.clip(from,to).isPresent()))return Vec3.ZERO;
        }
        return movement;
    }

    static boolean full(EmploymentData.Station station){
        for(int i=0;i<SoldierMenu.STORAGE;i++){
            var stack=station.getItem(i);
            if(stack.isEmpty()||stack.getCount()<stack.getMaxStackSize())return false;
        }
        return true;
    }

    static boolean collect(ServerLevel level,EmploymentData.Station station,Villager soldier,MilitaryArea area,boolean approach){
        if (MilitaryRole.of(station) == MilitaryRole.ARCHER && Military.mode(station) == Military.Mode.GUARD) {
            finish(soldier);
            return false;
        }
        if(full(station))return false;
        var mode=Military.mode(station);
        var horse=MilitaryMount.ridden(soldier);
        var survey=SURVEYS.get(soldier);
        List<ItemEntity> items;
        if(!approach)items=level.getEntitiesOfClass(ItemEntity.class,(horse==null?soldier:horse).getBoundingBox().inflate(1.2));
        else if(survey==null||survey.mode()!=mode||level.getGameTime()-survey.tick()>=15){
            items=level.getEntitiesOfClass(ItemEntity.class,area.bounds(),item->item.isAlive()&&!item.hasPickUpDelay()&&MilitaryDropOrigin.belongsTo(item,soldier)
                &&MilitaryDropOrigin.within(station,item));
            var continuing=horse==null?null:DESTINATIONS.get(soldier);
            items.sort(Comparator.<ItemEntity>comparingInt(item->item==continuing?0:1)
                    .thenComparingDouble((horse==null?soldier:horse)::distanceToSqr).thenComparingInt(ItemEntity::getId));
            survey = new Survey(level.getGameTime(),mode,items,ProfessionalLoot.professionalPriority(level,area.bounds()));
            SURVEYS.put(soldier,survey);
        }else items=survey.items();
        if(items.isEmpty())return false;
        var mounted=horse!=null&&approach?MOUNTED_LOOT.computeIfAbsent(soldier,unused->new MountedLoot()):null;
        long now=level.getGameTime();
        var homes=residentialAreas(level,area);
        var specialized=approach ? survey.specialized() : ProfessionalLoot.professionalPriority(level,area.bounds());
        int attempts=0;
        boolean checkedSafety=false;
        for(var item:items){
            var point=item.position();
            var claim=CLAIMS.get(item);
            if(claim!=null&&claim.expires()>level.getGameTime()&&!claim.worker().equals(soldier.getUUID()))continue;
            var stack = item.getItem();
            int room = capacity(station, stack);
            if (MilitaryRole.of(station) == MilitaryRole.ARCHER && MilitaryAmmo.arrow(stack))
                room = MilitaryAmmo.usesInfinity(level, station) ? 0
                        : Math.min(room, MilitaryAmmo.LIMIT - MilitaryAmmo.count(station));
            boolean combatLoot = MilitaryDropOrigin.combatLoot(item);
            if(!item.isAlive()||!MilitaryDropOrigin.belongsTo(item,soldier)||item.hasPickUpDelay()
                ||!MilitaryDropOrigin.within(station,item)||room<=0||specialized.test(item)||!combatLoot&&blocked(homes,point))continue;
            if (!checkedSafety) {
                if (!Military.mealIsSafe(level, station, soldier)) return false;
                checkedSafety = true;
            }
            if(horse==null ? soldier.distanceToSqr(item)<=1.44&&soldier.hasLineOfSight(item)
                    : MilitaryMount.reachesLoot(horse,soldier,item)){
                if (approach && ProfessionalLoot.professionalPriority(level,item.getBoundingBox()).test(item)) continue;
                int moved = store(station, stack, room);
                soldier.take(item, moved);
                if(stack.isEmpty())item.discard();
                else item.setItem(stack.copy());
                station.setChanged();
                finish(soldier);
                return true;
            }
            if(mounted!=null&&mounted.retry.getOrDefault(item,0L)>now)continue;
            if(approach&&attempts++<16){
                double distance=mounted==null?0:horse.distanceTo(item);
                if(mounted!=null&&mounted.stalled(item,distance,now)){
                    mounted.retry.put(item,now+200);
                    finish(soldier);
                    continue;
                }
                java.util.function.Predicate<Vec3> allowed = node -> combatLoot || !blocked(homes,node);
                boolean moving = horse == null ? area.move(soldier,point,MilitaryArea.WALK,allowed)
                        : MilitaryMount.approachLoot(level,horse,area,item,allowed);
                if (!moving && horse == null && mode == Military.Mode.GUARD)
                    moving = area.leaveGuardPost(station.pos, soldier, point);
                if(moving){
                    if (DESTINATIONS.get(soldier) != item) {
                        release(soldier);
                        DESTINATIONS.put(soldier, item);
                    }
                    CLAIMS.put(item, new Claim(soldier.getUUID(), now+40));
                    if(mounted!=null)mounted.pursue(item,distance,now);
                    if (!combatLoot) protectRoute(soldier,homes);
                    return true;
                }
                if(mounted!=null){
                    boolean abandoned=DESTINATIONS.get(soldier)==item;
                    mounted.retry.put(item,now+(abandoned?200:40));
                    if(abandoned)finish(soldier);
                }
            }
        }
        return false;
    }

    static boolean blocked(List<AABB> areas,Vec3 point){
        return areas.stream().anyMatch(box->box.contains(point));
    }

    static List<AABB> residentialAreas(ServerLevel level,MilitaryArea area){
        var result=new ArrayList<AABB>();
        for(var home:ResidenceData.get(level).homes()){
            if(!home.dimension.equals(level.dimension())||!level.hasChunkAt(home.pos))continue;
            var box=home.bounds();
            if(area.intersects(box))result.add(box);
        }
        return result;
    }

    static List<AABB> protectedAreas(ServerLevel level,MilitaryArea area){
        var result=residentialAreas(level,area);
        for(var post:EmploymentData.get(level).stations()){
            if(!post.active||!post.dimension.equals(level.dimension())||post.sector==Profession.Sector.MILITARY||post.profession==Profession.COLLECTOR
                ||!level.hasChunkAt(post.pos))continue;
            var box=post.sector==Profession.Sector.INDUSTRIAL
                ?br.com.kraftcity.industry.IndustrialWork.area(level,post):AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(post.pos));
            if(area.intersects(box))result.add(box);
            if(post.worker!=null)br.com.kraftcity.workforce.WorkforceData.get(level).worker(post.worker)
                .flatMap(br.com.kraftcity.workforce.WorkerRecord::area)
                .filter(work->work.dimension().equals(level.dimension()))
                .map(work->new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(work.min()),net.minecraft.world.phys.Vec3.atLowerCornerOf(work.max().offset(1,1,1))))
                .filter(area::intersects).ifPresent(result::add);
        }
        return result;
    }

    static int capacity(EmploymentData.Station station,ItemStack stack){
        int total = 0;
        for (int slot = 0; slot < SoldierMenu.STORAGE; slot++)
            total += space(station.getItem(slot), stack);
        return total;
    }

    static int store(EmploymentData.Station station, ItemStack stack, int limit) {
        int remaining = Math.min(limit, stack.getCount());
        int requested = remaining;
        for (int slot = 0; slot < SoldierMenu.STORAGE && remaining > 0; slot++) {
            var stocked = station.getItem(slot);
            int amount = Math.min(remaining, space(stocked, stack));
            if (amount <= 0) continue;
            if (stocked.isEmpty()) station.setItem(slot, stack.copyWithCount(amount));
            else stocked.grow(amount);
            remaining -= amount;
        }
        int accepted = requested - remaining;
        stack.shrink(accepted);
        return accepted;
    }

    private static int space(ItemStack stored,ItemStack stack){
        if(stored.isEmpty())return stack.getMaxStackSize();
        return ItemStack.isSameItemSameComponents(stored,stack)?Math.max(0,stored.getMaxStackSize()-stored.getCount()):0;
    }
}
