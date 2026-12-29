package br.com.residenciasaldeoes;

import br.com.kraftcity.compat.BlockInteraction;
import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.commerce.BakerWork;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.ResidentWorkplaceRoutes;
import br.com.kraftcity.employment.ResidentialLadderRoute;
import br.com.kraftcity.industry.FarmerLogistics;
import br.com.kraftcity.logistics.DiscardBinding;
import br.com.kraftcity.logistics.DiscardChests;
import br.com.kraftcity.logistics.DiscardLids;
import br.com.kraftcity.logistics.ProfessionalSupply;
import br.com.kraftcity.military.Military;
import br.com.kraftcity.military.MilitaryMount;
import com.google.common.base.Suppliers;
import com.mojang.authlib.GameProfile;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.block.IronPlateBlock;
import br.com.residenciasaldeoes.block.IronPlateBlock.Food;
import br.com.residenciasaldeoes.block.SharedPlateBlock;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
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
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

public final class ResidentialMeals {
    private static final String DELIVERY = "kraftcity_residential_meal_delivery";
    private static final String EATING = "kraftcity_residential_meal_eating";
    private static final int SEARCH_INTERVAL = 80;
    private static final int TRIP_TIMEOUT = 2400;
    private static final int CARGO_CAPACITY = 64;
    private static final int PLATE_RETRY = 1200;
    private static final String PLATE_RETRIES = "kraftcity_residential_meal_plate_retries";
    private static final int EAT_TICKS = 24;
    private static final String LAST_DUSK_MEAL = "kraftcity_last_dusk_meal";
    private static final String PARTIAL_MEAL_UNTIL = "kraftcity_partial_meal_until";
    private static final String READY_CARGO = "kraftcity_residential_meal_stock";
    private static final WeakHashMap<ResidenceData.Home, Long> NEXT_DELIVERY_SEARCH = new WeakHashMap<>();
    private static final WeakHashMap<ResidenceData.Home, Long> DELIVERY_SUNSET = new WeakHashMap<>();
    private static final WeakHashMap<ResidenceData.Home, UUID> UNREACHABLE_FIRST_COURIER = new WeakHashMap<>();
    private static final WeakHashMap<Villager, Long> NEXT_COURIER = new WeakHashMap<>();
    private static final Set<Villager> STARTED_DELIVERIES = Collections.newSetFromMap(new WeakHashMap<>());
    private static final WeakHashMap<Villager, Map<BlockPos, Long>> REFUSED_SUPPLIERS = new WeakHashMap<>();
    private static final double WALK_SPEED = 0.5;
    private static final WeakHashMap<Villager, Long> NEXT_EAT_SEARCH = new WeakHashMap<>();
    private static final WeakHashMap<Villager, BlockPos> PLATE_EXITS = new WeakHashMap<>();
    private static final WeakHashMap<Villager, Walk> WALKS = new WeakHashMap<>();
    private static final WeakHashMap<ServerLevel, SearchSlots> SUNSET_SEARCHES = new WeakHashMap<>();
    private static final class SearchSlots {
        long tick=Long.MIN_VALUE;
        int used;
    }
    private record Walk(BlockPos target,BlockPos detour,double remaining,long lastProgress,int retries,Path path,int node) {}

    private static final List<Food> MENU = List.of(Food.BREAD, Food.ROAST, Food.CAKE);
    private record Source(EmploymentData.Station station, BlockPos chest) {}
    private record Target(BlockPos block, BlockPos feet) {}
    private record Order(Food food, Source source, Target plate, BlockPos chestApproach, boolean singlePlate) {}

    public static boolean ownsNavigation(Villager villager) {
        var tags = villager.getPersistentData();
        return PLATE_EXITS.containsKey(villager) || tags.contains(EATING) || tags.contains(DELIVERY) && !tags.getCompoundOrEmpty(DELIVERY).getBooleanOr("paused", false);
    }

    private static boolean belowMealThreshold(ServerLevel level,Villager resident,int hunger) {
        return hunger<ResidentHunger.MEAL_THRESHOLD
            ||hunger==ResidentHunger.MEAL_THRESHOLD&&EmploymentData.get(level).assigned(resident.getUUID())==null;
    }

    public static boolean hasMealToApproach(ServerLevel level, Villager resident) {
        var data = ResidenceData.get(level);
        int hunger = data.residentHunger(resident.getUUID());
        if (hunger >= ResidentHunger.MAX || !belowMealThreshold(level,resident,hunger)
                && resident.getPersistentData().getLongOr(PARTIAL_MEAL_UNTIL, 0L) <= level.getGameTime()) return false;
        var home = data.owner(resident.getUUID());
        if (home == null || !home.dimension.equals(level.dimension()) || !level.hasChunkAt(home.pos)
                || !(level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity)) return false;
        for (var pos : home.cells()) {
            if (level.hasChunkAt(pos) && edible(level.getBlockState(pos))) return true;
        }
        return false;
    }

    public static List<BlockPos> platesForMountedMeal(ServerLevel level,Villager resident) {
        var home=ResidenceData.get(level).owner(resident.getUUID());
        if (home==null || !home.dimension.equals(level.dimension()) || !level.hasChunkAt(home.pos)
                || !(level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity)) return List.of();
        var plates=new ArrayList<BlockPos>();
        for (var pos:home.cells()) {
            if (level.hasChunkAt(pos) && edible(level.getBlockState(pos))) plates.add(pos.immutable());
        }
        plates.sort(Comparator.comparingDouble(pos -> pos.distToCenterSqr(resident.position())));
        return List.copyOf(plates);
    }

    public static boolean eatFromMount(ServerLevel level, Villager resident, BlockPos plate) {
        var data=ResidenceData.get(level);
        var home=data.owner(resident.getUUID());
        if (home==null || !(resident.getVehicle() instanceof net.minecraft.world.entity.animal.equine.Horse horse)
                || !home.contains(plate) || !level.hasChunkAt(plate) || !edible(level.getBlockState(plate))
                || horse.position().distanceToSqr(Vec3.atCenterOf(plate))>4 || !nearVisible(level,resident,plate)
                || !safeMilitaryMeal(level,resident)) return false;
        var tags=resident.getPersistentData();
        var meal=tags.getCompoundOrEmpty(EATING);
        var ticket=MealReservations.current(level,resident);
        if (ticket==null) ticket=MealReservations.request(level,resident,home.pos,meal);
        meal.putLong("anchor",home.pos.asLong());
        tags.put(EATING,meal);
        if (!plate.equals(ticket.plate)) {
            if (MealReservations.diner(level,plate)!=null || !MealReservations.hasPriority(level,ticket)
                    || MealReservations.positionTaken(level,resident,horse.blockPosition())) return true;
            setMealTarget(meal,ticket,new Target(plate,horse.blockPosition()));
        }
        eat(level,data,home,resident);
        return true;
    }

    static boolean destination(Villager villager, BlockPos pos) {
        var walk=WALKS.get(villager);
        if(walk!=null&&pos.equals(walk.detour)&&ownsNavigation(villager))return true;
        if(ownsNavigation(villager)&&ResidentialLadderRoute.approachingLanding(villager,pos))return true;
        var tags = villager.getPersistentData();
        for (String key : List.of(DELIVERY, EATING)) {
            var task = tags.getCompoundOrEmpty(key);
            if (task.contains("feet") && task.getLongOr("feet", 0L) == pos.asLong()) return true;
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

        var delivery=tags.getCompoundOrEmpty(DELIVERY);
        boolean placingCargo=delivery.getBooleanOr("returning", false)&&cargoCount(delivery)>0
                &&home.pos.asLong()==delivery.getLongOr("anchor", 0L)&&resident.getUUID().equals(home.mealCourier)
                &&allowed(level,resident)&&!VillagerResidenceEvents.deliveringFragments(resident)
                &&data.residentHunger(resident.getUUID())>=ResidentHunger.MEAL_THRESHOLD;
        if(placingCargo)stopEating(resident);
        else if (!VillagerResidenceEvents.deliveringFragments(resident) && eat(level,data,home,resident)) {
            pauseDelivery(resident);
            return true;
        }
        if (tags.contains(DELIVERY)) {
            var job=tags.getCompoundOrEmpty(DELIVERY);
            if (job.getLongOr("anchor", 0L)!=home.pos.asLong() || !resident.getUUID().equals(home.mealCourier)) {
                saveCargo(resident,job);
                finish(level,resident);
                return false;
            }
            if (!allowed(level,resident) || VillagerResidenceEvents.deliveringFragments(resident)) {
                pauseDelivery(resident);
                if(!job.contains("paused_at"))job.putLong("paused_at",level.getGameTime());
                return false;
            }
            // Routes are rebuilt after the entity loads, using the persisted destination and cargo.
            if (STARTED_DELIVERIES.add(resident) || job.getBooleanOr("paused", false)) {
                job.remove("paused");
                job.remove("paused_at");
                job.putLong("started",level.getGameTime());
                ResidentialLadderRoute.takeOverForDelivery(resident);
                FarmerLogistics.stopRoute(resident);
            }
            if (level.getGameTime()-job.getLongOr("started", 0L)>=TRIP_TIMEOUT) {
                if(job.getBooleanOr("returning", false))deferPlate(level,resident,job);
                else defer(level,resident,job);
                return false;
            }
            return deliver(level,home,resident,job);
        }
        return allowed(level,resident)&&selectCourier(level,data,home,resident);
    }

    static boolean prioritizeHunger(ServerLevel level,Villager resident,boolean employed) {
        var data=ResidenceData.get(level);
        if(!eating(resident)&&!ResidentHunger.critical(level,resident)
                &&(!employed||data.residentHunger(resident.getUUID())>=ResidentHunger.MEAL_THRESHOLD))return false;
        if(!safeToApproachMeal(resident))return false;
        var home=data.owner(resident.getUUID());
        if(home==null||!home.dimension.equals(level.dimension())||!level.hasChunkAt(home.pos)
                ||!(level.getBlockEntity(home.pos) instanceof ResidentialAnchorBlockEntity))return false;
        if(resident.isSleeping()){
            long now=level.getGameTime();
            if(now<NEXT_EAT_SEARCH.getOrDefault(resident,0L))return false;
            // Keep the bed claim. Look for food before waking a hungry resident.
            if(Military.isSoldier(resident)&&!safeMilitaryMeal(level,resident)||!hasMealToApproach(level,resident)){
                NEXT_EAT_SEARCH.put(resident,now+SEARCH_INTERVAL);
                return false;
            }
            resident.stopSleeping();
        }
        if(!eat(level,data,home,resident))return false;
        pauseDelivery(resident);
        return true;
    }

    private static boolean hostileNearby(Villager resident) {
        var brain=resident.getBrain();
        return brain.hasMemoryValue(net.minecraft.world.entity.ai.memory.MemoryModuleType.IS_PANICKING)
                ||brain.getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.NEAREST_HOSTILE)
                    .filter(hostile->hostile.isAlive()&&resident.distanceToSqr(hostile)<100).isPresent();
    }

