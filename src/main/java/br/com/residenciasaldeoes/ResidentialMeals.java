package br.com.residenciasaldeoes;

import br.com.kraftcity.commerce.CommercialRecipes;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.ResidentWorkplaceRoutes;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.industry.FarmerLogistics;
import br.com.kraftcity.logistics.DiscardBinding;
import br.com.kraftcity.logistics.DiscardChests;
import br.com.kraftcity.logistics.DiscardLids;
import br.com.kraftcity.logistics.ProfessionalSupply;
import br.com.kraftcity.military.Military;
import com.mojang.authlib.GameProfile;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.block.SharedPlateBlock;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.wrapper.InvWrapper;

public final class ResidentialMeals {
    private static final String DELIVERY = "kraftcity_residential_meal_delivery";
    private static final String EATING = "kraftcity_residential_meal_eating";
    private static final int SEARCH_INTERVAL = 80;
    private static final int TRIP_TIMEOUT = 2400;
    private static final int EAT_TICKS = 24;
    private static final int RESTORED_HUNGER = 16;
    private static final String READY_CARGO = "kraftcity_residential_meal_stock";
    private static final WeakHashMap<ResidenceData.Home, Long> NEXT_DELIVERY_SEARCH = new WeakHashMap<>();
    private static final WeakHashMap<Villager, Long> NEXT_COURIER = new WeakHashMap<>();
    private static final double WALK_SPEED = 0.5;
    private static final WeakHashMap<Villager, Long> NEXT_EAT_SEARCH = new WeakHashMap<>();
    private static final WeakHashMap<Villager, Walk> WALKS = new WeakHashMap<>();
    private record Walk(BlockPos target,BlockPos detour,double remaining,long lastProgress,int retries) {}

    private enum Meal {
        BREAD(Profession.BAKER, 10),
        ROAST(Profession.GRILL_COOK, 5),
        CAKE(Profession.CONFECTIONER, 1);

        final Profession supplier;
        final int ingredients;

        Meal(Profession supplier, int ingredients) {
            this.supplier = supplier;
            this.ingredients = ingredients;
        }

        BlockState state() {
            return switch (this) {
                case BREAD -> ResidenciasDosAldeoes.BREAD_PLATE.get().defaultBlockState();
                case ROAST -> ResidenciasDosAldeoes.ROAST_PLATE.get().defaultBlockState();
                case CAKE -> Blocks.CAKE.defaultBlockState();
            };
        }

        boolean accepts(ServerLevel level, ItemStack stack) {
            return switch (this) {
                case BREAD -> stack.is(Items.BREAD);
                case CAKE -> stack.is(Items.CAKE);
                case ROAST -> CommercialRecipes.product(supplier, stack)
                        && CommercialRecipes.plans(level, supplier).stream().anyMatch(plan -> stack.is(plan.output().getItem()));
            };
        }
    }

    private record Source(EmploymentData.Station station, BlockPos chest, Meal meal, int count) {}
    private record Target(BlockPos block, BlockPos feet) {}
    private record Order(Meal meal,Source source,Target table,BlockPos chestApproach) {}

    public static boolean ownsNavigation(Villager villager) {
        var tags = villager.getPersistentData();
        return tags.contains(EATING) || tags.contains(DELIVERY) && !tags.getCompound(DELIVERY).getBoolean("paused");
    }

    static boolean destination(Villager villager, BlockPos pos) {
        var walk=WALKS.get(villager);
        if(walk!=null&&pos.equals(walk.detour)&&ownsNavigation(villager))return true;
        var tags = villager.getPersistentData();
        for (String key : List.of(DELIVERY, EATING)) {
            var task = tags.getCompound(key);
            if (task.contains("feet") && task.getLong("feet") == pos.asLong()) return true;
        }
        return false;
    }

