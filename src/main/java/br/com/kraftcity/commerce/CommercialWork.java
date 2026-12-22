package br.com.kraftcity.commerce;

import br.com.kraftcity.employment.*;
import br.com.kraftcity.industry.*;
import br.com.kraftcity.logistics.DiscardChests;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.block.IronPlateBlock.Food;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.phys.*;
import net.minecraftforge.common.ForgeHooks;

/** One operation at a time, no item escrow/copy: validate -> simulate -> commit on the server thread. */
public final class CommercialWork {
    private record Sample(long at,int workerAge,UUID worker,long epoch,BlockPos pos){}
    private static final Map<UUID,Sample> SAMPLES=new HashMap<>();
    private record Production(UUID station, long epoch, long at) {}
    private static final Map<Villager,Production> PRODUCTION=new WeakHashMap<>();

    static void animateProduction(ServerLevel level, EmploymentData.Station station, Villager worker) {
        PRODUCTION.put(worker,new Production(station.id,station.commerce.getLongOr("epoch", 0L),level.getGameTime()));
    }

    public static boolean animatingProduction(ServerLevel level, EmploymentData.Station station, Villager worker) {
        var animation=PRODUCTION.get(worker);
        return animation!=null&&animation.station().equals(station.id)
            &&animation.epoch()==station.commerce.getLongOr("epoch", 0L)
            &&level.getGameTime()-animation.at()<=10&&ownsNavigation(worker);
    }
    public static boolean commercial(EmploymentData.Station s){return s!=null&&s.active&&s.worker!=null&&s.profession!=null&&s.sector==Profession.Sector.COMMERCIAL;}
    public static int level(ServerLevel l,EmploymentData.Station s){return Math.min(5,Math.max(1,WorkforceData.get(l).progress(s.worker,s.profession.id()).level()));}
    public static AABB area(BlockPos post, boolean smoker) {
        return BakerWork.area(post).move(0, smoker ? -1 : 0, 0);
    }

    public static int duration(int level){return BakerWork.RECIPE_TICKS;}

    public static int productionExperienceGoal(int level) {
        return 25 * Math.max(1, Math.min(5, level));
    }

    public static int dailyProductionLimit(Profession profession, int level) {
        int plates = Math.max(1, Math.min(5, level)) + 2;
        return plates * switch (profession) {
            case BAKER -> Food.BREAD.itemsPerPlate();
            case CONFECTIONER -> Food.CAKE.itemsPerPlate();
            case GRILL_COOK -> Food.ROAST.itemsPerPlate();
            default -> 0;
        };
    }

    static void recordProductionExperience(ServerLevel level, EmploymentData.Station station, Villager worker, int produced) {
        WorkforceData.get(level).awardExperience(worker.getUUID(),station.profession,produced);
    }

    public static boolean ownsNavigation(Villager v){
        if(br.com.kraftcity.employment.ResidentWaterEscape.active(v)||br.com.residenciasaldeoes.ResidentialMeals.ownsNavigation(v))return false;
        if(!(v.level() instanceof ServerLevel l))return false;var s=EmploymentData.get(l).assigned(v.getUUID());
        return s!=null&&commercial(s)&&l.hasChunkAt(s.pos)&&!v.isSleeping()&&!l.isThundering()&&!Employment.fleeing(v)&&IndustrialWork.day(l)
            &&!v.getPersistentData().getBooleanOr("residenciasaldeoes_home_return_forced", false)
            &&!v.getPersistentData().contains("residenciasaldeoes_emerald_transfer")&&!v.getPersistentData().contains("residenciasaldeoes_night_door_task");
    }
    public static boolean beforeHome(ServerLevel level,Villager worker){
        if(!br.com.residenciasaldeoes.VillagerResidenceEvents.sunsetHours(level.getOverworldClockTime())
                ||worker.isSleeping()||worker.isTrading()||level.isThundering()||Employment.fleeing(worker)
                ||br.com.residenciasaldeoes.ResidentialMeals.ownsNavigation(worker))return false;
        var station=EmploymentData.get(level).assigned(worker.getUUID());
        if(!commercial(station)||!level.hasChunkAt(station.pos)||!Employment.valid(level,worker.getUUID()))return false;
        if(station.profession==Profession.BAKER)BakerWork.migrate(station);
        if(station.getItem(EmploymentData.BAKER_OUTPUT).isEmpty()&&station.getItem(EmploymentData.BAKER_CARGO).isEmpty())return false;
        long day=Math.floorDiv(level.getOverworldClockTime(),24000);
        long now=level.getGameTime();
        if(!station.commerce.contains("sunset_delivery_day")||station.commerce.getLongOr("sunset_delivery_day", 0L)!=day){
            station.commerce.putLong("sunset_delivery_day",day);
            station.commerce.putLong("sunset_delivery_until",now+220);
            station.setChanged();
        }
        if(now>=station.commerce.getLongOr("sunset_delivery_until", 0L)){
            IndustrialWork.alert(level,station,"discard_pending","Descarte pendente. Os produtos foram preservados no posto.");
            return false;
        }
        return station.profession==Profession.BAKER?BakerWork.deposit(level,station,worker)
            :SpecialtyWork.deliver(level,station,worker,false);
    }