    private static boolean safeToEat(ServerLevel level,Villager resident) {
        return !resident.isSleeping()&&safeToApproachMeal(resident);
    }

    private static boolean safeToApproachMeal(Villager resident) {
        return resident.isAlive()&&!resident.isNoAi()&&!resident.isTrading()
                &&!resident.isPassenger()&&!resident.isInWater()&&!resident.isInLava()&&!resident.isOnFire()
                &&!br.com.kraftcity.employment.Employment.fleeing(resident)&&!hostileNearby(resident)&&resident.getTarget()==null;
    }

    private static boolean safeMilitaryMeal(ServerLevel level,Villager resident) {
        var station=EmploymentData.get(level).assigned(resident.getUUID());
        return Military.military(station) && Military.mealIsSafe(level, station, resident);
    }

    private static boolean allowed(ServerLevel level,Villager resident) {
        return safeToEat(level,resident)
                &&(VillagerResidenceEvents.civilianWorkHours(level.getDayTime())||VillagerResidenceEvents.sunsetHours(level.getDayTime()))
                &&!level.isThundering()&&VillagerResidenceEvents.eligibleMealCourier(level,resident)
                &&(!Military.isSoldier(resident)||Military.supplyIsSafe(level,Military.station(resident),resident));
    }

    private static boolean reserveSunsetSearch(ServerLevel level){
        if(!VillagerResidenceEvents.sunsetHours(level.getDayTime()))return true;
        long now=level.getGameTime();
        var slots=SUNSET_SEARCHES.computeIfAbsent(level,key->new SearchSlots());
        if(slots.tick!=now){
            slots.tick=now;
            slots.used=0;
        }
        if(slots.used>=2)return false;
        slots.used++;
        return true;
    }

    private static boolean selectCourier(ServerLevel level,ResidenceData data,ResidenceData.Home home,Villager resident) {
        long now=level.getGameTime();
        if(home.mealCourier!=null){
            var current=level.getEntity(home.mealCourier);
            if(current instanceof Villager active&&active.getPersistentData().contains(DELIVERY)){
                var job=active.getPersistentData().getCompoundOrEmpty(DELIVERY);
                if(!job.getBooleanOr("paused", false)||!job.contains("paused_at")
                        ||now-job.getLongOr("paused_at", 0L)<TRIP_TIMEOUT)return false;
                saveCargo(active,job);
                finish(level,active);
            }
            home.mealCourier=null;
            data.setDirty();
        }
        long day=Math.floorDiv(level.getDayTime(),24_000);
        if(VillagerResidenceEvents.sunsetHours(level.getDayTime())
                &&DELIVERY_SUNSET.getOrDefault(home,Long.MIN_VALUE)!=day){
            DELIVERY_SUNSET.put(home,day);
            NEXT_DELIVERY_SEARCH.put(home,now+Math.floorMod(home.pos.hashCode(),20));
        }
        if(resident.isBaby()||now<NEXT_DELIVERY_SEARCH.getOrDefault(home,0L))return false;
        if(!reserveSunsetSearch(level))return false;
        // Keep the normal replenishment interval after homes first check on the same tick.
        NEXT_DELIVERY_SEARCH.put(home,now+SEARCH_INTERVAL+Math.floorMod(home.pos.hashCode()-now,20));
        // Fragment transfer retains its owner until the current trip finishes.
        if(home.residents.stream().map(level::getEntity).anyMatch(entity ->
                entity instanceof Villager worker&&VillagerResidenceEvents.deliveringFragments(worker)))return false;
        var employment=EmploymentData.get(level);
        var candidates=home.residents.stream().map(level::getEntity)
                .filter(Villager.class::isInstance).map(Villager.class::cast)
                .filter(worker->!worker.isBaby()&&!ownsNavigation(worker)
                    &&now>=NEXT_COURIER.getOrDefault(worker,0L)&&allowed(level,worker))
                .sorted(Comparator.comparingInt(worker->employment.assigned(worker.getUUID())==null?0:1))
                .toList();
        if(candidates.isEmpty()){
            UNREACHABLE_FIRST_COURIER.remove(home);
            return false;
        }
        var plates=updateTables(level,data,home);
        if(plates.isEmpty()){
            UNREACHABLE_FIRST_COURIER.remove(home);
            return false;
        }
        var suppliers=Suppliers.memoize(()->ProfessionalSupply.sources(level,home.pos,null,post->true));
        var first=candidates.get(0);
        for(var candidate:candidates){
            var order=plan(level,home,candidate,plates,suppliers);
            if(order==null){
                // Give the preferred resident another search after a brief obstruction or movement.
                if(candidate==first){
                    var previous=UNREACHABLE_FIRST_COURIER.put(home,first.getUUID());
                    if(!first.getUUID().equals(previous))return false;
                }
                continue;
            }
            UNREACHABLE_FIRST_COURIER.remove(home);
            startDelivery(data,home,candidate,order,now);
            return candidate==resident;
        }
        return false;
    }

    private static void startDelivery(ResidenceData data,ResidenceData.Home home,Villager candidate,Order order,long now){
        var job=new CompoundTag();
        job.putLong("anchor",home.pos.asLong());
        job.putString("meal",order.food.name());
        job.putLong("table",order.plate.block.asLong());
        job.putLong("placement_feet",order.plate.feet.asLong());
        job.putLong("started",now);
        job.putBoolean("single_plate", order.singlePlate());
        var stock=candidate.getPersistentData().getCompoundOrEmpty(READY_CARGO);
        if(stock.contains(order.food.name())){
            job.put("cargo",stock.getListOrEmpty(order.food.name()).copy());
            stock.remove(order.food.name());
        }
        if(order.source!=null)setSource(job,order.source,order.chestApproach);
        candidate.getPersistentData().put(DELIVERY,job);
        STARTED_DELIVERIES.add(candidate);
        home.mealCourier=candidate.getUUID();
        data.setDirty();
        ResidentialLadderRoute.takeOverForDelivery(candidate);
        FarmerLogistics.stopRoute(candidate);
    }

    private static void setSource(CompoundTag job, Source source, BlockPos approach) {
        job.store("source", net.minecraft.core.UUIDUtil.CODEC, source.station.id);
        job.putLong("chest", source.chest.asLong());
        job.putLong("feet", approach.asLong());
    }

    private static Order plan(ServerLevel level, ResidenceData.Home home, Villager resident,List<BlockPos> plates,
                              Supplier<List<ProfessionalSupply.Source>> suppliers) {
        var retries=resident.getPersistentData().getCompoundOrEmpty(PLATE_RETRIES);
        long now=level.getGameTime();
        for(var key:List.copyOf(retries.keySet()))if(retries.getLongOr(key, 0L)<=now)retries.remove(key);
        if(retries.isEmpty())resident.getPersistentData().remove(PLATE_RETRIES);
        // A plate or chest can be considered again for another food in the same search.
        var plateApproaches=new HashMap<BlockPos,Optional<BlockPos>>();
        var chestApproaches=new HashMap<BlockPos,Optional<BlockPos>>();
        var servings = new EnumMap<Food, Integer>(Food.class);
        for (var plate : plates) {
            if (isPlate(level, home, plate)) servings.merge(IronPlateBlock.food(level.getBlockState(plate)), 1, Integer::sum);
        }
        var priority = MENU.stream().sorted(Comparator.comparingInt(food -> servings.getOrDefault(food, 0))).toList();
        var stock = resident.getPersistentData().getCompoundOrEmpty(READY_CARGO);
        var supplies = new EnumMap<Food, List<Source>>(Food.class);
        for (var food : priority) {
            var candidates = deliveryPlates(level, home, resident, food, null, plates);
            if (candidates.isEmpty()) continue;
            // Use the available stock on an existing serving before opening a second plate of that food.
            candidates = candidates.stream().sorted(Comparator.comparing(
                    table -> IronPlateBlock.food(level.getBlockState(table)) == Food.EMPTY)).toList();
            boolean carrying = count(stock.getListOrEmpty(food.name())) > 0;
            List<Source> availableSources = List.of();
            if (!carrying) {
                availableSources = supplies.computeIfAbsent(food, kind -> sources(level, resident, kind, suppliers.get()));
                if (availableSources.isEmpty()) continue;
            }
            var plate=deliveryTarget(candidates,candidate -> plateApproaches.computeIfAbsent(candidate,
                    pos -> Optional.ofNullable(placementApproach(level,home,resident,pos))).orElse(null));
            if (plate == null) continue;
            if (!carrying) {
                var reachable = availableSources.stream().filter(source -> chestApproaches.computeIfAbsent(source.chest,
                        pos -> Optional.ofNullable(sourceApproach(level, resident, pos))).isPresent()).findFirst();
                if (reachable.isEmpty()) continue;
                var source = reachable.orElseThrow();
                boolean singlePlate = hasCompetingFood(level, home, resident, food, plates, suppliers, stock, supplies, chestApproaches);
                return new Order(food, source, plate, chestApproaches.get(source.chest).orElseThrow(), singlePlate);
            }
            return new Order(food, null, plate, null,
                    hasCompetingFood(level, home, resident, food, plates, suppliers, stock, supplies, chestApproaches));
        }
        return null;
    }