    static boolean tick(ServerLevel level, Villager resident) {
        var tags = resident.getPersistentData();
        var data = ResidenceData.get(level);
        var home = data.owner(resident.getUUID());
        boolean validHome = home != null && home.dimension.equals(level.dimension()) && level.hasChunkAt(home.pos)
                && level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity;
        if (!validHome || !safeToEat(level,resident)) {
            pause(resident);
            if(!validHome&&(home==null||home.dimension.equals(level.dimension())&&level.hasChunkAt(home.pos)))
                cancel(level,resident);
            return false;
        }

        if (!VillagerResidenceEvents.deliveringFragments(resident) && eat(level,data,home,resident)) {
            pauseDelivery(resident);
            return true;
        }
        if (tags.contains(DELIVERY)) {
            var job=tags.getCompound(DELIVERY);
            if (job.getLong("anchor")!=home.pos.asLong() || !resident.getUUID().equals(home.mealCourier)) {
                saveCargo(resident,job);
                finish(level,resident);
                return false;
            }
            if (!allowed(level,resident) || VillagerResidenceEvents.deliveringFragments(resident)) {
                pauseDelivery(resident);
                return false;
            }
            if (job.getBoolean("paused")) {
                job.remove("paused");
                job.putLong("started",level.getGameTime());
                FarmerLogistics.stopRoute(resident);
            }
            if (level.getGameTime()-job.getLong("started")>=TRIP_TIMEOUT) {
                defer(level,resident,job);
                return false;
            }
            return deliver(level,data,home,resident,job);
        }
        return allowed(level,resident)&&selectCourier(level,data,home,resident);
    }

    static boolean interruptForCriticalHunger(ServerLevel level,Villager resident) {
        if(!ResidentHunger.critical(level,resident)||!safeToEat(level,resident))return false;
        var data=ResidenceData.get(level);
        var home=data.owner(resident.getUUID());
        if(home==null||!home.dimension.equals(level.dimension())||!level.hasChunkAt(home.pos)
                ||!eat(level,data,home,resident))return false;
        VillagerResidenceEvents.interruptFragmentDelivery(level,resident);
        return true;
    }