    public static void tick(ServerLevel l,EmploymentData.Station s){
        if(!commercial(s)||!l.hasChunkAt(s.pos)||!(l.getEntity(s.worker) instanceof Villager v)){SAMPLES.remove(s.id);return;}
        if(br.com.kraftcity.builder.BuilderSafety.evacuating(v)){SAMPLES.remove(s.id);return;}
        long now=l.getGameTime(),epoch=s.commerce.getLongOr("epoch", 0L);var old=SAMPLES.put(s.id,new Sample(now,v.tickCount,s.worker,epoch,s.pos));
        int delta=old!=null&&old.worker.equals(s.worker)&&old.epoch==epoch&&old.pos.equals(s.pos)&&v.tickCount>=old.workerAge?
            (int)Math.min(20,Math.max(0,Math.min(now-old.at,v.tickCount-old.workerAge))):0;
        step(l,s,delta);
    }
    /** Elapsed active ticks are supplied only by the server scheduler; tests exercise the same bounded step. */
    public static void step(ServerLevel l,EmploymentData.Station s,int elapsedTicks){
        if(!l.getServer().isSameThread())throw new IllegalStateException("Commercial work off server thread");
        if(elapsedTicks<0||elapsedTicks>20)throw new IllegalArgumentException("Unbounded operation delta");
        if(!commercial(s)||!l.hasChunkAt(s.pos)||!Employment.valid(l,s.worker)||!(l.getEntity(s.worker) instanceof Villager v))return;
        if(br.com.kraftcity.employment.ResidentWaterEscape.active(v)||br.com.kraftcity.builder.BuilderSafety.evacuating(v))return;
        BakerShift.observe(l);
        if(s.profession==Profession.BAKER){
            BakerWork.migrate(s);
        }
        if(!IndustrialWork.day(l)){
            beforeHome(l,v);
            pause(s);
            return;
        }
        if(WorkplaceVisits.leaving(v))return;
        if(!ownsNavigation(v)){state(s,v.getPersistentData().contains("residenciasaldeoes_emerald_transfer")?"Pausa para transporte residencial; progresso preservado.":"Pausa por clima/rotina residencial; progresso preservado.");return;}
        if(ProfessionalReturn.pending(s,v)){
            if(!BakerWork.atPost(l,s,v))return;
            ProfessionalReturn.complete(v);
        }
        if (SpecialtyWork.supports(s.profession)) {
            SpecialtyWork.tick(l,s,v,elapsedTicks);
            return;
        }
        var plans=CommercialRecipes.plans(l,s.profession);
        if(plans.isEmpty()){state(s,"Receita aprovada indisponível.");return;}
        String id=s.commerce.getStringOr("recipe", "");
        var plan=id.isEmpty()?plans.get(0):CommercialRecipes.byId(l,s.profession,id);
        if(plan==null){state(s,"Receita removida; operação pausada.");return;}
        bake(l,s,v,plan,elapsedTicks);
    }
    private static void bake(ServerLevel level, EmploymentData.Station station, Villager worker,
                             CommercialRecipes.Plan plan, int ticks) {
        if (BakerWork.handleLogistics(level, station, worker)) return;
        if (!BakerWork.atPost(level, station, worker)) {
            state(station, "Indo ao posto de trabalho.");
            return;
        }
        if (!IndustrialWork.allowed(level, station, worker, station.pos, null, "commercial_produce")
                || !stillWorker(level, station, worker) || !IndustrialWork.day(level) || !ownsNavigation(worker)
                || !BakerWork.atPost(level, station, worker)) {
            state(station, "Proteção/vínculo recusou a operação.");
            return;
        }
        int remaining = BakerWork.breadRemaining(level, station, worker);
        if (remaining == 0) return;
        int previousElapsed = station.commerce.getIntOr("elapsed", 0);
        if (previousElapsed == 0) {
            BakerWork.stageBatch(station, remaining);
        } else if (station.getItem(EmploymentData.BAKER_INPUT).getCount() < BakerWork.WHEAT_PER_LOAF) {
            BakerWork.fillInput(station, BakerWork.WHEAT_PER_LOAF);
        }
        var input = station.getItem(EmploymentData.BAKER_INPUT);
        if (!input.is(Items.WHEAT) || input.getCount() < BakerWork.WHEAT_PER_LOAF
                || !station.getItem(EmploymentData.BAKER_OUTPUT).isEmpty()) return;
        int elapsed = Math.min(BakerWork.RECIPE_TICKS, previousElapsed + ticks);
        if(ticks>0)animateProduction(level,station,worker);
        station.commerce.putString("recipe", plan.id().toString());
        station.commerce.remove("baker_completed");
        station.commerce.putInt("elapsed", elapsed);
        state(station, "Produzindo pão.");
        station.setChanged();
        if (elapsed < BakerWork.RECIPE_TICKS) return;
        int loaves = Math.min(remaining, Math.min(Food.BREAD.itemsPerPlate(), input.getCount() / BakerWork.WHEAT_PER_LOAF));
        station.removeItem(EmploymentData.BAKER_INPUT, loaves * BakerWork.WHEAT_PER_LOAF);
        var bread = plan.output();
        bread.setCount(loaves);
        station.setItem(EmploymentData.BAKER_OUTPUT, bread);
        BakerWork.recordBread(level, worker, loaves);
        recordProductionExperience(level, station, worker, loaves);
        station.commerce.remove("recipe");
        station.commerce.putInt("elapsed", 0);
        station.commerce.putBoolean("baker_completed", true);
        state(station, loaves == 1 ? "Pão pronto." : "Pães prontos.");
        station.setChanged();
    }