    private static boolean hasCompetingFood(ServerLevel level, ResidenceData.Home home, Villager resident,
                                           Food food, List<BlockPos> plates,
                                           Supplier<List<ProfessionalSupply.Source>> suppliers, CompoundTag stock,
                                           Map<Food, List<Source>> supplies, Map<BlockPos, Optional<BlockPos>> chestApproaches) {
        // With no empty plates left, the remaining deliveries just replenish existing food.
        if (plates.stream().noneMatch(pos -> isPlate(level, home, pos)
                && IronPlateBlock.food(level.getBlockState(pos)) == Food.EMPTY)) return false;
        for (var alternative : MENU) {
            if (alternative == food || deliveryPlates(level, home, resident, alternative, null, plates).isEmpty()) continue;
            if (count(stock.getListOrEmpty(alternative.name())) > 0) return true;
            var sources = supplies.computeIfAbsent(alternative, kind -> sources(level, resident, kind, suppliers.get()));
            for (var source : sources) {
                if (chestApproaches.computeIfAbsent(source.chest,
                        pos -> Optional.ofNullable(sourceApproach(level, resident, pos))).isPresent()) return true;
            }
        }
        return false;
    }

    private static List<BlockPos> deliveryPlates(ServerLevel level,ResidenceData.Home home,Villager resident,Food food,BlockPos skip){
        return deliveryPlates(level,home,resident,food,skip,tablePositions(home));
    }

    private static List<BlockPos> deliveryPlates(ServerLevel level,ResidenceData.Home home,Villager resident,Food food,
                                                 BlockPos skip,List<BlockPos> plates){
        var retries=resident.getPersistentData().getCompoundOrEmpty(PLATE_RETRIES);
        long now=level.getGameTime();
        return plates.stream().filter(pos->!pos.equals(skip)&&isPlate(level,home,pos)
                &&militaryAllowed(level,resident,pos)&&retries.getLongOr(Long.toString(pos.asLong()), 0L)<=now
                &&IronPlateBlock.needed(level.getBlockState(pos),food)>0)
            .sorted(Comparator.<BlockPos>comparingInt(pos->IronPlateBlock.food(level.getBlockState(pos))==Food.EMPTY?0:1)
                .thenComparingInt(pos->platePreference(level,home,pos,food))).toList();
    }

    private static Target deliveryTarget(ServerLevel level,ResidenceData.Home home,Villager resident,List<BlockPos> plates){
        return deliveryTarget(plates,plate -> placementApproach(level,home,resident,plate));
    }

    private static Target deliveryTarget(List<BlockPos> plates,Function<BlockPos,BlockPos> approach){
        for(var plate:plates){
            var feet=approach.apply(plate);
            if(feet!=null)return new Target(plate,feet);
        }
        return null;
    }

    private static List<Source> sources(ServerLevel level, Villager resident, Food food,
                                        List<ProfessionalSupply.Source> suppliers) {
        var sources = new ArrayList<Source>();
        var actor = WorkerActor.get(level, new GameProfile(resident.getUUID(), "KraftCityCourier"));
        var refused = REFUSED_SUPPLIERS.get(resident);
        if (refused != null) refused.values().removeIf(until -> until <= level.getGameTime());
        for (var source : suppliers) {
            var pos = source.pos();
            if (!militaryAllowed(level, resident, pos) || !level.mayInteract(actor, pos)
                    || !DiscardChests.canOpen(level, pos, actor) || refused != null && refused.containsKey(pos)) continue;
            int count = 0;
            for (var side : Direction.values()) {
                count = Math.max(count, available(level, inventory(level, resident, source.station(), pos, side), food));
            }
            if (count == 0) continue;
            if (sources.stream().anyMatch(other -> DiscardChests.sameFreightInventory(level, source.station(), other.chest, pos))) continue;
            sources.add(new Source(source.station(), pos));
        }
        return sources;
    }

    private static boolean validSource(ServerLevel level, EmploymentData.Station station, BlockPos pos) {
        return station != null && ProfessionalSupply.valid(level, new ProfessionalSupply.Source(station, pos));
    }

    private static BlockPos sourceApproach(ServerLevel level, Villager resident, BlockPos chest) {
        return foodApproach(level,resident,chest,deliveryBounds(level,resident),false);
    }

    private static IItemHandler inventory(ServerLevel level, Villager resident, EmploymentData.Station station,
                                          BlockPos pos, Direction side) {
        var local = DiscardChests.at(level, pos);
        if (local != null) return new InvWrapper(local);
        var tile = DiscardChests.capability(level, pos);
        return tile == null ? null : DiscardChests.supplyHandler(level, tile, resident, station, side);
    }

    private static int available(ServerLevel level, IItemHandler inventory, Food food) {
        if (inventory == null) return 0;
        int count = 0;
        int limit = food.itemsPerPlate();
        for (int slot = 0; slot < inventory.getSlots() && count < limit; slot++) {
            var stack = inventory.extractItem(slot, limit - count, true);
            if (food.accepts(level, stack)) count += stack.getCount();
        }
        return count;
    }