    private static boolean hostileNearby(Villager resident) {
        var brain=resident.getBrain();
        return brain.hasMemoryValue(net.minecraft.world.entity.ai.memory.MemoryModuleType.IS_PANICKING)
                ||brain.getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.NEAREST_HOSTILE)
                    .filter(hostile->hostile.isAlive()&&resident.distanceToSqr(hostile)<100).isPresent();
    }

    private static boolean safeToEat(ServerLevel level,Villager resident) {
        return resident.isAlive()&&!resident.isNoAi()&&!resident.isSleeping()&&!resident.isTrading()
                &&!resident.isPassenger()&&!resident.isInWaterOrBubble()&&!resident.isInLava()&&!resident.isOnFire()
                &&!br.com.kraftcity.employment.Employment.fleeing(resident)&&!hostileNearby(resident)&&resident.getTarget()==null
                &&(!Military.isSoldier(resident)||safeMilitaryMeal(level,resident));
    }

    private static boolean safeMilitaryMeal(ServerLevel level,Villager resident) {
        var station=EmploymentData.get(level).assigned(resident.getUUID());
        return Military.military(station)&&!station.military.hasUUID("target")&&!station.military.getBoolean("guard_order");
    }

    private static boolean allowed(ServerLevel level,Villager resident) {
        return safeToEat(level,resident)&&VillagerResidenceEvents.civilianWorkHours(level.getDayTime())
                &&!level.isThundering()&&VillagerResidenceEvents.eligibleCourier(level,resident);
    }

    private static boolean selectCourier(ServerLevel level,ResidenceData data,ResidenceData.Home home,Villager resident) {
        long now=level.getGameTime();
        if(home.mealCourier!=null){
            var current=level.getEntity(home.mealCourier);
            if(current instanceof Villager active&&active.getPersistentData().contains(DELIVERY))return false;
            home.mealCourier=null;
            data.setDirty();
        }
        if(resident.isBaby()||now<NEXT_DELIVERY_SEARCH.getOrDefault(home,0L))return false;
        NEXT_DELIVERY_SEARCH.put(home,now+SEARCH_INTERVAL);
        // Fragment transfer retains its owner until the current trip finishes.
        if(home.residents.stream().map(level::getEntity).anyMatch(entity ->
                entity instanceof Villager worker&&VillagerResidenceEvents.deliveringFragments(worker)))return false;
        var candidates=home.residents.stream().map(level::getEntity).filter(Villager.class::isInstance)
                .map(Villager.class::cast).filter(candidate->!candidate.isBaby()&&!ownsNavigation(candidate)
                        &&now>=NEXT_COURIER.getOrDefault(candidate,0L)&&allowed(level,candidate))
                .sorted(Comparator.comparingInt(candidate->EmploymentData.get(level).assigned(candidate.getUUID())==null?0:1))
                .toList();
        updateTables(level,data,home);
        for(var candidate:candidates){
            var order=plan(level,home,candidate);
            if(order==null)continue;
            var job=new CompoundTag();
            job.putLong("anchor",home.pos.asLong());
            job.putString("meal",order.meal.name());
            job.putLong("table",order.table.block.asLong());
            job.putLong("started",now);
            var stock=candidate.getPersistentData().getCompound(READY_CARGO);
            if(stock.contains(order.meal.name())){
                job.put("cargo",stock.getList(order.meal.name(),Tag.TAG_COMPOUND).copy());
                stock.remove(order.meal.name());
            }
            if(order.source!=null)setSource(job,order.source,order.chestApproach);
            candidate.getPersistentData().put(DELIVERY,job);
            home.mealCourier=candidate.getUUID();
            data.setDirty();
            FarmerLogistics.stopRoute(candidate);
            return candidate==resident;
        }
        return false;
    }

    private static void setSource(CompoundTag job, Source source, BlockPos approach) {
        job.putUUID("source", source.station.id);
        job.putLong("chest", source.chest.asLong());
        job.putLong("feet", approach.asLong());
    }

    private static Order plan(ServerLevel level,ResidenceData.Home home,Villager resident) {
        var suppliers=new EnumMap<Meal,List<Source>>(Meal.class);
        for(var pos:tablePositions(home)){
            var meal=assigned(home,pos);
            if(meal==null||!supports(level,home,pos,meal.state())||!militaryAllowed(level,resident,pos))continue;
            var feet=VillagerResidenceEvents.findApproach(level,pos,resident,home::contains);
            if(feet==null)continue;
            var target=new Target(pos,feet);
            int total=count(resident.getPersistentData().getCompound(READY_CARGO).getList(meal.name(),Tag.TAG_COMPOUND));
            if(total>=meal.ingredients)return new Order(meal,null,target,null);
            Source first=null;
            BlockPos approach=null;
            for(var source:suppliers.computeIfAbsent(meal,type->sources(level,home,resident,type))){
                var route=VillagerResidenceEvents.findApproach(level,source.chest,resident);
                if(route==null)continue;
                if(first==null){first=source;approach=route;}
                total+=source.count;
                if(total>=meal.ingredients)return new Order(meal,first,target,approach);
            }
        }
        return null;
    }

    private static List<Source> sources(ServerLevel level, ResidenceData.Home home, Villager resident, Meal only) {
        var sources = new ArrayList<Source>();
        for (var station : EmploymentData.get(level).stations()) {
            if (!station.at(level, station.pos) || !level.hasChunkAt(station.pos)) continue;
            for (var meal : Meal.values()) {
                if ((only != null && meal != only) || meal.supplier != station.profession) continue;
                var pos = DiscardBinding.boundPosition(level, station);
                if (pos == null || !ProfessionalSupply.withinRange(home.pos, pos)
                        || !militaryAllowed(level, resident, pos) || !validSource(level, station, pos)) continue;
                int count = 0;
                for (var side : Direction.values()) {
                    count = Math.max(count, available(level, inventory(level, resident, station, pos, side), meal));
                }
                if (count > 0) sources.add(new Source(station, pos, meal, count));
            }
        }
        sources.sort(Comparator.comparingDouble((Source source) -> source.chest.distSqr(home.pos))
                .thenComparing(Source::chest).thenComparing(source -> source.station.id));
        var distinct = new ArrayList<Source>();
        for (var source : sources) {
            if (distinct.stream().noneMatch(earlier -> earlier.meal == source.meal
                    && DiscardChests.sameFreightInventory(level, source.station, earlier.chest, source.chest))) {
                distinct.add(source);
            }
        }
        return distinct;
    }

    private static boolean validSource(ServerLevel level, EmploymentData.Station station, BlockPos pos) {
        return station != null && station.at(level, station.pos) && level.hasChunkAt(station.pos) && level.hasChunkAt(pos)
                && level.getBlockEntity(station.pos) instanceof WorkBlockEntity post && station.id.equals(post.identity())
                && pos.equals(DiscardBinding.boundPosition(level, station));
    }

    private static IItemHandler inventory(ServerLevel level, Villager resident, EmploymentData.Station station,
                                          BlockPos pos, Direction side) {
        var local = DiscardChests.at(level, pos);
        if (local != null) return new InvWrapper(local);
        var tile = DiscardChests.capability(level, pos);
        return tile == null ? null : DiscardChests.supplyHandler(level, tile, resident, station, side);
    }

    private static int available(ServerLevel level, IItemHandler inventory, Meal meal) {
        if (inventory == null) return 0;
        int count = 0;
        for (int slot = 0; slot < inventory.getSlots() && count < meal.ingredients; slot++) {
            var stack = inventory.extractItem(slot, meal.ingredients - count, true);
            if (meal.accepts(level, stack)) count += stack.getCount();
        }
        return count;
    }

    private static boolean deliver(ServerLevel level, ResidenceData data, ResidenceData.Home home,
                                   Villager resident, CompoundTag job) {
        var meal=Meal.valueOf(job.getString("meal"));
        var table=BlockPos.of(job.getLong("table"));
        if(assigned(home,table)!=meal||!validTable(level,home,table,meal.state())){
            defer(level,resident,job);
            return false;
        }
        if (cargoCount(job) >= meal.ingredients) {
            if (!job.getBoolean("returning")) {
                job.putBoolean("returning", true);
                FarmerLogistics.stopRoute(resident);
            }
            return place(level, data, home, resident, job, meal);
        }

        var pos = BlockPos.of(job.getLong("chest"));
        var source = EmploymentData.get(level).station(job.getUUID("source"));
        if (validSource(level, source, pos) && source.profession == meal.supplier && ProfessionalSupply.withinRange(home.pos, pos)) {
            if (DiscardLids.accessible(level, resident, pos)) {
                var handler = inventory(level, resident, source, pos, DiscardChests.interactionSide(pos, resident));
                if (available(level, handler, meal) > 0 && approvesChest(level, resident, pos)) {
                    if (!validSource(level, source, pos)) {
                        defer(level,resident,job);
                        return false;
                    }
                    DiscardLids.afterApproval(level, level.getBlockEntity(pos), resident);
                    handler = inventory(level, resident, source, pos, DiscardChests.interactionSide(pos, resident));
                    extract(level, resident, handler, meal, job);
                    if (cargoCount(job) >= meal.ingredients) return true;
                }
            } else {
                int travel = walk(level, resident, BlockPos.of(job.getLong("feet")));
                if (travel == 0) return true;
            }
        }
        int missing = meal.ingredients - cargoCount(job);
        var options = new ArrayList<Order>();
        int total = 0;
        for (var candidate : sources(level, home, resident, meal)) {
            if (candidate.chest.equals(pos)) continue;
            var approach = VillagerResidenceEvents.findApproach(level, candidate.chest, resident);
            if (approach == null) continue;
            options.add(new Order(meal,candidate,null,approach));
            total += candidate.count;
        }
        if (total >= missing && !options.isEmpty()) {
            var next = options.get(0);
            setSource(job, next.source, next.chestApproach);
            FarmerLogistics.stopRoute(resident);
            return true;
        }
        defer(level,resident,job);
        return false;
    }

    private static boolean approvesChest(ServerLevel level, Villager resident, BlockPos pos) {
        var actor = FakePlayerFactory.get(level, new GameProfile(resident.getUUID(), "KraftCityCourier"));
        actor.setPos(resident.position());
        if (!level.mayInteract(actor, pos) || !DiscardChests.canOpen(level, pos, actor)) return false;
        var side = DiscardChests.interactionSide(pos, resident);
        var event = ForgeHooks.onRightClickBlock(actor, InteractionHand.MAIN_HAND, pos,
                new BlockHitResult(Vec3.atCenterOf(pos), side, pos, false));
        return !event.isCanceled() && event.getUseBlock() != Event.Result.DENY
                && DiscardLids.accessible(level, resident, pos) && DiscardChests.canOpen(level, pos, actor);
    }

    private static void extract(ServerLevel level, Villager resident, IItemHandler source, Meal meal, CompoundTag job) {
        if (source == null) return;
        var cargo = job.getList("cargo", Tag.TAG_COMPOUND);
        int missing = meal.ingredients - cargoCount(job);
        for (int slot = 0; slot < source.getSlots() && missing > 0; slot++) {
            var expected = source.extractItem(slot, missing, true).copy();
            if (!meal.accepts(level, expected)) continue;
            var actual = source.extractItem(slot, expected.getCount(), false);
            if (!ItemStack.matches(actual, expected)) {
                if (!actual.isEmpty()) {
                    var remainder = source.insertItem(slot, actual, false);
                    if (!remainder.isEmpty()) resident.spawnAtLocation(remainder);
                }
                continue;
            }
            cargo.add(actual.save(new CompoundTag()));
            missing -= actual.getCount();
        }
        job.put("cargo", cargo);
    }

    private static int cargoCount(CompoundTag job) {
        return count(job.getList("cargo",Tag.TAG_COMPOUND));
    }

    private static int count(ListTag cargo) {
        int total=0;
        for(var entry:cargo)total+=ItemStack.of((CompoundTag)entry).getCount();
        return total;
    }

    private static void saveCargo(Villager resident,CompoundTag job) {
        var cargo=job.getList("cargo",Tag.TAG_COMPOUND);
        if(cargo.isEmpty())return;
        var tags=resident.getPersistentData();
        var stock=tags.getCompound(READY_CARGO);
        var meal=job.getString("meal");
        var held=stock.getList(meal,Tag.TAG_COMPOUND);
        held.addAll(cargo.copy());
        stock.put(meal,held);
        tags.put(READY_CARGO,stock);
        job.remove("cargo");
    }

    private static void defer(ServerLevel level,Villager resident,CompoundTag job) {
        saveCargo(resident,job);
        NEXT_COURIER.put(resident,level.getGameTime()+SEARCH_INTERVAL);
        finish(level,resident);
    }

    private static boolean place(ServerLevel level, ResidenceData data, ResidenceData.Home home,
                                 Villager resident, CompoundTag job, Meal meal) {
        var pos=BlockPos.of(job.getLong("table"));
        if(assigned(home,pos)!=meal||!supports(level,home,pos,meal.state())){
            defer(level,resident,job);
            return false;
        }
        if(!job.contains("placement_feet")){
            var feet=VillagerResidenceEvents.findApproach(level,pos,resident,home::contains);
            if(feet==null){defer(level,resident,job);return false;}
            job.putLong("placement_feet",feet.asLong());
            job.putLong("feet",feet.asLong());
        }
        var feet=BlockPos.of(job.getLong("placement_feet"));
        if(!nearVisible(level,resident,pos)){
            if(walk(level,resident,feet)==0)return true;
            defer(level,resident,job);
            return false;
        }
        var actor = FakePlayerFactory.get(level, new GameProfile(resident.getUUID(), "KraftCityCourier"));
        actor.setPos(resident.position());
        var snapshot = net.minecraftforge.common.util.BlockSnapshot.create(level.dimension(), level, pos);
        if (!level.mayInteract(actor, pos)
                || net.minecraftforge.event.ForgeEventFactory.onBlockPlace(actor, snapshot, Direction.UP)
                || !supports(level, home, pos, meal.state())
                || !level.setBlock(pos, meal.state(), Block.UPDATE_ALL)) {
            defer(level,resident,job);
            return false;
        }
        resident.swing(InteractionHand.MAIN_HAND);
        level.gameEvent(resident, GameEvent.BLOCK_PLACE, pos);
        finish(level, resident);
        return true;
    }

    private static List<BlockPos> tablePositions(ResidenceData.Home home) {
        int radius=home.size/2;
        var positions=new ArrayList<BlockPos>();
        for(int y=1;y<=home.size;y++)for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++)
            positions.add(home.pos.offset(x,y,z));
        return positions;
    }

    private static Meal assigned(ResidenceData.Home home,BlockPos pos) {
        var index=home.mealTables.getInt(Long.toString(pos.asLong()))-1;
        return index>=0&&index<Meal.values().length?Meal.values()[index]:null;
    }

    private static void updateTables(ServerLevel level,ResidenceData data,ResidenceData.Home home) {
        var existing=new java.util.HashSet<String>();
        int next=home.mealTables.getInt("next");
        boolean changed=false;
        for(var pos:tablePositions(home)){
            String key=Long.toString(pos.asLong());
            if(!level.hasChunkAt(pos)){existing.add(key);continue;}
            var slab=level.getBlockState(pos.below());
            var above=level.getBlockState(pos);
            if(!(slab.getBlock() instanceof SlabBlock)&&!br.com.residenciasaldeoes.block.StumpBlock.isTable(slab)
                    ||!slab.isFaceSturdy(level,pos.below(),Direction.UP))continue;
            existing.add(key);
            if(assigned(home,pos)==null){
                if(!above.isAir()&&!edible(above))continue;
                home.mealTables.putInt(key,next+1);
                next=(next+1)%Meal.values().length;
                changed=true;
            }
        }
        for(var key:List.copyOf(home.mealTables.getAllKeys())){
            if(!key.equals("next")&&!existing.contains(key)){
                home.mealTables.remove(key);
                changed=true;
            }
        }
        if(changed){
            home.mealTables.putInt("next",next);
            data.setDirty();
        }
    }

    private static boolean supports(ServerLevel level, ResidenceData.Home home, BlockPos pos, BlockState state) {
        return validTable(level,home,pos,state)
                &&level.getEntities(null,state.getShape(level,pos).bounds().move(pos)).isEmpty();
    }

    private static boolean validTable(ServerLevel level,ResidenceData.Home home,BlockPos pos,BlockState state){
        return home.contains(pos) && level.hasChunkAt(pos) && level.isEmptyBlock(pos)
                && (level.getBlockState(pos.below()).getBlock() instanceof SlabBlock
                    ||br.com.residenciasaldeoes.block.StumpBlock.isTable(level.getBlockState(pos.below())))
                && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                && state.canSurvive(level, pos);
    }

    private static Target nearestFood(ServerLevel level, ResidenceData.Home home, Villager resident) {
        var food = new ArrayList<BlockPos>();
        int radius = home.size / 2;
        for (var pos : BlockPos.betweenClosed(home.pos.offset(-radius, 1, -radius), home.pos.offset(radius, home.size, radius))) {
            if (level.hasChunkAt(pos) && edible(level.getBlockState(pos))) food.add(pos.immutable());
        }
        food.sort(Comparator.<BlockPos>comparingDouble(pos -> pos.distToCenterSqr(resident.position())).thenComparing(Comparator.naturalOrder()));
        for (var pos : food) {
            if (!militaryAllowed(level, resident, pos)) continue;
            if (home.contains(resident.blockPosition()) && nearVisible(level, resident, pos)) return new Target(pos, resident.blockPosition());
            var feet = VillagerResidenceEvents.findApproach(level, pos, resident, home::contains);
            if (feet != null) return new Target(pos, feet);
        }
        return null;
    }

    private static boolean eat(ServerLevel level, ResidenceData data, ResidenceData.Home home, Villager resident) {
        var tags = resident.getPersistentData();
        var task = tags.getCompound(EATING);
        int hunger=data.residentHunger(resident.getUUID());
        if(tags.contains(EATING)?hunger>=RESTORED_HUNGER:hunger>ResidentHunger.MEAL_THRESHOLD){
            stopEating(resident);
            return false;
        }
        if (!tags.contains(EATING)) {
            long now = level.getGameTime();
            if (now < NEXT_EAT_SEARCH.getOrDefault(resident, 0L)) return false;
            NEXT_EAT_SEARCH.put(resident, now + SEARCH_INTERVAL);
            var target = nearestFood(level, home, resident);
            if (target == null) return false;
            task.putLong("block", target.block.asLong());
            task.putLong("feet", target.feet.asLong());
            task.putLong("started", now);
            tags.put(EATING, task);
            FarmerLogistics.stopRoute(resident);
        }
        var pos = BlockPos.of(task.getLong("block"));
        if (!home.contains(pos) || !level.hasChunkAt(pos) || !edible(level.getBlockState(pos))
                || level.getGameTime() - task.getLong("started") > TRIP_TIMEOUT) {
            stopEating(resident);
            return false;
        }
        if (!home.contains(resident.blockPosition()) || !nearVisible(level, resident, pos)) {
            task.remove("bite_at");
            if (walk(level, resident, BlockPos.of(task.getLong("feet"))) == 0) return true;
            stopEating(resident);
            return false;
        }
        lookAtMeal(resident, pos);
        long now = level.getGameTime();
        if (!task.contains("bite_at")) {
            FarmerLogistics.stopRoute(resident);
            resident.swing(InteractionHand.MAIN_HAND);
            task.putLong("bite_at", now + EAT_TICKS);
        } else if (now >= task.getLong("bite_at")) {
            var state = level.getBlockState(pos);
            if (takePortion(level, pos, state)) {
                ResidentHunger.feed(data, resident);

                level.gameEvent(resident, GameEvent.EAT, pos);
                level.playSound(null, pos, SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, 0.8F, 1.0F);
                var crumb = state.is(Blocks.CAKE) ? Items.CAKE : state.is(ResidenciasDosAldeoes.ROAST_PLATE.get())
                        ? Items.COOKED_BEEF : Items.BREAD;
                level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(crumb)),
                        resident.getX(), resident.getEyeY() - .25, resident.getZ(), 6, .13, .08, .13, .02);
            }
            task.remove("bite_at");
            if(data.residentHunger(resident.getUUID())>=RESTORED_HUNGER||!edible(level.getBlockState(pos))){
                stopEating(resident);
            }
        }
        return true;
    }

    private static boolean edible(BlockState state) {
        return state.is(Blocks.CAKE) || state.getBlock() instanceof SharedPlateBlock;
    }

    static boolean takePortion(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof SharedPlateBlock) return SharedPlateBlock.takePortion(level, pos);
        if (!state.is(Blocks.CAKE) || !state.equals(level.getBlockState(pos))) return false;
        int bites = state.getValue(CakeBlock.BITES);
        if (bites == CakeBlock.MAX_BITES) return level.removeBlock(pos, false);
        return level.setBlock(pos, state.setValue(CakeBlock.BITES, bites + 1), Block.UPDATE_ALL);
    }

    private static boolean nearVisible(ServerLevel level, Villager resident, BlockPos pos) {
        return resident.distanceToSqr(Vec3.atCenterOf(pos)) <= 4 && DiscardLids.accessible(level, resident, pos);
    }

    private static void lookAtMeal(Villager villager, BlockPos pos) {
        var point = Vec3.atCenterOf(pos);
        villager.getLookControl().setLookAt(point.x, point.y, point.z);
    }

    private static boolean militaryAllowed(ServerLevel level, Villager resident, BlockPos pos) {
        var station = EmploymentData.get(level).assigned(resident.getUUID());
        return !Military.military(station) || Military.areaBounds(station.pos).contains(Vec3.atCenterOf(pos));
    }

    private static int walk(ServerLevel level,Villager resident,BlockPos feet) {
        if(!militaryAllowed(level,resident,feet))return -1;
        double remaining=resident.distanceToSqr(Vec3.atBottomCenterOf(feet));
        if(remaining<.35){
            WALKS.remove(resident);
            return 1;
        }
        var navigation=resident.getNavigation();
        long now=level.getGameTime();
        var walk=WALKS.get(resident);
        if(walk==null||!feet.equals(walk.target)){
            walk=new Walk(feet,null,remaining,now,0);
            WALKS.put(resident,walk);
        }
        if(walk.detour!=null){
            double detourDistance=resident.distanceToSqr(Vec3.atBottomCenterOf(walk.detour));
            if(detourDistance<.4||navigation.isDone()){
                navigation.stop();
                walk=new Walk(feet,null,remaining,now,walk.retries);
                WALKS.put(resident,walk);
            }else if(now-walk.lastProgress<65)return 0;
            else{
                navigation.stop();
                walk=new Walk(feet,null,remaining,now-45,walk.retries);
                WALKS.put(resident,walk);
            }
        }
        if(Math.sqrt(remaining)+.3<Math.sqrt(walk.remaining)){
            walk=new Walk(feet,null,remaining,now,0);
            WALKS.put(resident,walk);
        }
        if(now-walk.lastProgress>=45){
            navigation.stop();
            if(walk.retries>=3)return -1;
            var detour=sideStep(level,resident,feet,remaining,now,walk.retries+1);
            if(detour!=null)return 0;
            WALKS.put(resident,new Walk(feet,null,remaining,now,walk.retries+1));
        }
        if(navigation.isDone()||!feet.equals(navigation.getTargetPos())){
            var path=ResidentWorkplaceRoutes.planResidentialApproach(resident,feet);
            if(!startRoute(level,resident,path))return -1;
        }
        return 0;
    }

    private static BlockPos sideStep(ServerLevel level,Villager resident,BlockPos target,double remaining,long now,int retries){
        var from=resident.blockPosition();
        var forward=Direction.getNearest(target.getX()-from.getX(),0,target.getZ()-from.getZ());
        if(forward.getAxis().isVertical())return null;
        var left=forward.getClockWise();
        for(var direction:List.of(left,left.getOpposite(),forward.getOpposite())){
            var side=from.relative(direction,2);
            if(!militaryAllowed(level,resident,side)||!level.hasChunkAt(side)
                    ||!net.minecraft.world.level.block.Block.canSupportCenter(level,side.below(),Direction.UP))continue;
            var space=resident.getBoundingBox().move(Vec3.atBottomCenterOf(side).subtract(resident.position()));
            if(!level.noCollision(resident,space)||!level.getEntitiesOfClass(Villager.class,space,other->other!=resident).isEmpty())continue;
            WALKS.put(resident,new Walk(target,side,remaining,now,retries));
            var path=ResidentWorkplaceRoutes.planResidentialApproach(resident,side);
            if(path!=null&&path.canReach()&&startRoute(level,resident,path))return side;
        }
        return null;
    }

    private static boolean startRoute(ServerLevel level,Villager resident,net.minecraft.world.level.pathfinder.Path path){
        if(path==null||!path.canReach()&&path.getNodeCount()<=1)return false;
        for(int node=0;node<path.getNodeCount();node++)
            if(!militaryAllowed(level,resident,path.getNode(node).asBlockPos()))return false;
        ResidentWorkplaceRoutes.authorizeResidentialTransit(path);
        return resident.getNavigation().moveTo(path,WALK_SPEED);
    }

    private static void stopEating(Villager resident) {
        if(!resident.getPersistentData().contains(EATING))return;
        resident.getPersistentData().remove(EATING);
        WALKS.remove(resident);
        resident.getPersistentData().putBoolean("KCIndustrialReturnToPost",true);
        if(!br.com.kraftcity.employment.Employment.fleeing(resident))FarmerLogistics.stopRoute(resident);
    }

    private static void pauseDelivery(Villager resident) {
        var tags=resident.getPersistentData();
        if(tags.contains(DELIVERY)&&!tags.getCompound(DELIVERY).getBoolean("paused")){
            tags.getCompound(DELIVERY).putBoolean("paused",true);
            if(!tags.contains(EATING)&&!br.com.kraftcity.employment.Employment.fleeing(resident))
                FarmerLogistics.stopRoute(resident);
        }
    }

    public static void pause(Villager resident) {
        pauseDelivery(resident);
        stopEating(resident);
    }

    public static void cancel(ServerLevel level, Villager resident) {
        var job = resident.getPersistentData().getCompound(DELIVERY);
        saveCargo(resident,job);
        var tags=resident.getPersistentData();
        var stock=tags.getCompound(READY_CARGO);
        for(var meal:Meal.values())for(var entry:stock.getList(meal.name(),Tag.TAG_COMPOUND))
            resident.spawnAtLocation(ItemStack.of((CompoundTag)entry));
        tags.remove(READY_CARGO);
        stopEating(resident);
        finish(level, resident);
    }

    private static void finish(ServerLevel level, Villager resident) {
        var tags = resident.getPersistentData();
        if (!tags.contains(DELIVERY)) return;
        var job = tags.getCompound(DELIVERY);
        var data = ResidenceData.get(level);
        var home = data.home(level, BlockPos.of(job.getLong("anchor")));
        if (home != null && resident.getUUID().equals(home.mealCourier)) {
            home.mealCourier = null;
            data.setDirty();
        }
        tags.remove(DELIVERY);
        WALKS.remove(resident);
        FarmerLogistics.stopRoute(resident);
    }

    private ResidentialMeals() {}
}
