package br.com.kraftcity.commerce;

import br.com.kraftcity.persistence.ItemMetadata;
import br.com.kraftcity.compat.BlockInteraction;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.industry.FarmerLogistics;
import br.com.kraftcity.industry.IndustrialIdle;
import br.com.kraftcity.industry.IndustrialWork;
import br.com.kraftcity.employment.WorkplaceVisits;
import br.com.kraftcity.logistics.DiscardBinding;
import br.com.kraftcity.logistics.DiscardChests;
import br.com.kraftcity.logistics.DiscardLids;
import br.com.kraftcity.logistics.ProfessionalSupply;
import br.com.residenciasaldeoes.block.IronPlateBlock.Food;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.minecraft.core.registries.BuiltInRegistries;

/** Production slots, physical supply/delivery, and the confectioner's container receipts. */
public final class SpecialtyWork {
    public static final List<Item> CAKE_INPUTS = List.of(Items.WHEAT, Items.SUGAR_CANE, Items.MILK_BUCKET, Items.EGG);
    private static final int INPUT = EmploymentData.SPECIALTY_INPUT;
    private static final int OUTPUT = EmploymentData.BAKER_OUTPUT;
    private static final String RECEIPT = "KraftCityMilkReceipt";
    private static final String RETURNS = "empty_bucket_returns";
    private static final String LAST_MILK_SOURCE = "last_milk_source";
    private static final int MAX_PENDING_RETURNS = 36;
    private static final int LEGACY_BUCKET_RETURN_DISTANCE = 250;
    private static final Set<Villager> processing=new HashSet<>();
    private static final WeakHashMap<Villager, Long> nextBucketReturn = new WeakHashMap<>();
    private static final WeakHashMap<Villager, Source> legacyBucketRoutes = new WeakHashMap<>();
    private static final WeakHashMap<Villager, Long> nextBuckets = new WeakHashMap<>();
    private static final WeakHashMap<Villager, Long> nextScan = new WeakHashMap<>();
    private static final WeakHashMap<Villager,Map<String,Long>> industrialRetry = new WeakHashMap<>();
    private static final WeakHashMap<Villager, Source> supplyRoute = new WeakHashMap<>();
    private record Source(EmploymentData.Station station, BlockPos pos) {}

    public static boolean supports(Profession profession) {
        return profession == Profession.CONFECTIONER || profession == Profession.GRILL_COOK;
    }

    public static int countInputs(Profession profession) { return profession == Profession.CONFECTIONER ? 4 : 1; }

    public static boolean acceptsInput(Profession profession,int index,ItemStack stack,ServerLevel level) {
        if (profession == Profession.CONFECTIONER) return stack.is(CAKE_INPUTS.get(index));
        return level != null ? meatPlan(level, stack) != null : CommercialRecipes.rawMeat(stack);
    }

    public static int dailyLimit(int level) { return CommercialWork.dailyProductionLimit(Profession.CONFECTIONER, level); }

    public static int grillMeatLimit(int level) { return CommercialWork.dailyProductionLimit(Profession.GRILL_COOK, level); }

    static void tick(ServerLevel level, EmploymentData.Station station, Villager worker, int delta) {
        if(!processing.add(worker))return;
        try {
            process(level,station,worker,delta);
        } finally {
            processing.remove(worker);
        }
    }