    private static boolean deliver(ServerLevel level, ResidenceData.Home home,
                                   Villager resident, CompoundTag job) {
        // Recheck the supplier or the plate on solid footing after leaving the shaft.
        if(ResidentialLadderRoute.tickDelivery(level,resident,WALK_SPEED)){
            WALKS.remove(resident);
            return true;
        }
        var food = Food.valueOf(job.getStringOr("meal", ""));
        var plate = BlockPos.of(job.getLongOr("table", 0L));
        int needed = isPlate(level, home, plate)
                ? IronPlateBlock.needed(level.getBlockState(plate), food) : 0;
        if (needed == 0) {
            if(nextDeliveryPlate(level,home,resident,job,food,plate))return true;
            defer(level, resident, job);
            return false;
        }
        if (cargoCount(job) >= CARGO_CAPACITY || job.getBooleanOr("returning", false) || !job.read("source", net.minecraft.core.UUIDUtil.CODEC).isPresent())
            return returnToPlate(level, home, resident, job, food);

        var pos = BlockPos.of(job.getLongOr("chest", 0L));
        var source = job.read("source", net.minecraft.core.UUIDUtil.CODEC).isPresent() ? EmploymentData.get(level).station(job.read("source", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()) : null;
        if (validSource(level, source, pos) && ProfessionalSupply.withinRange(home.pos, pos)) {
            if (DiscardLids.accessible(level, resident, pos)) {
                var handler = inventory(level, resident, source, pos, DiscardChests.interactionSide(pos, resident));
                if (available(level, handler, food) > 0) {
                    if (approvesChest(level, resident, pos) && validSource(level, source, pos)) {
                        int before=cargoCount(job);
                        handler = inventory(level, resident, source, pos, DiscardChests.interactionSide(pos, resident));
                        int batch = job.getBooleanOr("single_plate", false) ? needed
                                : Math.min(CARGO_CAPACITY, deliveryPlates(level, home, resident, food, null).stream()
                                        .mapToInt(table -> IronPlateBlock.needed(level.getBlockState(table), food)).sum());
                        extract(level, resident, handler, food, job, batch);
                        if(cargoCount(job)>before){
                            resetWalk(resident);
                            DiscardLids.afterApproval(level,level.getBlockEntity(pos),resident);
                        }
                        if (batch>0&&cargoCount(job)>=batch) return returnToPlate(level, home, resident, job, food);
                    } else {
                        REFUSED_SUPPLIERS.computeIfAbsent(resident, unused -> new HashMap<>())
                                .put(pos, level.getGameTime() + 3 * SEARCH_INTERVAL);
                    }
                }
            } else {
                var feet=BlockPos.of(job.getLongOr("feet", 0L));
                if(walk(level,resident,feet)==0)return true;
                var revised=sourceApproach(level,resident,pos);
                if(revised!=null&&!revised.equals(feet)){
                    job.putLong("feet",revised.asLong());
                    resetWalk(resident);
                    return true;
                }
                com.mojang.logging.LogUtils.getLogger().debug("Meal courier {} cannot reach supplier {} from {}",
                        resident.getUUID(),pos,resident.blockPosition());
            }
        }
        var suppliers = ProfessionalSupply.sources(level, home.pos, null, post -> true);
        for (var candidate : sources(level, resident, food, suppliers)) {
            if (candidate.chest.equals(pos)) continue;
            var approach = sourceApproach(level, resident, candidate.chest);
            if (approach == null) continue;
            setSource(job, candidate, approach);
            FarmerLogistics.stopRoute(resident);
            return true;
        }
        if (cargoCount(job) > 0) return returnToPlate(level, home, resident, job, food);
        defer(level, resident, job);
        return false;
    }

    private static boolean returnToPlate(ServerLevel level, ResidenceData.Home home, Villager resident, CompoundTag job, Food food) {
        if (!job.getBooleanOr("returning", false)) {
            job.putBoolean("returning", true);
            FarmerLogistics.stopRoute(resident);
        }
        return place(level, home, resident, job, food);
    }

    private static boolean approvesChest(ServerLevel level, Villager resident, BlockPos pos) {
        var actor = WorkerActor.get(level, new GameProfile(resident.getUUID(), "KraftCityCourier"));
        actor.setPos(resident.position());
        if (!level.mayInteract(actor, pos) || !DiscardChests.canOpen(level, pos, actor)) return false;
        var side = DiscardChests.interactionSide(pos, resident);
        boolean canInteract = BlockInteraction.canUseBlock(actor, InteractionHand.MAIN_HAND, pos,
                new BlockHitResult(Vec3.atCenterOf(pos), side, pos, false));
        return canInteract
                && DiscardLids.accessible(level, resident, pos) && DiscardChests.canOpen(level, pos, actor);
    }

    private static void extract(ServerLevel level, Villager resident, IItemHandler source, Food food, CompoundTag job, int needed) {
        if (source == null) return;
        var cargo = job.getListOrEmpty("cargo");
        int missing = needed - cargoCount(job);
        for (int slot = 0; slot < source.getSlots() && missing > 0; slot++) {
            var expected = source.extractItem(slot, missing, true).copy();
            if (!food.accepts(level, expected)) continue;
            var actual = source.extractItem(slot, expected.getCount(), false);
            if (!ItemStack.matches(actual, expected)) {
                if (!actual.isEmpty()) {
                    var remainder = source.insertItem(slot, actual, false);
                    if (!remainder.isEmpty()) resident.spawnAtLocation((net.minecraft.server.level.ServerLevel)resident.level(),remainder);
                }
                continue;
            }
            cargo.add(br.com.kraftcity.persistence.ItemStackNbt.write(actual));
            missing -= actual.getCount();
        }
        job.put("cargo", cargo);
    }

    private static int cargoCount(CompoundTag job) {
        return count(job.getListOrEmpty("cargo"));
    }

    private static int count(ListTag cargo) {
        int total=0;
        for(var entry:cargo)total+=br.com.kraftcity.persistence.ItemStackNbt.read((CompoundTag)entry).getCount();
        return total;
    }

    private static void saveCargo(Villager resident,CompoundTag job) {
        var cargo=job.getListOrEmpty("cargo");
        if(cargo.isEmpty())return;
        var tags=resident.getPersistentData();
        var stock=tags.getCompoundOrEmpty(READY_CARGO);
        var meal=job.getStringOr("meal", "");
        var held=stock.getListOrEmpty(meal);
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

    private static void deferPlate(ServerLevel level, Villager resident, CompoundTag job) {
        retryPlate(level,resident,job);
        defer(level,resident,job);
    }

    private static void retryPlate(ServerLevel level,Villager resident,CompoundTag job){
        var tags=resident.getPersistentData();
        var retries=tags.getCompoundOrEmpty(PLATE_RETRIES);
        retries.putLong(Long.toString(job.getLongOr("table", 0L)),level.getGameTime()+PLATE_RETRY);
        tags.put(PLATE_RETRIES,retries);
    }

    private static BlockPos placementApproach(ServerLevel level, ResidenceData.Home home, Villager resident, BlockPos plate) {
        return foodApproach(level,resident,plate,feet->canPlaceFrom(level,home,resident,plate,feet),true);
    }

    private static BlockPos foodApproach(ServerLevel level,Villager resident,BlockPos target,
                                         Predicate<BlockPos> safePosition,boolean allowPartial){
        return foodApproach(level,resident,target,safePosition,allowPartial,deliveryBounds(level,resident));
    }

    private static BlockPos foodApproach(ServerLevel level,Villager resident,BlockPos target,
                                         Predicate<BlockPos> safePosition,boolean allowPartial,Predicate<BlockPos> bounds){
        return BakerWork.withLongPathSearch(resident,()->VillagerResidenceEvents.findFoodApproach(level,target,resident,
                safePosition.and(bounds),allowPartial,feet->alternateFoodRoute(level,resident,feet,bounds),
                path->safeFoodPath(resident,path,bounds)));
    }

    private static boolean differentFloor(Villager resident,BlockPos feet){
        return Math.abs(resident.getBlockY()-feet.getY())>=3;
    }

    private static boolean needsVerticalFoodRoute(ServerLevel level,Villager resident,BlockPos target){
        return differentFloor(resident,target)
                ||level.getBlockState(resident.blockPosition()).getBlock() instanceof net.minecraft.world.level.block.LadderBlock;
    }

    private static boolean needsLongFoodRoute(Villager resident,BlockPos target){
        return resident.blockPosition().distSqr(target)>24*24;
    }

    private static boolean alternateFoodRoute(ServerLevel level,Villager resident,BlockPos target,Predicate<BlockPos> bounds){
        boolean vertical=needsVerticalFoodRoute(level,resident,target);
        return vertical&&ResidentialLadderRoute.canDeliver(level,resident,target,bounds)
                ||(vertical||needsLongFoodRoute(resident,target))&&completeFoodPath(resident,longFoodPath(resident,target),bounds);
    }

    private static Path longFoodPath(Villager resident,BlockPos feet){
        double direct=resident.position().distanceTo(Vec3.atBottomCenterOf(feet));
        return ResidentWorkplaceRoutes.planResidentialApproach(resident,feet,(float)Math.ceil(direct)+48);
    }

    private static boolean completeFoodPath(Villager resident,Path path,Predicate<BlockPos> bounds){
        return path!=null&&path.canReach()&&safeFoodPath(resident,path,bounds);
    }

    private static boolean safeFoodPath(Villager resident,Path path,Predicate<BlockPos> bounds){
        int y=resident.getBlockY();
        for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++){
            var node=path.getNode(i).asBlockPos();
            // A vanilla path can report a lower floor as reachable via a drop from the balcony.
            if(Math.abs(y-node.getY())>1||!bounds.test(node))return false;
            y=node.getY();
        }
        return true;
    }

    private static boolean canPlaceFrom(ServerLevel level, ResidenceData.Home home, Villager resident,
            BlockPos plate, BlockPos feet) {
        return home.contains(feet)&&eligiblePosition(level,resident,feet)&&mealVisible(level,resident,standingAt(level,feet),plate);
    }

    private static boolean nextDeliveryPlate(ServerLevel level,ResidenceData.Home home,Villager resident,CompoundTag job,Food food,BlockPos previous){
        var target=deliveryTarget(level,home,resident,deliveryPlates(level,home,resident,food,previous));
        if(target==null)return false;
        job.putLong("table",target.block.asLong());
        job.putLong("placement_feet",target.feet.asLong());
        resetWalk(resident);
        return true;
    }

    private static boolean redirectDelivery(ServerLevel level,ResidenceData.Home home,Villager resident,CompoundTag job,
                                            Food food,BlockPos plate,String cause){
        com.mojang.logging.LogUtils.getLogger().debug("Meal courier {} deferred plate {} from {}: {}",
                resident.getUUID(),plate,resident.blockPosition(),cause);
        retryPlate(level,resident,job);
        if(cargoCount(job)>0&&nextDeliveryPlate(level,home,resident,job,food,plate))return true;
        defer(level,resident,job);
        return false;
    }

    private static boolean place(ServerLevel level, ResidenceData.Home home, Villager resident, CompoundTag job, Food food) {
        var pos = BlockPos.of(job.getLongOr("table", 0L));
        if (!nearVisible(level, resident, pos)) {
            var feet=job.contains("placement_feet") ? BlockPos.of(job.getLongOr("placement_feet", 0L)) : null;
            if(feet==null||!canPlaceFrom(level,home,resident,pos,feet)){
                feet=placementApproach(level,home,resident,pos);
                if(feet==null){
                    return redirectDelivery(level,home,resident,job,food,pos,"no accessible standing position");
                }
                job.putLong("placement_feet",feet.asLong());
                job.putLong("feet",feet.asLong());
            }
            // Navigation can finish at the edge of the cell, still out of reach of a raised plate.
            int centered=holdPosition(level,resident,feet);
            if(centered==0||centered<0&&walk(level,resident,feet)==0)return true;
            if(!nearVisible(level,resident,pos)){
                return redirectDelivery(level,home,resident,job,food,pos,"route unavailable or plate out of reach");
            }
        }
        var actor = WorkerActor.get(level, new GameProfile(resident.getUUID(), "KraftCityCourier"));
        actor.setPos(resident.position());
        boolean canInteract = BlockInteraction.canUseBlock(actor, InteractionHand.MAIN_HAND, pos,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        if (!canInteract || !level.mayInteract(actor, pos)
                || !isPlate(level, home, pos)) {
            return redirectDelivery(level,home,resident,job,food,pos,"plate unavailable or interaction denied");
        }
        int moved = IronPlateBlock.add(level, pos, food, cargoCount(job));
        if (moved == 0) {
            if(cargoCount(job)>0&&nextDeliveryPlate(level,home,resident,job,food,pos))return true;
            defer(level,resident,job);
            return false;
        }
        var cargo = job.getListOrEmpty("cargo");
        while (moved > 0) {
            var stack = br.com.kraftcity.persistence.ItemStackNbt.read(cargo.getCompoundOrEmpty(0));
            int used = Math.min(moved, stack.getCount());
            moved -= used;
            stack.shrink(used);
            if (stack.isEmpty()) cargo.remove(0);
            else cargo.set(0, br.com.kraftcity.persistence.ItemStackNbt.write(stack));
        }
        resident.swing(InteractionHand.MAIN_HAND);
        level.gameEvent(resident, GameEvent.BLOCK_CHANGE, pos);
        if (!job.getBooleanOr("single_plate", false)
                && cargoCount(job) > 0 && nextDeliveryPlate(level, home, resident, job, food, pos)) return true;
        saveCargo(resident, job);
        finish(level, resident);
        return true;
    }

    private static List<BlockPos> tablePositions(ResidenceData.Home home) {
        int radius = home.size / 2;
        var positions = new ArrayList<BlockPos>();
        for (int y = 1; y <= home.height(); y++)
            for (int x = -radius; x <= radius; x++)
                for (int z = -radius; z <= radius; z++)
                    positions.add(home.pos.offset(x, y, z));
        return positions;
    }

    private static int platePreference(ServerLevel level, ResidenceData.Home home, BlockPos pos, Food food) {
        if (IronPlateBlock.food(level.getBlockState(pos)) == food) return 0;
        return home.mealTables.getIntOr(Long.toString(pos.asLong()), 0) == MENU.indexOf(food) + 1 ? 1 : 2;
    }

    private static boolean isPlate(ServerLevel level, ResidenceData.Home home, BlockPos pos) {
        return home.contains(pos) && level.hasChunkAt(pos)
                && level.getBlockState(pos).is(ResidenciasDosAldeoes.IRON_PLATE.get());
    }

    private static List<BlockPos> updateTables(ServerLevel level, ResidenceData data, ResidenceData.Home home) {
        var tables = home.mealTables;
        boolean changed = !tables.getBooleanOr("iron_plates", false);
        if (changed) {
            for (var key : List.copyOf(tables.keySet())) tables.remove(key);
            tables.putBoolean("iron_plates", true);
        }
        var positions = new java.util.HashSet<String>();
        var plates = new ArrayList<BlockPos>();
        int next = tables.getIntOr("next", 0);
        for (var pos : tablePositions(home)) {
            String key = Long.toString(pos.asLong());
            if (!level.hasChunkAt(pos)) {
                positions.add(key);
                continue;
            }
            if (!isPlate(level, home, pos)) continue;
            plates.add(pos);
            positions.add(key);
            if (tables.contains(key)) continue;
            tables.putInt(key, next + 1);
            next = (next + 1) % MENU.size();
            changed = true;
        }
        for (var key : List.copyOf(tables.keySet())) {
            if (!key.equals("next") && !key.equals("iron_plates") && !positions.contains(key)) {
                tables.remove(key);
                changed = true;
            }
        }
        if (changed) {
            tables.putInt("next", next);
            data.setDirty();
        }
        return plates;
    }

    private static List<BlockPos> foodIn(ServerLevel level,ResidenceData.Home home,Villager resident) {
        var food=new ArrayList<BlockPos>();
        for(var pos:home.cells()){
            if(level.hasChunkAt(pos)&&edible(level.getBlockState(pos)))food.add(pos.immutable());
        }
        food.sort(Comparator.<BlockPos>comparingDouble(pos->pos.distToCenterSqr(resident.position())).thenComparing(Comparator.naturalOrder()));
        return food;
    }

    private static Target mealApproach(ServerLevel level,ResidenceData.Home home,Villager resident,BlockPos plate,ListTag rejected) {
        Predicate<BlockPos> seat=candidate->
            home.contains(candidate)&&!rejected.contains(net.minecraft.nbt.LongTag.valueOf(candidate.asLong()))
                &&eligiblePosition(level,resident,candidate)&&mealVisible(level,resident,standingAt(level,candidate),plate)
                &&absentOtherVillager(level,resident,candidate);
        var feet=needsVerticalFoodRoute(level,resident,plate)||needsLongFoodRoute(resident,plate)
                ?foodApproach(level,resident,plate,seat,false,pos->true)
                :BakerWork.withLongPathSearch(resident,()->VillagerResidenceEvents.findFoodApproach(level,plate,resident,
                        seat,false,pos->false,path->true));
        return feet==null?null:new Target(plate,feet);
    }

    private static Vec3 standingAt(ServerLevel level,BlockPos feet){
        return new Vec3(feet.getX()+.5,net.minecraft.world.level.pathfinder.WalkNodeEvaluator.getFloorLevel(level,feet),feet.getZ()+.5);
    }

    private static boolean absentOtherVillager(ServerLevel level,Villager resident,BlockPos feet){
        var body=resident.getBoundingBox().move(standingAt(level,feet).subtract(resident.position()));
        return level.getEntitiesOfClass(Villager.class,body,other->other!=resident&&other.isAlive()).isEmpty();
    }

    private static boolean eligiblePosition(ServerLevel level,Villager resident,BlockPos feet){
        if(!level.hasChunkAt(feet)||!level.hasChunkAt(feet.below())
                ||level.getBlockState(feet.below()).getCollisionShape(level,feet.below()).isEmpty())return false;
        var state=level.getBlockState(feet);
        if(!state.getFluidState().isEmpty()||state.isBurning(level,feet)||state.is(net.minecraft.tags.BlockTags.FIRE)
                ||foodBlock(state)||foodBlock(level.getBlockState(feet.below()))
                ||state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                ||state.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock
                ||MealReservations.positionTaken(level,resident,feet))return false;
        var body=resident.getBoundingBox().move(standingAt(level,feet).subtract(resident.position()));
        return !level.getBlockCollisions(resident,body).iterator().hasNext();
    }

    private static BlockPos waitingPlace(ServerLevel level,ResidenceData.Home home,Villager resident,List<BlockPos> food){
        var candidates=new java.util.LinkedHashSet<BlockPos>();
        for(var plate:food){
            var diner=MealReservations.diner(level,plate);
            if(diner==null||diner.position==null)continue;
            var feet=diner.position;
            var direction=Direction.getApproximateNearest(feet.getX()-plate.getX(),0,feet.getZ()-plate.getZ());
            candidates.add(feet.relative(direction));
            candidates.add(feet.relative(direction.getClockWise()));
            candidates.add(feet.relative(direction.getCounterClockWise()));
        }
        var ready=new ArrayList<BlockPos>();
        int radius=home.size/2;
        // Search the same floors as the plates before walking deeper into the residence.
        for(var plate:food)for(int dy=-1;dy<=1;dy++){
            var floor=home.pos.atY(plate.getY()+dy);
            for(var cell:BlockPos.betweenClosed(floor.offset(-radius,0,-radius),floor.offset(radius,0,radius)))
                ready.add(cell.immutable());
        }
        ready.sort(Comparator.<BlockPos>comparingDouble(pos->pos.distToCenterSqr(resident.position())).thenComparing(Comparator.naturalOrder()));
        candidates.addAll(ready);
        return BakerWork.withLongPathSearch(resident,()->{
            var checkedLandings=new java.util.HashSet<Integer>();
            for(var candidate:candidates){
                if(!home.contains(candidate)||food.stream().anyMatch(plate->plate.distSqr(candidate)<=2)
                        ||!eligiblePosition(level,resident,candidate)
                        ||!absentOtherVillager(level,resident,candidate))continue;
                int exits=0;
                boolean doorway=false;
                for(var direction:Direction.Plane.HORIZONTAL){
                    var adjacent=candidate.relative(direction);
                    var block=level.getBlockState(adjacent).getBlock();
                    if(block instanceof net.minecraft.world.level.block.DoorBlock
                            ||block instanceof net.minecraft.world.level.block.FenceGateBlock)doorway=true;
                    if(eligiblePosition(level,resident,adjacent))exits++;
                }
                if(doorway||exits<3)continue;
                var path=ResidentWorkplaceRoutes.planResidentialApproach(resident,candidate);
                if(!needsVerticalFoodRoute(level,resident,candidate)){
                    if(path!=null&&path.canReach())return candidate;
                    continue;
                }
                if(completeFoodPath(resident,path,pos->true))return candidate;
                // A diner on a lower floor still needs a waiting position while the plate is occupied.
                // All waiting positions on one floor can use the same ladder entrance and landing.
                if(checkedLandings.add(candidate.getY())&&checkedLandings.size()<=3
                        &&(ResidentialLadderRoute.canDeliver(level,resident,candidate,pos->true)
                            ||completeFoodPath(resident,longFoodPath(resident,candidate),pos->true)))return candidate;
            }
            return null;
        });
    }

    private static boolean chooseMeal(ServerLevel level,ResidenceData data,ResidenceData.Home home,Villager resident,
                                      CompoundTag task,MealReservations.Ticket ticket){
        var food=foodIn(level,home,resident);
        if(food.isEmpty()){
            var station=EmploymentData.get(level).assigned(resident.getUUID());
            if(station!=null&&station.worker!=null&&data.residentHunger(resident.getUUID())<ResidentHunger.MEAL_THRESHOLD)
                br.com.kraftcity.industry.IndustrialWork.alert(level,station,"meal_stock","Sem alimento nos pratos da residência.");
            resident.getPersistentData().remove(PARTIAL_MEAL_UNTIL);
            return finishMeal(level,data,resident,task);
        }
        Military.prepareMealNavigation(resident);
        var failed=task.getListOrEmpty("unreachable");
        boolean occupied=false;
        if(MealReservations.hasPriority(level,ticket)){
            for(var plate:food){
                if(failed.contains(net.minecraft.nbt.LongTag.valueOf(plate.asLong())))continue;
                if(MealReservations.diner(level,plate)!=null){occupied=true;continue;}
                var target=mealApproach(level,home,resident,plate,new ListTag());
                if(target==null)continue;
                task.remove("unreachable_feet");
                setMealTarget(task,ticket,target);
                return true;
            }
            if(!occupied){
                if(Military.leaveGuardPostForMeal(level,resident)){
                    task.putBoolean("committed",true);
                    return true;
                }
                return finishMeal(level,data,resident,task);
            }
        }
        if(ticket.position==null){
            var waiting=waitingPlace(level,home,resident,food);
            if(waiting==null)return finishMeal(level,data,resident,task);
            ticket.use(null,waiting);
            task.putLong("feet",waiting.asLong());
        }
        task.putBoolean("committed",true);
        return true;
    }

    private static boolean eat(ServerLevel level, ResidenceData data, ResidenceData.Home home, Villager resident) {
        var tags = resident.getPersistentData();
        var task = tags.getCompoundOrEmpty(EATING);
        var id = resident.getUUID();
        int hunger = data.residentHunger(id);
        long now = level.getGameTime();
        if (hunger >= ResidentHunger.MAX) {
            tags.remove(PARTIAL_MEAL_UNTIL);
            if(tags.contains(EATING))return finishMeal(level,data,resident,task);
            return false;
        }
        if(task.contains("anchor")&&task.getLongOr("anchor", 0L)!=home.pos.asLong()){
            stopEating(resident);
            return false;
        }
        if(tags.contains(EATING)&&Military.isSoldier(resident)&&!safeMilitaryMeal(level,resident)){
            stopEating(resident);
            return false;
        }
        var ticket=MealReservations.current(level,resident);
        if (!tags.contains(EATING)) {
            // Finish the descent toward the residence before a new food search takes its route.
            var station=EmploymentData.get(level).assigned(id);
            if(MilitaryMount.knight(station)&&ResidentialLadderRoute.descendingToHome(resident,home))return false;
            long day = Math.floorDiv(level.getDayTime(), 24_000);
            long time=level.getDayTime();
            boolean dusk=Military.military(station)
                    ?Military.restTransition(level,station)||Military.preparingNightShift(level,station)
                    :VillagerResidenceEvents.sunsetHours(time);
            boolean duskVisit=dusk&&home.contains(resident.blockPosition())
                    &&(!tags.contains(LAST_DUSK_MEAL)||tags.getLongOr(LAST_DUSK_MEAL, 0L)!=day);
            boolean critical = ResidentHunger.critical(level, resident);
            boolean finishingMeal=tags.getLongOr(PARTIAL_MEAL_UNTIL, 0L)>now;
            if(!finishingMeal)tags.remove(PARTIAL_MEAL_UNTIL);
            long phase=Math.floorMod(time,24_000);
            boolean resting=Military.military(station)?!Military.onDuty(level,station)&&!dusk
                    :phase>=VillagerResidenceEvents.NIGHT_START&&phase<VillagerResidenceEvents.NIGHT_END;
            if(resting&&!critical&&!finishingMeal
                    &&(station==null||hunger>=ResidentHunger.MEAL_THRESHOLD))return false;
            if(!duskVisit&&!critical&&!finishingMeal&&!belowMealThreshold(level,resident,hunger))return false;
            if(now<NEXT_EAT_SEARCH.getOrDefault(resident,0L)||!reserveSunsetSearch(level))return false;
            NEXT_EAT_SEARCH.put(resident, now + (critical ? 20 : SEARCH_INTERVAL));
            if (Military.isSoldier(resident) && !safeMilitaryMeal(level, resident)) return false;
            task.putLong("anchor",home.pos.asLong());
            tags.put(EATING,task);
            ticket=MealReservations.request(level,resident,home.pos,task);
            if(!chooseMeal(level,data,home,resident,task,ticket))return false;
            pauseDelivery(resident);
            if(!ResidentialLadderRoute.leavingWorkplace(resident)){
                ResidentialLadderRoute.takeOverForDelivery(resident);
                resetWalk(resident);
            }
            resident.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.LOOK_TARGET);
        }else if(ticket==null){
            // Reloaded and legacy tasks rebuild live claims and must confirm a fresh bite.
            if(!reserveSunsetSearch(level))return true;
            ticket=MealReservations.request(level,resident,home.pos,task);
            task.putLong("anchor",home.pos.asLong());
            task.remove("bite_at");
            task.remove("unreachable");
            task.remove("block");
            task.remove("feet");
            if(!chooseMeal(level,data,home,resident,task,ticket))return false;
        }

        if(ResidentialLadderRoute.leavingWorkplace(resident)&&ResidentialLadderRoute.tick(level,resident,WALK_SPEED)){
            WALKS.remove(resident);
            return true;
        }
        if(ticket.plate==null){
            if(now%5==0&&reserveSunsetSearch(level)&&!chooseMeal(level,data,home,resident,task,ticket))return false;
            if(ticket.plate==null){
                var waiting=ticket.position;
                if(waiting!=null&&(!eligiblePosition(level,resident,waiting)
                        ||holdPosition(level,resident,waiting)<0&&walk(level,resident,waiting)<0)){
                    ticket.use(null,null);
                    task.remove("feet");
                    resetWalk(resident);
                }
                return true;
            }
        }
        var pos=ticket.plate;
        if(!home.contains(pos)||!level.hasChunkAt(pos)||!edible(level.getBlockState(pos)))
            return nextMeal(level,data,home,resident,task,ticket,false);
        var feet=ticket.position;
        if(!ticket.makingProgress(resident,now))return nextMeal(level,data,home,resident,task,ticket,true);
        int held=br.com.kraftcity.military.MilitaryMount.controlsResident(resident)
                ? 1 : holdPosition(level,resident,feet);
        if(held<1||!nearVisible(level,resident,pos)){
            task.remove("bite_at");
            if(held==0||held<0&&eligiblePosition(level,resident,feet)&&walk(level,resident,feet)==0)return true;
            var rejected=task.getListOrEmpty("unreachable_feet");
            rejected.add(net.minecraft.nbt.LongTag.valueOf(feet.asLong()));
            task.put("unreachable_feet",rejected);
            var alternative=mealApproach(level,home,resident,pos,rejected);
            if(alternative==null)return nextMeal(level,data,home,resident,task,ticket,true);
            setMealTarget(task,ticket,alternative);
            return true;
        }

        lookAtMeal(resident, pos);
        if (!task.contains("bite_at")) {
            FarmerLogistics.stopRoute(resident);
            resident.swing(InteractionHand.MAIN_HAND);
            task.putLong("bite_at", now + EAT_TICKS);
        } else if (now >= task.getLongOr("bite_at", 0L)) {
            var state = level.getBlockState(pos);
            var food = type(state);
            if (takePortion(level, pos, state)) {
                ticket.recordProgress(resident,now);
                ResidentHunger.feed(data, resident, food.residentNutrition());
                tags.putLong(PARTIAL_MEAL_UNTIL,now+3*SEARCH_INTERVAL);
                long dayTime=level.getDayTime();
                var station=EmploymentData.get(level).assigned(id);
                if(VillagerResidenceEvents.sunsetHours(dayTime)
                        ||Military.military(station)&&Military.restTransition(level,station))
                    tags.putLong(LAST_DUSK_MEAL,Math.floorDiv(dayTime,24_000));
                level.gameEvent(resident, GameEvent.EAT, pos);
                level.playSound(null, pos, SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, .8F, 1F);
                level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(food.particle)),
                        resident.getX(), resident.getEyeY() - .25, resident.getZ(), 6, .13, .08, .13, .02);
            }
            task.remove("bite_at");
            if (data.residentHunger(id) == ResidentHunger.MAX) {
                tags.remove(PARTIAL_MEAL_UNTIL);
                return finishMeal(level, data, resident, task);
            }
            if (!edible(level.getBlockState(pos))) return nextMeal(level,data,home,resident,task,ticket,false);
        }
        return true;
    }

    private static void setMealTarget(CompoundTag task,MealReservations.Ticket ticket,Target target) {
        ticket.use(target.block,target.feet);
        task.putBoolean("committed",true);
        task.putLong("block",target.block.asLong());
        task.putLong("feet",target.feet.asLong());
        task.remove("bite_at");
    }

    private static boolean nextMeal(ServerLevel level,ResidenceData data,ResidenceData.Home home,Villager resident,
                                    CompoundTag task,MealReservations.Ticket ticket,boolean unreachable) {
        if(unreachable){
            var failed=task.getListOrEmpty("unreachable");
            failed.add(net.minecraft.nbt.LongTag.valueOf(ticket.plate.asLong()));
            task.put("unreachable",failed);
        }
        if (ticket.plate != null) clearMealFocus(resident, ticket.plate);
        ticket.use(null,null);
        task.remove("block");
        task.remove("feet");
        task.remove("bite_at");
        resetWalk(resident);
        return chooseMeal(level,data,home,resident,task,ticket);
    }

    private static boolean finishMeal(ServerLevel level, ResidenceData data, Villager resident, CompoundTag task) {
        return finishMeal(level, data, resident, task, true);
    }

    static void releaseSatiatedMeal(ServerLevel level, Villager resident) {
        if (!eating(resident)) return;
        var data = ResidenceData.get(level);
        if (data.residentHunger(resident.getUUID()) < ResidentHunger.MAX) return;
        var tags = resident.getPersistentData();
        tags.remove(PARTIAL_MEAL_UNTIL);
        boolean mayResumeWork = safeToEat(level, resident)
                && !br.com.kraftcity.builder.BuilderSafety.evacuating(resident)
                && !br.com.kraftcity.employment.ResidentWaterEscape.active(resident)
                && !VillagerResidenceEvents.deliveringFragments(resident);
        finishMeal(level, data, resident, tags.getCompoundOrEmpty(EATING), mayResumeWork);
    }

    private static boolean finishMeal(ServerLevel level, ResidenceData data, Villager resident, CompoundTag task,
                                      boolean mayResumeWork) {
        var tags = resident.getPersistentData();
        int hunger = data.residentHunger(resident.getUUID());
        tags.remove("kraftcity_partial_meal_hunger");
        long now = level.getGameTime();
        int interval = hunger <= 1 ? 20 : SEARCH_INTERVAL;
        // Older saves can have a destination without the newer commitment flag.
        boolean hadDestination = task.getBooleanOr("committed", false) || task.contains("block") || task.contains("feet");
        NEXT_EAT_SEARCH.put(resident, hadDestination ? now+interval
                :nextSearch(now,interval,hunger<=1?5:20,resident.getUUID().hashCode()));
        releaseEating(resident, task, hadDestination && mayResumeWork);
        if (hadDestination && mayResumeWork) {
            if (EmploymentData.get(level).assigned(resident.getUUID()) != null)
                tags.putBoolean("KCIndustrialReturnToPost", true);
            br.com.kraftcity.industry.ProfessionalReturn.completedResidentialTrip(level,resident);
        }
        return false;
    }

    private static long nextSearch(long now,int interval,int spread,int phase){
        // After loading or a simultaneous request, phase the next search within its normal interval.
        return now+interval-Math.floorMod(now-phase,spread);
    }

    private static boolean foodBlock(BlockState state){
        return state.getBlock() instanceof IronPlateBlock||state.getBlock() instanceof SharedPlateBlock||state.is(Blocks.CAKE);
    }

    private static Food type(BlockState state) {
        if (state.is(Blocks.CAKE)) return Food.CAKE;
        if (state.is(ResidenciasDosAldeoes.BREAD_PLATE.get())) return Food.BREAD;
        if (state.is(ResidenciasDosAldeoes.ROAST_PLATE.get())) return Food.ROAST;
        return IronPlateBlock.food(state);
    }

    private static boolean edible(BlockState state) {
        return type(state) != Food.EMPTY;
    }

    static boolean takePortion(ServerLevel level, BlockPos pos, BlockState state) {
        if (!state.equals(level.getBlockState(pos))) return false;
        if (state.getBlock() instanceof IronPlateBlock) return IronPlateBlock.take(level, pos) != Food.EMPTY;
        if (state.getBlock() instanceof SharedPlateBlock) return SharedPlateBlock.takePortion(level, pos);
        if (!state.is(Blocks.CAKE)) return false;
        int bites = state.getValue(CakeBlock.BITES);
        if (bites == CakeBlock.MAX_BITES) return level.removeBlock(pos, false);
        return level.setBlock(pos, state.setValue(CakeBlock.BITES, bites + 1), Block.UPDATE_ALL);
    }

    public static boolean eating(Villager resident) {
        return resident.getPersistentData().contains(EATING);
    }

    private static boolean nearVisible(ServerLevel level, Villager resident, BlockPos pos) {
        return mealVisible(level,resident,resident.position(),pos);
    }

    private static Vec3 mealFocus(net.minecraft.world.level.Level level, BlockPos plate) {
        var state = level.getBlockState(plate);
        var center = Vec3.atCenterOf(plate);
        return state.getBlock() instanceof IronPlateBlock && state.getValue(IronPlateBlock.LOWER_SLAB)
                ? center.add(0, -.5, 0) : center;
    }

    private static boolean mealVisible(ServerLevel level,Villager resident,Vec3 feet,BlockPos plate) {
        var food=mealFocus(level,plate);
        if(feet.distanceToSqr(food)>4)return false;
        var hit=level.clip(new net.minecraft.world.level.ClipContext(feet.add(0,resident.getEyeHeight(),0),food,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,resident));
        return hit.getType()==net.minecraft.world.phys.HitResult.Type.MISS||hit.getBlockPos().equals(plate);
    }

    public static boolean seated(Villager resident){
        if(!(resident.level() instanceof ServerLevel level)||!eating(resident))return false;
        var ticket=MealReservations.current(level,resident);
        return ticket!=null&&ticket.plate!=null&&ticket.position!=null
                &&resident.distanceToSqr(standingAt(level,ticket.position))<.06;
    }

    static boolean leavingPlate(Villager resident) { return PLATE_EXITS.containsKey(resident); }

    public static boolean blocksMealStep(ServerLevel level,Villager resident,BlockPos pos){
        if (eating(resident) && MealReservations.positionTaken(level,resident,pos)) return true;
        return (foodBlock(level.getBlockState(pos)) || foodBlock(level.getBlockState(pos.below())))
                && br.com.kraftcity.employment.WorkerGates.manages(level,resident);
    }

    /** Recover a resident displaced onto a plate without claiming the neighboring diner's seat. */
    public static boolean stepOffPlate(ServerLevel level, Villager resident) {
        var station=EmploymentData.get(level).assigned(resident.getUUID());
        if (resident.isPassenger() || resident.isSleeping() || resident.isNoAi()
                || Military.military(station) && station.military.contains("target")
                || Employment.fleeing(resident)
                || br.com.kraftcity.military.Military.defendingDuringTravel(resident)
                || br.com.kraftcity.military.Military.defendingResidence(resident)) {
            PLATE_EXITS.remove(resident);
            return false;
        }
        var feet=resident.blockPosition();
        var plate=foodBlock(level.getBlockState(feet)) ? feet : feet.below();
        if (!foodBlock(level.getBlockState(plate)) || !br.com.kraftcity.employment.WorkerGates.manages(level,resident)) {
            PLATE_EXITS.remove(resident);
            return false;
        }
        var exit=PLATE_EXITS.get(resident);
        if (exit==null || !availablePlateExit(level,resident,exit)) {
            exit=null;
            for (var side:Direction.Plane.HORIZONTAL) {
                var around=plate.relative(side);
                for (int dy=-1;dy<=1;dy++) {
                    var step=around.offset(0,dy,0);
                    if (availablePlateExit(level,resident,step)
                            && (exit==null || step.distToCenterSqr(resident.position())<exit.distToCenterSqr(resident.position())))
                        exit=step;
                }
            }
            if (exit==null) {
                PLATE_EXITS.remove(resident);
                return false;
            }
            var interruptedMeal=eating(resident);
            pause(resident);
            if (interruptedMeal) resumeInterruptedMeal(level,resident);
            PLATE_EXITS.put(resident,exit);
            resident.getNavigation().stop();
            resident.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
        }
        var step=standingAt(level,exit);
        resident.getMoveControl().setWantedPosition(step.x,step.y,step.z,Employment.WALK_SPEED);
        return true;
    }

    private static boolean availablePlateExit(ServerLevel level,Villager resident,BlockPos feet) {
        if(!eligiblePosition(level,resident,feet)||!absentOtherVillager(level,resident,feet))return false;
        var destination=standingAt(level,feet);
        double difference=destination.y-resident.getY();
        // A full plate can sit up to half a block above its supporting block.
        return difference<=1 && difference>=-1.51
                && PLATE_EXITS.entrySet().stream().noneMatch(entry->entry.getKey()!=resident && entry.getValue().equals(feet));
    }

    static void releaseMealPosition(ServerLevel level,Villager resident){
        MealReservations.release(level,resident);
        WALKS.remove(resident);
    }

    // -1 requires a path, 0 is centering on arrival, 1 has settled.
    private static int holdPosition(ServerLevel level,Villager resident,BlockPos pos){
        if(!eligiblePosition(level,resident,pos))return -1;
        var destination=standingAt(level,pos);
        var delta=destination.subtract(resident.position());
        if(Math.abs(delta.y)>.13||delta.horizontalDistanceSqr()>.35)return -1;
        resident.getNavigation().stop();
        if(delta.horizontalDistanceSqr()>.0016){
            var step=delta.multiply(1,0,1);
            if (!resident.blockPosition().atY(pos.getY()).equals(pos)
                    && level.getBlockCollisions(resident, resident.getBoundingBox().expandTowards(step)).iterator().hasNext())
                return -1;
            var before=resident.position();
            resident.move(net.minecraft.world.entity.MoverType.SELF,step.normalize().scale(Math.min(.11,step.length())));
            if(resident.position().distanceToSqr(before)<.0001)return -1;
        }
        resident.setDeltaMovement(0,resident.getDeltaMovement().y,0);
        return resident.distanceToSqr(destination)<.025?1:0;
    }

    private static void lookAtMeal(Villager villager, BlockPos pos) {
        var point = mealFocus(villager.level(), pos);
        float yaw=(float)Math.toDegrees(Math.atan2(villager.getX()-point.x,point.z-villager.getZ()));
        villager.setYRot(yaw);
        villager.setYBodyRot(yaw);
        villager.setYHeadRot(yaw);
        villager.getLookControl().setLookAt(point.x, point.y, point.z);
    }

    private static boolean militaryAllowed(ServerLevel level, Villager resident, BlockPos pos) {
        var station = EmploymentData.get(level).assigned(resident.getUUID());
        return eating(resident)||!Military.military(station)||Military.areaBounds(station.pos).contains(Vec3.atCenterOf(pos));
    }

    private static Predicate<BlockPos> deliveryBounds(ServerLevel level,Villager resident){
        var station=EmploymentData.get(level).assigned(resident.getUUID());
        if(!Military.military(station))return pos->true;
        var area=Military.areaBounds(station.pos);
        return pos->area.contains(Vec3.atCenterOf(pos));
    }

    private static int walk(ServerLevel level,Villager resident,BlockPos feet) {
        if(!militaryAllowed(level,resident,feet))return -1;
        boolean dining=eating(resident);
        if(dining&&ResidentialLadderRoute.tickDelivery(level,resident,WALK_SPEED)){
            WALKS.remove(resident);
            return 0;
        }
        boolean safeRoute=dining?needsVerticalFoodRoute(level,resident,feet)||needsLongFoodRoute(resident,feet)
                :resident.getPersistentData().contains(DELIVERY);
        var destination=Vec3.atBottomCenterOf(feet);
        if(eating(resident))destination=new Vec3(destination.x,
                net.minecraft.world.level.pathfinder.WalkNodeEvaluator.getFloorLevel(level,feet),destination.z);
        double remaining=resident.distanceToSqr(destination);
        if(remaining<.35&&(!eating(resident)||resident.blockPosition().atY(feet.getY()).equals(feet))){
            WALKS.remove(resident);
            return 1;
        }
        var navigation=resident.getNavigation();
        long now=level.getGameTime();
        var walk=WALKS.get(resident);
        if(walk==null||!feet.equals(walk.target)){
            walk=new Walk(feet,null,remaining,now,0,null,-1);
            WALKS.put(resident,walk);
        }
        // The final ladder step can leave a resident briefly airborne at the landing.
        if(!resident.onGround()
                &&!(level.getBlockState(resident.blockPosition()).getBlock() instanceof net.minecraft.world.level.block.LadderBlock)){
            ResidentialLadderRoute.confirmFooting(resident);
            if(!resident.onGround()&&now-walk.lastProgress<20)return 0;
        }
        if(walk.detour!=null){
            double detourDistance=resident.distanceToSqr(Vec3.atBottomCenterOf(walk.detour));
            if(detourDistance<.4||navigation.isDone()){
                navigation.stop();
                walk=new Walk(feet,null,remaining,now,walk.retries,null,-1);
                WALKS.put(resident,walk);
            }else if(now-walk.lastProgress<65)return 0;
            else{
                navigation.stop();
                walk=new Walk(feet,null,remaining,now-45,walk.retries,null,-1);
                WALKS.put(resident,walk);
            }
        }
        var active=navigation.getPath();
        int node=active==null?-1:active.getNextNodeIndex();
        if(Math.sqrt(remaining)+.3<Math.sqrt(walk.remaining)||safeRoute&&active==walk.path&&node>walk.node){
            walk=new Walk(feet,null,remaining,now,0,active,node);
            WALKS.put(resident,walk);
        }
        if(now-walk.lastProgress>=45){
            navigation.stop();
            if(walk.retries>=3)return -1;
            var detour=sideStep(level,resident,feet,remaining,now,walk.retries+1);
            if(detour!=null)return 0;
            WALKS.put(resident,new Walk(feet,null,remaining,now,walk.retries+1,null,-1));
        }
        if(navigation.isDone()||!feet.equals(navigation.getTargetPos())){
            if(!BakerWork.withLongPathSearch(resident,()->startWalk(level,resident,feet,safeRoute)))return -1;
            var path=navigation.getPath();
            if(safeRoute&&path!=null&&feet.equals(path.getTarget())){
                var previous=WALKS.get(resident);
                WALKS.put(resident,new Walk(feet,null,previous.remaining,previous.lastProgress,previous.retries,
                        path,path.getNextNodeIndex()));
            }
        }
        return 0;
    }

    private static boolean startWalk(ServerLevel level,Villager resident,BlockPos feet,boolean safeRoute){
        var path=ResidentWorkplaceRoutes.planResidentialApproach(resident,feet);
        if(!safeRoute)return startRoute(level,resident,path);
        Predicate<BlockPos> bounds=eating(resident)?pos->true:deliveryBounds(level,resident);
        if(completeFoodPath(resident,path,bounds)&&startRoute(level,resident,path))return true;
        if((!eating(resident)||needsVerticalFoodRoute(level,resident,feet))
                &&ResidentialLadderRoute.startDelivery(level,resident,feet,WALK_SPEED,bounds))return true;
        if(differentFloor(resident,feet)||needsLongFoodRoute(resident,feet)){
            var longPath=longFoodPath(resident,feet);
            return completeFoodPath(resident,longPath,bounds)&&startRoute(level,resident,longPath);
        }
        return path!=null&&safeFoodPath(resident,path,bounds)&&startRoute(level,resident,path);
    }

    private static BlockPos sideStep(ServerLevel level,Villager resident,BlockPos target,double remaining,long now,int retries){
        var from=resident.blockPosition();
        var forward=Direction.getApproximateNearest(target.getX()-from.getX(),0,target.getZ()-from.getZ());
        if(forward.getAxis().isVertical())return null;
        var left=forward.getClockWise();
        for(var direction:List.of(left,left.getOpposite(),forward.getOpposite())){
            var side=from.relative(direction,2);
            if(!militaryAllowed(level,resident,side)||!level.hasChunkAt(side)
                    ||!net.minecraft.world.level.block.Block.canSupportCenter(level,side.below(),Direction.UP))continue;
            var space=resident.getBoundingBox().move(Vec3.atBottomCenterOf(side).subtract(resident.position()));
            if(!level.noCollision(resident,space)||!level.getEntitiesOfClass(Villager.class,space,other->other!=resident).isEmpty())continue;
            WALKS.put(resident,new Walk(target,side,remaining,now,retries,null,-1));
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
        var tags = resident.getPersistentData();
        if (!tags.contains(EATING)) return;
        releaseEating(resident, tags.getCompoundOrEmpty(EATING), true);
    }

    private static void releaseEating(Villager resident, CompoundTag task, boolean stopMovement) {
        resident.getPersistentData().remove(EATING);
        if (resident.level() instanceof ServerLevel level) releaseMealPosition(level, resident);
        if (task.contains("block")) clearMealFocus(resident, BlockPos.of(task.getLongOr("block", 0L)));
        if (stopMovement) resetWalk(resident);
    }

    private static void clearMealFocus(Villager resident, BlockPos plate) {
        var brain = resident.getBrain();
        var memory = net.minecraft.world.entity.ai.memory.MemoryModuleType.LOOK_TARGET;
        if (brain.getMemory(memory).orElse(null) instanceof net.minecraft.world.entity.ai.behavior.BlockPosTracker target
                && plate.equals(target.currentBlockPosition())) brain.eraseMemory(memory);
        var look = resident.getLookControl();
        var point = mealFocus(resident.level(), plate);
        if (look.isLookingAtTarget() && new net.minecraft.world.phys.Vec3(look.getWantedX(), look.getWantedY(), look.getWantedZ()).equals(point)
                && look instanceof br.com.residenciasaldeoes.mixin.MealLookControlAccessor reset) {
            reset.kraftcity$setLookAtCooldown(0);
        }
    }

    private static void resetWalk(Villager resident) {
        WALKS.remove(resident);
        ResidentialLadderRoute.cancelDelivery(resident);
        if(!br.com.kraftcity.employment.Employment.fleeing(resident))FarmerLogistics.stopRoute(resident);
    }

    private static void pauseDelivery(Villager resident) {
        var tags=resident.getPersistentData();
        if(tags.contains(DELIVERY)&&!tags.getCompoundOrEmpty(DELIVERY).getBooleanOr("paused", false)){
            tags.getCompoundOrEmpty(DELIVERY).putBoolean("paused",true);
            ResidentialLadderRoute.cancelDelivery(resident);
            WALKS.remove(resident);
            if(!tags.contains(EATING)&&!br.com.kraftcity.employment.Employment.fleeing(resident))
                FarmerLogistics.stopRoute(resident);
        }
    }

    public static void pause(Villager resident) {
        pauseDelivery(resident);
        stopEating(resident);
    }

    public static boolean mealInProgress(ServerLevel level, Villager resident) {
        return eating(resident) || resident.getPersistentData().getLongOr(PARTIAL_MEAL_UNTIL, 0L) > level.getGameTime();
    }

    public static void resumeInterruptedMeal(ServerLevel level, Villager resident) {
        if (ResidenceData.get(level).residentHunger(resident.getUUID()) >= ResidentHunger.MAX) return;
        resident.getPersistentData().putLong(PARTIAL_MEAL_UNTIL, level.getGameTime() + 3 * SEARCH_INTERVAL);
        NEXT_EAT_SEARCH.remove(resident);
    }

    public static void cancel(ServerLevel level, Villager resident) {
        var job = resident.getPersistentData().getCompoundOrEmpty(DELIVERY);
        saveCargo(resident,job);
        var tags=resident.getPersistentData();
        var stock=tags.getCompoundOrEmpty(READY_CARGO);
        for(var meal:MENU)for(var entry:stock.getListOrEmpty(meal.name()))
            resident.spawnAtLocation((net.minecraft.server.level.ServerLevel)resident.level(),br.com.kraftcity.persistence.ItemStackNbt.read((CompoundTag)entry));
        tags.remove(READY_CARGO);
        tags.remove(PARTIAL_MEAL_UNTIL);
        stopEating(resident);
        finish(level, resident);
    }

    private static void finish(ServerLevel level, Villager resident) {
        var tags = resident.getPersistentData();
        if (!tags.contains(DELIVERY)) return;
        var job = tags.getCompoundOrEmpty(DELIVERY);
        var data = ResidenceData.get(level);
        var home = data.home(level, BlockPos.of(job.getLongOr("anchor", 0L)));
        if (home != null && resident.getUUID().equals(home.mealCourier)) {
            home.mealCourier = null;
            data.setDirty();
        }
        tags.remove(DELIVERY);
        STARTED_DELIVERIES.remove(resident);
        ResidentialLadderRoute.cancelDelivery(resident);
        WALKS.remove(resident);
        FarmerLogistics.stopRoute(resident);
        br.com.kraftcity.industry.ProfessionalReturn.completedResidentialTrip(level,resident);
    }

    private ResidentialMeals() {}
}