    static boolean stillWorker(ServerLevel l,EmploymentData.Station s,Villager v){return commercial(s)&&v.getUUID().equals(s.worker)&&l.getEntity(s.worker)==v&&Employment.valid(l,s.worker);}
    public static int count(EmploymentData.Station s,Item input){
        int bakery=0;
        if(s.sector==Profession.Sector.COMMERCIAL) for(int slot=EmploymentData.BAKER_INPUT;slot<EmploymentData.COMMERCIAL_SLOTS;slot++)
            if(s.getItem(slot).is(input)) bakery+=s.getItem(slot).getCount();
        int n=s.getItem(28).is(input)?s.getItem(28).getCount():0;for(int i=0;i<27;i++)if(s.getItem(i).is(input))n+=s.getItem(i).getCount();return n+bakery;}
    static void state(EmploymentData.Station s,String value){if(!s.commerce.getStringOr("status", "").equals(value)){s.commerce.putString("status",value);s.setChanged();}}
    private static void pause(EmploymentData.Station s){state(s,"Pausa noturna/retorno residencial; progresso preservado.");}
    static boolean fuelAvailable(ServerLevel level,EmploymentData.Station s,CommercialRecipes.Plan plan){
        if(EmploymentConfig.COOKING_FUEL.get()!=EmploymentConfig.CookingFuel.VANILLA_FUEL)return false;
        long heat=s.commerce.getLongOr("heat", 0L);
        for(int i=0;i<31&&heat<plan.heat();i++)if(i!=27&&i!=28&&i!=29)heat+=(long)burnTime(level,s.getItem(i))*s.getItem(i).getCount();
        return heat>=plan.heat();
    }
    static int fuelSlot(ServerLevel level, Container s){
        if(burnTime(level,s.getItem(30))>0)return 30;
        for(int i=0;i<27;i++)if(burnTime(level,s.getItem(i))>0)return i;return -1;
    }
    private static int burnTime(ServerLevel level,ItemStack fuel) {
        var params = new net.minecraft.world.level.storage.loot.LootParams.Builder(level).create();
        int vanilla = net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt.getFromItem(
                fuel, net.minecraft.core.component.DataComponents.COOKING_FUEL,
                net.minecraft.world.item.component.CookingFuel::burnTime,
                new net.minecraft.world.level.storage.loot.LootContext.Builder(params).create(java.util.Optional.empty()),0);
        return net.minecraftforge.event.ForgeEventFactory.getItemBurnTime(fuel,vanilla,RecipeType.SMELTING);
    }
    public static void cancel(EmploymentData.Station s){s.commerce.remove("recipe");s.commerce.remove("baker_completed");s.commerce.putInt("elapsed",0);s.setChanged();}
    public static void clearSamples(){SAMPLES.clear();PRODUCTION.clear();}
    private CommercialWork(){}
}