    private static void process(ServerLevel level, EmploymentData.Station station, Villager worker, int delta) {
        if (!station.commerce.getBooleanOr("specialty_slots", false)) migrate(level,station);
        boolean pastry=station.profession==Profession.CONFECTIONER;
        if(pastry&&returnBuckets(level,station,worker))return;
        if (!station.getItem(OUTPUT).isEmpty()) {
            deliver(level,station,worker,true);
            return;
        }
        if (station.commerce.getBooleanOr("specialty_return", false)) {
            if (!BakerWork.atPost(level, station, worker)) return;
            station.commerce.remove("specialty_return");
            station.setChanged();
            return;
        }
        var production = quota(level, worker, station.profession);
        String product = pastry ? "cakes" : "cooked";
        int remaining = CommercialWork.dailyProductionLimit(station.profession, CommercialWork.level(level, station))
                - production.getIntOr(product, 0);
        if (remaining <= 0) {
            BakerWork.atPost(level,station,worker);
            CommercialWork.state(station, pastry ? "Limite diário de bolos atingido." : "Limite diário de carnes assadas atingido.");
            return;
        }
        if(pastry)stageAvailableCakeInputs(level,station);
        if (pastry &&station.commerce.getListOrEmpty(RETURNS).size()>=MAX_PENDING_RETURNS) {
            CommercialWork.state(station,"Aguardando espaço para devolver baldes ao fornecedor.");
            return;
        }
        ItemStack result = result(level, station);
        if (!result.isEmpty()) {
            if (!BakerWork.atPost(level, station, worker)) {
                CommercialWork.state(station, "Aguardando acesso ao ponto de fabricação.");
                return;
            }
            if (!stageRecipe(level, station, remaining)) return;
            if (!allowed(level, station, worker, station.pos, "commercial_produce")
                    || !BakerWork.atPost(level, station, worker)
                    || !ItemStack.matches(result,result(level,station))) return;
            int previousElapsed=station.commerce.getIntOr("elapsed", 0);
            int elapsed = Math.min(BakerWork.RECIPE_TICKS,previousElapsed + delta);
            boolean advancing=elapsed>previousElapsed;
            if(advancing){
                CommercialWork.animateProduction(level,station,worker);
                if(station.profession==Profession.GRILL_COOK)
                    br.com.kraftcity.employment.GrillWorkBlock.showProduction(level,station.pos);
            }
            station.commerce.putInt("elapsed", elapsed);
            station.setChanged();
            CommercialWork.state(station, "Produzindo no posto.");
            br.com.kraftcity.industry.IndustrialIdle.interrupt(worker);
            if (advancing && elapsed % 40 < delta) {
                worker.swing(InteractionHand.MAIN_HAND, true);
                if(station.profession==Profession.GRILL_COOK){
                    var front=station.pos.relative(level.getBlockState(station.pos).getValue(br.com.kraftcity.employment.WorkBlock.FACING));
                    var point=Vec3.atCenterOf(station.pos).lerp(Vec3.atCenterOf(front),.55);
                    level.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE,point.x,point.y+.18,point.z,2,.05,.06,.05,.01);
                }
            }
            if (elapsed < BakerWork.RECIPE_TICKS || !station.getItem(OUTPUT).isEmpty()) return;

            int produced = pastry ? 1 : Math.min(remaining,
                    Math.min(Food.ROAST.itemsPerPlate(), station.getItem(INPUT).getCount()));
            if (produced == 0 || pastry && !emptyBucket(station)) return;
            for (int i=0;i<countInputs(station.profession);i++) station.removeItem(INPUT+i,produced);
            result.setCount(produced);
            station.setItem(OUTPUT, result);
            production.putInt(product, production.getIntOr(product, 0) + produced);
            station.commerce.putInt("elapsed", 0);
            station.setChanged();
            CommercialWork.recordProductionExperience(level, station, worker, produced);
            return;
        }

        if (station.commerce.getIntOr("elapsed", 0)>0) {
            station.commerce.putInt("elapsed",0);
            station.setChanged();
        }
        if (findSupplies(level, station, worker)) return;
        if (!worker.isNoAi() && worker.getPersistentData().contains("KraftCityPickupItems")
                && net.neoforged.neoforge.event.EventHooks.canEntityGrief(level,worker)
                && FarmerLogistics.collect(level,station,worker)) return;
        if(station.profession==Profession.GRILL_COOK)IndustrialIdle.tick(level,station,worker);
        else BakerWork.atPost(level, station, worker);
        CommercialWork.state(station, "Aguardando insumos nos descartes dos fornecedores.");
    }

    private static void migrate(ServerLevel level,EmploymentData.Station station) {
        int elapsed=0;
        var previous=net.minecraft.resources.Identifier.tryParse(station.commerce.getStringOr("recipe", ""));
        if(station.profession==Profession.GRILL_COOK&&previous!=null&&station.getItem(INPUT).isEmpty()
                &&level.getServer().getRecipeManager().byKey(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE,previous))
                    .map(net.minecraft.world.item.crafting.RecipeHolder::value).orElse(null) instanceof net.minecraft.world.item.crafting.AbstractCookingRecipe old) {
            int slot=EmploymentData.INPUT_A;
            if(!old.input().test(station.getItem(slot)))
                slot=IndustrialWork.find(station,old.input()::test,0,EmploymentData.COMMON);
            if(slot>=0&&meatPlan(level,station.getItem(slot))!=null) {
                station.setItem(INPUT,station.removeItem(slot,1));
                elapsed=Math.max(0,Math.min(BakerWork.RECIPE_TICKS,station.commerce.getIntOr("elapsed", 0)));
            }
        }
        // Former sugar recipes cannot be resumed as cake recipes, but all inventory is retained.
        station.commerce.remove("recipe");
        station.commerce.putInt("elapsed",elapsed);
        station.commerce.putBoolean("specialty_slots",true);
        station.setChanged();
    }

    private static List<Integer> inputSlots(ServerLevel level,EmploymentData.Station station) {
        var slots = new ArrayList<Integer>();
        for (int i=0;i<countInputs(station.profession);i++) {
            int source = INPUT+i;
            if (!acceptsInput(station.profession,i,station.getItem(source),level)) {
                source = -1;
                for (int slot=0;slot<EmploymentData.SLOTS;slot++) {
                    if (acceptsInput(station.profession,i,station.getItem(slot),level)) {
                        source=slot;
                        break;
                    }
                }
            }
            if (source<0) return List.of();
            slots.add(source);
        }
        return slots;
    }

    private static ItemStack result(ServerLevel level,EmploymentData.Station station) {
        var slots = inputSlots(level,station);
        if (slots.isEmpty()) return ItemStack.EMPTY;
        if (station.profession==Profession.CONFECTIONER) return new ItemStack(Items.CAKE);
        return meatPlan(level,station.getItem(slots.get(0))).output();
    }

    private static CommercialRecipes.Plan meatPlan(ServerLevel level,ItemStack item) {
        return CommercialRecipes.plans(level,Profession.GRILL_COOK).stream()
                .filter(plan -> item.is(plan.input())).findFirst().orElse(null);
    }

    private static void stageAvailableCakeInputs(ServerLevel level,EmploymentData.Station station){
        for(int i=0;i<CAKE_INPUTS.size();i++){
            if(!station.getItem(INPUT+i).isEmpty())continue;
            int ingredient=i;
            int source=IndustrialWork.find(station,stack->acceptsInput(station.profession,ingredient,stack,level),0,EmploymentData.COMMON);
            if(source>=0)station.setItem(INPUT+i,station.removeItem(source,1));
        }
    }

    private static boolean stageRecipe(ServerLevel level, EmploymentData.Station station, int remaining) {
        var slots = inputSlots(level,station);
        if (slots.isEmpty()) return false;
        for (int i=0;i<slots.size();i++) {
            if (slots.get(i)==INPUT+i) continue;
            if (!station.getItem(INPUT+i).isEmpty()) return false;
        }
        for (int i=0;i<slots.size();i++)
            if (slots.get(i)!=INPUT+i) station.setItem(INPUT+i,station.removeItem(slots.get(i),1));
        if (station.profession == Profession.GRILL_COOK && station.commerce.getIntOr("elapsed", 0) == 0) {
            stageGrillBatch(station, Math.min(remaining, Food.ROAST.itemsPerPlate()));
        }
        return true;
    }

    private static void stageGrillBatch(EmploymentData.Station station, int quantity) {
        var input = station.getItem(INPUT);
        int available = input.getCount();
        for (int slot = 0; slot < EmploymentData.SLOTS && available < quantity; slot++) {
            var stock = station.getItem(slot);
            if (ItemStack.isSameItemSameComponents(input, stock)) available += stock.getCount();
        }
        // A partially stocked recipe can still run the original single-piece cycle.
        if (available < quantity) return;
        for (int slot = 0; slot < EmploymentData.SLOTS && input.getCount() < quantity; slot++) {
            if (ItemStack.isSameItemSameComponents(input, station.getItem(slot))) {
                input.grow(station.removeItem(slot, quantity - input.getCount()).getCount());
            }
        }
    }

    private static CompoundTag quota(ServerLevel level,Villager worker,Profession profession) {
        var root=worker.getPersistentData();
        var data=root.getCompoundOrEmpty("KraftCityCommercialQuota");
        var quota=data.getCompoundOrEmpty(profession.path);
        long shift=BakerShift.observe(level);
        if (!quota.contains("shift")||quota.getLongOr("shift", 0L)!=shift) {
            quota=new CompoundTag();
            quota.putLong("shift",shift);
        }
        data.put(profession.path,quota);
        root.put("KraftCityCommercialQuota",data);
        return quota;
    }

    public record IngredientQuota(net.minecraft.resources.Identifier item,int used,int limit){}

    public static List<IngredientQuota> visibleQuotas(ServerLevel level,EmploymentData.Station station,Villager worker){
        if(station.profession!=Profession.CONFECTIONER||worker==null)return List.of();
        var totals=quota(level,worker,station.profession);
        int limit=dailyLimit(CommercialWork.level(level,station));
        return CAKE_INPUTS.stream().map(BuiltInRegistries.ITEM::getKey)
            .map(id->new IngredientQuota(id,Math.max(0,totals.getIntOr(id.toString(), 0)),limit)).toList();
    }

    public static int grillMeatToday(ServerLevel level,Villager worker) {
        return worker==null?0:grillMeatQuota(level,worker).getIntOr("meat", 0);
    }

    private static CompoundTag grillMeatQuota(ServerLevel level,Villager worker) {
        var totals=quota(level,worker,Profession.GRILL_COOK);
        if(!br.com.kraftcity.persistence.NbtTypes.contains(totals, "meat", Tag.TAG_INT)){
            // Existing worlds store one legacy counter per item ID for the current shift.
            long used=0;
            for(var key:List.copyOf(totals.keySet())){
                if(!key.contains(":"))continue;
                used+=Math.max(0,totals.getIntOr(key, 0));
                totals.remove(key);
            }
            totals.putInt("meat",(int)Math.min(Integer.MAX_VALUE,used));
        }
        return totals;
    }

    private static boolean available(ServerLevel level,EmploymentData.Station station,Villager worker,ItemStack stack) {
        if (stack.isEmpty()) return false;
        var item=stack.getItem();
        if (station.profession==Profession.CONFECTIONER) {
            if (!CAKE_INPUTS.contains(item)) return false;
        } else {
            return meatPlan(level,stack)!=null
                &&grillMeatToday(level,worker)<grillMeatLimit(CommercialWork.level(level,station))
                &&IndustrialWork.insert(station,stack,false);
        }
        String id=BuiltInRegistries.ITEM.getKey(item).toString();
        int limit=dailyLimit(CommercialWork.level(level,station));
        return quota(level,worker,station.profession).getIntOr(id, 0)<limit
                &&CommercialWork.count(station,item)<limit&&IndustrialWork.insert(station,new ItemStack(item),false);
    }

    private static boolean findSupplies(ServerLevel level,EmploymentData.Station station,Villager worker) {
        var previous=supplyRoute.remove(worker);
        if(previous!=null){
            if(ProfessionalSupply.withinRange(station.pos,previous.pos)&&validSource(level,previous)
                    &&visitSource(level,station,worker,previous))return true;
            worker.getNavigation().stop();
        }
        if (level.getGameTime()<nextScan.getOrDefault(worker,0L))return false;
        var sources=sources(level,station,profession->true);
        for (var source:sources)
            if (!source.equals(previous)&&visitSource(level,station,worker,source)) return true;
        nextScan.put(worker,level.getGameTime()+40);
        return false;
    }

    private static boolean visitSource(ServerLevel level,EmploymentData.Station station,Villager worker,Source source) {
        Predicate<ItemStack> desired=stack->available(level,station,worker,stack);
        if (!hasContents(level,worker,source,desired)) return false;
        int travel=visit(level,worker,source.pos,()->FarmerLogistics.approachSupply(level,worker,source.pos,
                inventory -> first(inventory,desired)>=0, side->inventory(level,worker,source,side)));
        if (travel<0) return false;
        CommercialWork.state(station,"Buscando insumos no descarte industrial.");
        if (travel>0) return take(level,station,worker,source,desired);
        supplyRoute.put(worker,source);
        return true;
    }

    private static List<Source> sources(ServerLevel level,EmploymentData.Station station,Predicate<Profession> eligible){
        return new ArrayList<>(ProfessionalSupply.sources(level,station.pos,station,post->eligible.test(post.profession))
                .stream().map(source->new Source(source.station(),source.pos())).toList());
    }

    private static boolean validSource(ServerLevel level,Source source) {
        return ProfessionalSupply.valid(level,new ProfessionalSupply.Source(source.station,source.pos));
    }

    private static IItemHandler inventory(ServerLevel level,Villager worker,Source source,Direction side) {
        var box=DiscardChests.at(level,source.pos);
        if(box!=null)return new InvWrapper(box);
        var tile=DiscardChests.capability(level,source.pos);
        return tile==null?null:DiscardChests.supplyHandler(level,tile,worker,source.station,side);
    }

    private static int first(IItemHandler inventory,Predicate<ItemStack> desired) {
        if (inventory==null)return -1;
        for(int i=0;i<inventory.getSlots();i++)
            if(desired.test(inventory.extractItem(i,1,true)))return i;
        return -1;
    }

    private static boolean hasContents(ServerLevel level,Villager worker,Source source,Predicate<ItemStack> desired) {
        for (var side:Direction.values()) if(first(inventory(level,worker,source,side),desired)>=0)return true;
        return false;
    }

    private static boolean take(ServerLevel level,EmploymentData.Station station,Villager worker,Source source,Predicate<ItemStack> desired) {
        if(!mayOpen(level,station,worker,source.pos,"commercial_supply")||!validSource(level,source)
                ||!ProfessionalSupply.withinRange(station.pos,source.pos))return false;
        var inventory=inventory(level,worker,source,DiscardChests.interactionSide(source.pos,worker));
        if(station.profession==Profession.GRILL_COOK)return takeGrillMeat(level,station,worker,source,inventory);
        int slot=first(inventory,desired);
        if(slot<0)return false;
        var preview=inventory.extractItem(slot,1,true);
        var tagged=preview.copy();
        if(tagged.is(Items.MILK_BUCKET))ItemMetadata.update(tagged, tag -> tag.put(RECEIPT, receipt(level, source)));
        if(!IndustrialWork.insert(station,tagged,false))return false;
        var actual=inventory.extractItem(slot,1,false);
        if(!ItemStack.matches(actual,preview)||!CommercialWork.stillWorker(level,station,worker)
                ||!validSource(level,source)||!IndustrialWork.insert(station,tagged,true)) {
            restoreExtracted(worker,inventory,slot,actual);
            return false;
        }
        DiscardLids.afterApproval(level,level.getBlockEntity(source.pos),worker);
        var totals=quota(level,worker,station.profession);
        var key=BuiltInRegistries.ITEM.getKey(actual.getItem()).toString();
        totals.putInt(key,totals.getIntOr(key, 0)+1);
        if(actual.is(Items.MILK_BUCKET)){
            station.commerce.put(LAST_MILK_SOURCE,ItemMetadata.copy(tagged).getCompoundOrEmpty(RECEIPT).copy());
            station.setChanged();
        }
        return true;
    }

    private static boolean takeGrillMeat(ServerLevel level,EmploymentData.Station station,Villager worker,
                                         Source source,IItemHandler inventory) {
        if(inventory==null)return false;
        var quota=grillMeatQuota(level,worker);
        int limit=grillMeatLimit(CommercialWork.level(level,station));
        boolean tookMeat=false;
        for(int slot=0;slot<inventory.getSlots()&&quota.getIntOr("meat", 0)<limit;slot++){
            int remaining=limit-quota.getIntOr("meat", 0);
            var wanted=inventory.extractItem(slot,remaining,true).copy();
            if(wanted.isEmpty()||meatPlan(level,wanted)==null)continue;
            wanted.setCount(Math.min(remaining,wanted.getCount()));
            while(!wanted.isEmpty()&&!IndustrialWork.insert(station,wanted,false))wanted.shrink(1);
            if(wanted.isEmpty())continue;
            var actual=inventory.extractItem(slot,wanted.getCount(),false);
            if(!ItemStack.matches(actual,wanted)||!CommercialWork.stillWorker(level,station,worker)
                    ||!validSource(level,source)||!IndustrialWork.insert(station,actual,true)){
                restoreExtracted(worker,inventory,slot,actual);
                break;
            }
            quota.putInt("meat",quota.getIntOr("meat", 0)+actual.getCount());
            tookMeat=true;
        }
        if(tookMeat)DiscardLids.afterApproval(level,level.getBlockEntity(source.pos),worker);
        return tookMeat;
    }

    private static CompoundTag receipt(ServerLevel level, Source source) {
        var tag=new CompoundTag();
        tag.putString("supplier",source.station.profession.id().toString());
        tag.store("station", net.minecraft.core.UUIDUtil.CODEC,source.station.id);
        tag.putString("dimension",level.dimension().identifier().toString());
        tag.putLong("pos",source.pos.asLong());
        tag.store("container", net.minecraft.core.UUIDUtil.CODEC,DiscardBinding.bindingIdentity(source.station));
        return tag;
    }

    private static boolean emptyBucket(EmploymentData.Station station) {
        var milk=station.getItem(INPUT+2);
        var tag=ItemMetadata.copy(milk);
        if(tag==null||!br.com.kraftcity.persistence.NbtTypes.contains(tag, RECEIPT, Tag.TAG_COMPOUND))return IndustrialWork.insert(station,new ItemStack(Items.BUCKET),true);
        var pending=station.commerce.getListOrEmpty(RETURNS);
        if(pending.size()>=MAX_PENDING_RETURNS)return false;
        pending.add(tag.getCompoundOrEmpty(RECEIPT).copy());
        station.commerce.put(RETURNS,pending);
        station.setChanged();
        return true;
    }

    private static boolean returnBuckets(ServerLevel level,EmploymentData.Station station,Villager worker) {
        if(level.getGameTime()<nextBucketReturn.getOrDefault(worker,0L))return false;
        var pending=station.commerce.getListOrEmpty(RETURNS);
        int firstBucket=IndustrialWork.find(station,stack->stack.is(Items.BUCKET),0,station.getContainerSize());
        if(pending.isEmpty()&&firstBucket<0){
            legacyBucketRoutes.remove(worker);
            return false;
        }
        var tried=new HashSet<CompoundTag>();
        for (int i=0;i<pending.size();i++) {
            var item=pending.getCompoundOrEmpty(i);
            if(!tried.add(item))continue;
            var source=bucketSource(level,station,item);
            if(source==null)continue;
            int matching=0;
            for(var receipt:pending)if(receipt.equals(item))matching++;
            var group=new ItemStack(Items.BUCKET,Math.min(matching,Items.BUCKET.getDefaultInstance().getMaxStackSize()));
            int deposited=sendBuckets(level,station,worker,source,group);
            if(deposited<0)continue;
            for(int index=pending.size()-1;index>=0&&deposited>0;index--){
                if(pending.get(index).equals(item)){pending.remove(index);deposited--;}
            }
            station.setChanged();
            return true;
        }
        if(firstBucket>=0&&returnInventoryBuckets(level,station,worker,firstBucket))return true;
        nextBucketReturn.put(worker,level.getGameTime()+40);
        return false;
    }

    private static Source bucketSource(ServerLevel level,EmploymentData.Station station,CompoundTag receipt) {
        if(!level.dimension().identifier().toString().equals(receipt.getStringOr("dimension", ""))
                ||!receipt.read("station", net.minecraft.core.UUIDUtil.CODEC).isPresent()||!receipt.read("container", net.minecraft.core.UUIDUtil.CODEC).isPresent())return null;
        var post=EmploymentData.get(level).station(receipt.read("station", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        var pos=BlockPos.of(receipt.getLongOr("pos", 0L));
        // A recorded return can still reach its original container from before the supply cap changed.
        if(post==null||post.profession==null
                ||station.pos.distSqr(pos)>(double)LEGACY_BUCKET_RETURN_DISTANCE*LEGACY_BUCKET_RETURN_DISTANCE
                ||!receipt.read("container", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(DiscardBinding.bindingIdentity(post)))return null;
        if(receipt.contains("supplier")&&!receipt.getStringOr("supplier", "").equals(post.profession.id().toString()))return null;
        var source=new Source(post,pos);
        return validSource(level,source)?source:null;
    }

    private static boolean returnInventoryBuckets(ServerLevel level,EmploymentData.Station station,Villager worker,int first) {
        List<Source> legacySources=null;
        var continuing=legacyBucketRoutes.remove(worker);
        for(int slot=first;slot<station.getContainerSize();slot++){
            var stored=station.getItem(slot);
            if(!stored.is(Items.BUCKET))continue;
            var offered=stored.copy();
            var tag=ItemMetadata.copy(offered);
            int deposited=-1;
            if(tag!=null&&br.com.kraftcity.persistence.NbtTypes.contains(tag, RECEIPT, Tag.TAG_COMPOUND)){
                var source=bucketSource(level,station,tag.getCompoundOrEmpty(RECEIPT));
                if(source==null)continue;
                ItemMetadata.update(offered, data -> data.remove(RECEIPT));
                deposited=sendBuckets(level,station,worker,source,offered);
            }else{
                if(legacySources==null){
                    legacySources=sources(level,station,profession->profession==Profession.BREEDER);
                    var known=bucketSource(level,station,station.commerce.getCompoundOrEmpty(LAST_MILK_SOURCE));
                    if(known!=null){legacySources.remove(known);legacySources.add(0,known);}
                    // A nearer chest that already failed this trip must not take over its detour every tick.
                    if(continuing!=null&&legacySources.remove(continuing))legacySources.add(0,continuing);
                }
                for(var source:legacySources){
                    deposited=sendBuckets(level,station,worker,source,offered);
                    if(deposited<0)continue;
                    if(deposited==0)legacyBucketRoutes.put(worker,source);
                    break;
                }
            }
            if(deposited<0)continue;
            if(deposited>0)station.removeItem(slot,deposited);
            return true;
        }
        return false;
    }

    private static int sendBuckets(ServerLevel level,EmploymentData.Station station,Villager worker,Source source,ItemStack offered) {
        var pos=source.pos;
        var identity=DiscardBinding.bindingIdentity(source.station);
        var single=offered.copy();
        single.setCount(1);
        Predicate<IItemHandler> accepts=inv->inv!=null
                &&net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(inv,single.copy(),true).isEmpty();
        if(java.util.Arrays.stream(Direction.values()).noneMatch(side->accepts.test(inventory(level,worker,source,side))))return -1;
        int travel=visit(level,worker,pos,()->FarmerLogistics.approachSupply(level,worker,pos,accepts,
                side->inventory(level,worker,source,side)));
        if(travel==0){
            CommercialWork.state(station,"Devolvendo baldes ao fornecedor.");
            return 0;
        }
        if(travel<0||!mayOpen(level,station,worker,pos,"commercial_bucket_return")||!validSource(level,source)
                ||!identity.equals(DiscardBinding.bindingIdentity(source.station)))return -1;
        var inventory=inventory(level,worker,source,DiscardChests.interactionSide(pos,worker));
        if(!accepts.test(inventory))return -1;
        int count=offered.getCount();
        var remainder=net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(inventory,offered,false);
        int deposited=count-remainder.getCount();
        if(deposited<=0)return -1;
        DiscardLids.afterApproval(level,level.getBlockEntity(pos),worker);
        CommercialWork.state(station,"Baldes devolvidos ao fornecedor.");
        return deposited;
    }

    static boolean deliver(ServerLevel level,EmploymentData.Station station,Villager worker,boolean returnToPost) {
        var pos=DiscardBinding.boundPosition(level,station);
        if(pos==null) {
            if(returnToPost)BakerWork.atPost(level,station,worker);
            CommercialWork.state(station,"Vincule o baú de descarte.");
            return false;
        }
        var offered=new int[EmploymentData.COMMERCIAL_SLOTS];
        offered[OUTPUT]=station.getItem(OUTPUT).getCount();
        int travel=visit(level,worker,pos,()->FarmerLogistics.approachBakeryDiscard(level,worker,station,pos,offered));
        if(travel<0) {
            if(returnToPost)BakerWork.atPost(level,station,worker);
            CommercialWork.state(station,"Aguardando acesso ou espaço no baú de descarte.");
            return false;
        }
        if(travel==0)return true;
        DiscardChests.deposit(level,station,worker,pos,offered,"commercial_deposit");
        if(station.getItem(OUTPUT).isEmpty()) {
            station.commerce.putBoolean("specialty_return",true);
            station.setChanged();
        }
        return false;
    }

    private static int visit(ServerLevel level,Villager worker,BlockPos pos,java.util.function.IntSupplier route) {
        IndustrialIdle.interrupt(worker);
        WorkplaceVisits.allowSupplyVisit(worker);
        return BakerWork.withLongPathSearch(worker,()->BakerWork.approachTarget(level,worker,pos,route));
    }

    private static boolean allowed(ServerLevel level,EmploymentData.Station station,Villager worker,BlockPos pos,String action) {
        return IndustrialWork.allowed(level,station,worker,pos,null,action)&&CommercialWork.stillWorker(level,station,worker)
                &&IndustrialWork.day(level)&&CommercialWork.ownsNavigation(worker);
    }

    public static boolean supplyFromProfession(ServerLevel level, EmploymentData.Station station, Villager worker,
                                        Profession supplier, Predicate<ItemStack> desired, int requested) {
        return supplyFromProfessions(level,station,worker,Set.of(supplier),desired,requested,"butcher_supply");
    }

    public static boolean supplyFromProfessions(ServerLevel level, EmploymentData.Station station, Villager worker,
            Set<Profession> suppliers, Predicate<ItemStack> desired, int requested, String action) {
        return collectIndustrialSupply(level,station,worker,desired,requested,action,
            (stack,commit)->IndustrialWork.insert(station,stack,commit), true);
    }

    public static boolean collectIndustrialSupply(ServerLevel level, EmploymentData.Station station, Villager worker,
            Predicate<ItemStack> desired, int requested, String action, BiPredicate<ItemStack,Boolean> receive) {
        return collectIndustrialSupply(level,station,worker,desired,requested,action,receive,false);
    }

    private static boolean collectIndustrialSupply(ServerLevel level, EmploymentData.Station station, Villager worker,
            Predicate<ItemStack> desired, int requested, String action, BiPredicate<ItemStack,Boolean> receive,
            boolean returnsToJob) {
        var retry=industrialRetry.computeIfAbsent(worker,key->new java.util.HashMap<>());
        long now=level.getGameTime();
        if(requested<=0||now<retry.getOrDefault(action,0L))return false;
        Predicate<ItemStack> available=stack->!stack.isEmpty()&&desired.test(stack)&&receive.test(stack,false);
        for (var source : sources(level,station,profession->true)) {
            if (!hasContents(level, worker, source, available)) continue;
            int travel = visit(level, worker, source.pos, () -> FarmerLogistics.approachSupply(level, worker, source.pos,
                    handler -> first(handler, available) >= 0, side -> inventory(level, worker, source, side)));
            if (travel == 0) return true;
            if (travel < 0 || !mayOpen(level, station, worker, source.pos, action) || !validSource(level, source)
                    || !ProfessionalSupply.withinRange(station.pos,source.pos)) continue;
            var inv = inventory(level, worker, source, DiscardChests.interactionSide(source.pos, worker));
            if(inv==null)continue;
            int remaining=requested;
            for(int slot=0;slot<inv.getSlots()&&remaining>0;slot++){
                var expected=inv.extractItem(slot,remaining,true).copy();
                if(expected.isEmpty()||!desired.test(expected))continue;
                while(!expected.isEmpty()&&!receive.test(expected,false))expected.shrink(1);
                if(expected.isEmpty())continue;
                if(acceptExtracted(worker,inv,slot,expected,stack->receive.test(stack,true)))remaining-=expected.getCount();
            }
            if(remaining!=requested){
                DiscardLids.afterApproval(level,level.getBlockEntity(source.pos),worker);
                FarmerLogistics.stopRoute(worker);
                if(returnsToJob&&remaining==0)
                    br.com.kraftcity.industry.ProfessionalReturn.request(level,station,worker,action);
                return true;
            }
        }
        retry.put(action,now+40);
        return false;
    }

    public static boolean reclaimBreederBuckets(ServerLevel level,EmploymentData.Station station,Villager worker) {
        if(worker.isNoAi()||level.getGameTime()<nextBuckets.getOrDefault(worker,0L))return false;
        var pos=DiscardBinding.boundPosition(level,station);
        if(pos==null||!IndustrialWork.insert(station,new ItemStack(Items.BUCKET),false))return false;
        var source=new Source(station,pos);
        Predicate<ItemStack> buckets=stack->stack.is(Items.BUCKET);
        if(!hasContents(level,worker,source,buckets)){
            nextBuckets.put(worker,level.getGameTime()+40);
            return false;
        }
        int travel=visit(level,worker,pos,()->FarmerLogistics.approachSupply(level,worker,pos,
                inv->first(inv,buckets)>=0,side->inventory(level,worker,source,side)));
        if(travel==0)return true;
        nextBuckets.put(worker,level.getGameTime()+40);
        if(travel<0||!mayOpen(level,station,worker,pos,"breeder_bucket_collect")||!validSource(level,source))return false;
        var inv=inventory(level,worker,source,DiscardChests.interactionSide(pos,worker));
        int slot=first(inv,buckets);
        if(slot<0||!IndustrialWork.insert(station,new ItemStack(Items.BUCKET),false))return false;
        if(!acceptExtracted(worker,inv,slot,station,inv.extractItem(slot,1,true)))return false;
        DiscardLids.afterApproval(level,level.getBlockEntity(pos),worker);
        return true;
    }

    public static boolean acceptExtracted(Villager worker,IItemHandler inventory,int slot,
                                            EmploymentData.Station station,ItemStack expected) {
        return acceptExtracted(worker,inventory,slot,expected,stack->IndustrialWork.insert(station,stack,true));
    }

    private static boolean acceptExtracted(Villager worker,IItemHandler inventory,int slot,ItemStack expected,
                                           Predicate<ItemStack> receive) {
        var pulled=inventory.extractItem(slot,expected.getCount(),false);
        if(ItemStack.matches(pulled,expected)&&receive.test(pulled))return true;
        restoreExtracted(worker,inventory,slot,pulled);
        return false;
    }

    private static void restoreExtracted(Villager worker,IItemHandler inventory,int slot,ItemStack extracted) {
        if(!extracted.isEmpty()) {
            var remainder=inventory.insertItem(slot,extracted,false);
            if(!remainder.isEmpty())worker.spawnAtLocation((net.minecraft.server.level.ServerLevel)worker.level(),remainder);
        }
    }

    public static boolean mayOpen(ServerLevel level,EmploymentData.Station station,Villager worker,BlockPos pos,String action) {
        if(!DiscardLids.accessible(level,worker,pos))return false;
        var actor=IndustrialWork.actor(level,station,worker);
        if(!level.mayInteract(actor,pos)||!DiscardChests.canOpen(level,pos,actor))return false;
        boolean canInteract = BlockInteraction.canUseBlock(actor,InteractionHand.MAIN_HAND,pos,
                new BlockHitResult(Vec3.atCenterOf(pos),DiscardChests.interactionSide(pos,worker),pos,false));
        return canInteract
                &&DiscardLids.accessible(level,worker,pos)
                &&DiscardChests.canOpen(level,pos,actor)
                && (station.sector==Profession.Sector.INDUSTRIAL
                    ? worker.getUUID().equals(station.worker)&&Employment.valid(level,worker.getUUID())
                        &&IndustrialWork.day(level)&&IndustrialWork.allowed(level,station,worker,pos,null,action)
                    : station.profession==Profession.SOLDIER
                        ? soldierMaySupply(level,station,worker,pos,action)
                        : allowed(level,station,worker,pos,action));
    }

    private static boolean soldierMaySupply(ServerLevel level,EmploymentData.Station station,Villager worker,
            BlockPos pos,String action) {
        return action.startsWith("soldier_craft_sword_")&&worker.getUUID().equals(station.worker)
                &&Employment.valid(level,worker.getUUID())&&!Employment.fleeing(worker)&&!level.isThundering()
                &&br.com.kraftcity.military.Military.onDuty(level,station)
                &&IndustrialWork.allowed(level,station,worker,pos,null,action);
    }

    private SpecialtyWork() {}
}
