package br.com.residenciasaldeoes;

import br.com.kraftcity.commerce.BakerWork;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.ResidentWorkplaceRoutes;
import br.com.kraftcity.industry.FarmerLogistics;
import br.com.kraftcity.logistics.DiscardBinding;
import br.com.kraftcity.logistics.DiscardChests;
import br.com.kraftcity.logistics.DiscardLids;
import br.com.kraftcity.logistics.ProfessionalSupply;
import br.com.kraftcity.military.Military;
import com.mojang.authlib.GameProfile;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.block.IronPlateBlock;
import br.com.residenciasaldeoes.block.IronPlateBlock.Food;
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
    private static final String LAST_DUSK_MEAL = "kraftcity_last_dusk_meal";
    private static final String LAST_PARTIAL_MEAL = "kraftcity_partial_meal_hunger";
    private static final String READY_CARGO = "kraftcity_residential_meal_stock";
    private static final WeakHashMap<ResidenceData.Home, Long> NEXT_DELIVERY_SEARCH = new WeakHashMap<>();
    private static final WeakHashMap<Villager, Long> NEXT_COURIER = new WeakHashMap<>();
    private static final double WALK_SPEED = 0.5;
    private static final WeakHashMap<Villager, Long> NEXT_EAT_SEARCH = new WeakHashMap<>();
    private static final WeakHashMap<Villager, Walk> WALKS = new WeakHashMap<>();
    private record Walk(BlockPos target,BlockPos detour,double remaining,long lastProgress,int retries) {}

    private static final List<Food> MENU = List.of(Food.BREAD, Food.ROAST, Food.CAKE);
    private record Source(EmploymentData.Station station, BlockPos chest, int count) {}
    private record Target(BlockPos block, BlockPos feet) {}
    private record Order(Food food, Source source, Target plate, BlockPos chestApproach) {}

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
            return deliver(level,home,resident,job);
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
                &&!br.com.kraftcity.employment.Employment.fleeing(resident)&&!hostileNearby(resident)&&resident.getTarget()==null;
    }

    private static boolean safeMilitaryMeal(ServerLevel level,Villager resident) {
        var station=EmploymentData.get(level).assigned(resident.getUUID());
        return Military.military(station) && Military.mealIsSafe(level, station, resident);
    }

    private static boolean allowed(ServerLevel level,Villager resident) {
        return safeToEat(level,resident)&&VillagerResidenceEvents.civilianWorkHours(level.getDayTime())
                &&!level.isThundering()&&VillagerResidenceEvents.eligibleCourier(level,resident)
                &&(!Military.isSoldier(resident)||safeMilitaryMeal(level,resident));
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
            job.putString("meal",order.food.name());
            job.putLong("table",order.plate.block.asLong());
            job.putLong("started",now);
            var stock=candidate.getPersistentData().getCompound(READY_CARGO);
            if(stock.contains(order.food.name())){
                job.put("cargo",stock.getList(order.food.name(),Tag.TAG_COMPOUND).copy());
                stock.remove(order.food.name());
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

    private static Order plan(ServerLevel level, ResidenceData.Home home, Villager resident) {
        var suppliers = new EnumMap<Food, List<Source>>(Food.class);
        var plates = tablePositions(home).stream().filter(pos -> isPlate(level, home, pos))
                .sorted(Comparator.comparingInt(pos -> IronPlateBlock.food(level.getBlockState(pos)) == Food.EMPTY ? 1 : 0))
                .toList();
        for (var pos : plates) {
            var food = targetFood(level, home, pos);
            if (food == Food.EMPTY || IronPlateBlock.needed(level.getBlockState(pos), food) == 0
                    || !militaryAllowed(level, resident, pos)) continue;
            var feet = VillagerResidenceEvents.findApproach(level, pos, resident, home::contains);
            if (feet == null) continue;
            var plate = new Target(pos, feet);
            var stock = resident.getPersistentData().getCompound(READY_CARGO).getList(food.name(), Tag.TAG_COMPOUND);
            if (count(stock) > 0) return new Order(food, null, plate, null);
            for (var source : suppliers.computeIfAbsent(food, type -> sources(level, home, resident, type))) {
                var route = sourceApproach(level, resident, source.chest);
                if (route != null) return new Order(food, source, plate, route);
            }
        }
        return null;
    }

    private static List<Source> sources(ServerLevel level, ResidenceData.Home home, Villager resident, Food food) {
        var sources = new ArrayList<Source>();
        for (var source : ProfessionalSupply.sources(level, home.pos, null, post -> post.profession == food.supplier)) {
            var pos = source.pos();
            if (!militaryAllowed(level, resident, pos)) continue;
            int count = 0;
            for (var side : Direction.values()) {
                count = Math.max(count, available(level, inventory(level, resident, source.station(), pos, side), food));
            }
            if (count == 0) continue;
            if (sources.stream().anyMatch(other -> DiscardChests.sameFreightInventory(level, source.station(), other.chest, pos))) continue;
            sources.add(new Source(source.station(), pos, count));
        }
        return sources;
    }

    private static boolean validSource(ServerLevel level, EmploymentData.Station station, BlockPos pos) {
        return station != null && ProfessionalSupply.valid(level, new ProfessionalSupply.Source(station, pos));
    }

    private static BlockPos sourceApproach(ServerLevel level, Villager resident, BlockPos chest) {
        return BakerWork.withLongPathSearch(resident, () -> VillagerResidenceEvents.findApproach(level, chest, resident,
                pos -> militaryAllowed(level, resident, pos), false));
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
        for (int slot = 0; slot < inventory.getSlots() && count < IronPlateBlock.CAPACITY; slot++) {
            var stack = inventory.extractItem(slot, IronPlateBlock.CAPACITY - count, true);
            if (food.accepts(level, stack)) count += stack.getCount();
        }
        return count;
    }

    private static boolean deliver(ServerLevel level, ResidenceData.Home home,
                                   Villager resident, CompoundTag job) {
        var food = Food.valueOf(job.getString("meal"));
        var plate = BlockPos.of(job.getLong("table"));
        int needed = isPlate(level, home, plate) && targetFood(level, home, plate) == food
                ? IronPlateBlock.needed(level.getBlockState(plate), food) : 0;
        if (needed == 0) {
            defer(level, resident, job);
            return false;
        }
        if (cargoCount(job) >= needed || job.getBoolean("returning")) return returnToPlate(level, home, resident, job, food);

        var pos = BlockPos.of(job.getLong("chest"));
        var source = job.hasUUID("source") ? EmploymentData.get(level).station(job.getUUID("source")) : null;
        if (validSource(level, source, pos) && source.profession == food.supplier && ProfessionalSupply.withinRange(home.pos, pos)) {
            if (DiscardLids.accessible(level, resident, pos)) {
                var handler = inventory(level, resident, source, pos, DiscardChests.interactionSide(pos, resident));
                if (available(level, handler, food) > 0 && approvesChest(level, resident, pos)
                        && validSource(level, source, pos)) {
                    DiscardLids.afterApproval(level, level.getBlockEntity(pos), resident);
                    handler = inventory(level, resident, source, pos, DiscardChests.interactionSide(pos, resident));
                    extract(level, resident, handler, food, job, needed);
                    if (cargoCount(job) >= needed) return returnToPlate(level, home, resident, job, food);
                }
            } else if (walk(level, resident, BlockPos.of(job.getLong("feet"))) == 0) return true;
        }
        for (var candidate : sources(level, home, resident, food)) {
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
        if (!job.getBoolean("returning")) {
            job.putBoolean("returning", true);
            FarmerLogistics.stopRoute(resident);
        }
        return place(level, home, resident, job, food);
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

    private static void extract(ServerLevel level, Villager resident, IItemHandler source, Food food, CompoundTag job, int needed) {
        if (source == null) return;
        var cargo = job.getList("cargo", Tag.TAG_COMPOUND);
        int missing = needed - cargoCount(job);
        for (int slot = 0; slot < source.getSlots() && missing > 0; slot++) {
            var expected = source.extractItem(slot, missing, true).copy();
            if (!food.accepts(level, expected)) continue;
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

    private static boolean place(ServerLevel level, ResidenceData.Home home, Villager resident, CompoundTag job, Food food) {
        var pos = BlockPos.of(job.getLong("table"));
        if (!job.contains("placement_feet")) {
            var feet = VillagerResidenceEvents.findApproach(level, pos, resident, home::contains);
            if (feet == null) {
                defer(level, resident, job);
                return false;
            }
            job.putLong("placement_feet", feet.asLong());
            job.putLong("feet", feet.asLong());
        }
        var feet = BlockPos.of(job.getLong("placement_feet"));
        if (!nearVisible(level, resident, pos)) {
            if (walk(level, resident, feet) == 0) return true;
            defer(level, resident, job);
            return false;
        }
        var actor = FakePlayerFactory.get(level, new GameProfile(resident.getUUID(), "KraftCityCourier"));
        actor.setPos(resident.position());
        var interaction = ForgeHooks.onRightClickBlock(actor, InteractionHand.MAIN_HAND, pos,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        if (interaction.isCanceled() || interaction.getUseBlock() == Event.Result.DENY || !level.mayInteract(actor, pos)
                || !isPlate(level, home, pos) || targetFood(level, home, pos) != food) {
            defer(level, resident, job);
            return false;
        }
        int moved = IronPlateBlock.add(level, pos, food, cargoCount(job));
        if (moved == 0) {
            defer(level, resident, job);
            return false;
        }
        var cargo = job.getList("cargo", Tag.TAG_COMPOUND);
        while (moved > 0) {
            var stack = ItemStack.of(cargo.getCompound(0));
            int used = Math.min(moved, stack.getCount());
            moved -= used;
            stack.shrink(used);
            if (stack.isEmpty()) cargo.remove(0);
            else cargo.set(0, stack.save(new CompoundTag()));
        }
        saveCargo(resident, job);
        resident.swing(InteractionHand.MAIN_HAND);
        level.gameEvent(resident, GameEvent.BLOCK_CHANGE, pos);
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

    private static Food targetFood(ServerLevel level, ResidenceData.Home home, BlockPos pos) {
        var existing = IronPlateBlock.food(level.getBlockState(pos));
        if (existing != Food.EMPTY) return existing;
        int index = home.mealTables.getInt(Long.toString(pos.asLong())) - 1;
        return index >= 0 && index < MENU.size() ? MENU.get(index) : Food.EMPTY;
    }

    private static boolean isPlate(ServerLevel level, ResidenceData.Home home, BlockPos pos) {
        return home.contains(pos) && level.hasChunkAt(pos)
                && level.getBlockState(pos).is(ResidenciasDosAldeoes.IRON_PLATE.get());
    }

    private static void updateTables(ServerLevel level, ResidenceData data, ResidenceData.Home home) {
        var tables = home.mealTables;
        boolean changed = !tables.getBoolean("iron_plates");
        if (changed) {
            for (var key : List.copyOf(tables.getAllKeys())) tables.remove(key);
            tables.putBoolean("iron_plates", true);
        }
        var positions = new java.util.HashSet<String>();
        int next = tables.getInt("next");
        for (var pos : tablePositions(home)) {
            String key = Long.toString(pos.asLong());
            if (!level.hasChunkAt(pos)) {
                positions.add(key);
                continue;
            }
            if (!isPlate(level, home, pos)) continue;
            positions.add(key);
            if (tables.contains(key)) continue;
            tables.putInt(key, next + 1);
            next = (next + 1) % MENU.size();
            changed = true;
        }
        for (var key : List.copyOf(tables.getAllKeys())) {
            if (!key.equals("next") && !key.equals("iron_plates") && !positions.contains(key)) {
                tables.remove(key);
                changed = true;
            }
        }
        if (changed) {
            tables.putInt("next", next);
            data.setDirty();
        }
    }

    private static Target nearestFood(ServerLevel level, ResidenceData.Home home, Villager resident, ListTag excluded) {
        Military.prepareMealNavigation(resident);
        var food = new ArrayList<BlockPos>();
        int radius = home.size / 2;
        for (var pos : BlockPos.betweenClosed(home.pos.offset(-radius, 1, -radius), home.pos.offset(radius, home.size, radius))) {
            if (level.hasChunkAt(pos) && edible(level.getBlockState(pos))) food.add(pos.immutable());
        }
        food.sort(Comparator.<BlockPos>comparingDouble(pos -> pos.distToCenterSqr(resident.position())).thenComparing(Comparator.naturalOrder()));
        for (var pos : food) {
            if (excluded != null && excluded.contains(net.minecraft.nbt.LongTag.valueOf(pos.asLong()))) continue;
            var target=mealApproach(level,home,resident,pos,new ListTag());
            if(target!=null)return target;
        }
        return null;
    }

    private static Target mealApproach(ServerLevel level,ResidenceData.Home home,Villager resident,BlockPos plate,ListTag rejected) {
        if(home.contains(resident.blockPosition())&&nearVisible(level,resident,plate))return new Target(plate,resident.blockPosition());
        var feet=BakerWork.withLongPathSearch(resident,()->VillagerResidenceEvents.findApproach(level,plate,resident,candidate->{
            if(!home.contains(candidate)||rejected.contains(net.minecraft.nbt.LongTag.valueOf(candidate.asLong())))return false;
            var standing=Vec3.atBottomCenterOf(candidate);
            double floor=net.minecraft.world.level.pathfinder.WalkNodeEvaluator.getFloorLevel(level,candidate);
            return mealVisible(level,resident,new Vec3(standing.x,floor,standing.z),plate);
        },false));
        return feet==null?null:new Target(plate,feet);
    }

    private static boolean eat(ServerLevel level, ResidenceData data, ResidenceData.Home home, Villager resident) {
        var tags = resident.getPersistentData();
        var task = tags.getCompound(EATING);
        var id = resident.getUUID();
        int hunger = data.residentHunger(id);
        long now = level.getGameTime();
        if (hunger >= ResidentHunger.MAX) {
            if(tags.contains(EATING))return finishMeal(level,data,resident,task);
            return false;
        }
        if(task.contains("anchor")&&task.getLong("anchor")!=home.pos.asLong()){
            stopEating(resident);
            return false;
        }
        if (!tags.contains(EATING)) {
            long day = Math.floorDiv(level.getDayTime(), 24_000);
            boolean dusk = !VillagerResidenceEvents.civilianWorkHours(level.getDayTime());
            boolean duskVisit = dusk && (!tags.contains(LAST_DUSK_MEAL) || tags.getLong(LAST_DUSK_MEAL) != day);
            boolean critical = ResidentHunger.critical(level, resident);
            if (!duskVisit && !critical && (hunger > ResidentHunger.MEAL_THRESHOLD
                    || tags.contains(LAST_PARTIAL_MEAL) && hunger >= tags.getInt(LAST_PARTIAL_MEAL))) return false;
            if (now < NEXT_EAT_SEARCH.getOrDefault(resident, 0L)) return false;
            NEXT_EAT_SEARCH.put(resident, now + (critical ? 20 : SEARCH_INTERVAL));
            if (Military.isSoldier(resident) && !safeMilitaryMeal(level, resident)) return false;
            var target = nearestFood(level, home, resident, null);
            if (target == null) return false;
            if (duskVisit) tags.putLong(LAST_DUSK_MEAL, day);
            setMealTarget(task, target);
            tags.put(EATING, task);
            FarmerLogistics.stopRoute(resident);
        }
        task.putLong("anchor",home.pos.asLong());
        var pos = BlockPos.of(task.getLong("block"));
        if (!home.contains(pos) || !level.hasChunkAt(pos) || !edible(level.getBlockState(pos)))
            return nextMeal(level, data, home, resident, task, pos);
        if (!home.contains(resident.blockPosition()) || !nearVisible(level, resident, pos)) {
            task.remove("bite_at");
            var feet=BlockPos.of(task.getLong("feet"));
            if(walk(level,resident,feet)==0)return true;
            var rejected=task.getList("unreachable_feet",Tag.TAG_LONG);
            rejected.add(net.minecraft.nbt.LongTag.valueOf(feet.asLong()));
            task.put("unreachable_feet",rejected);
            var alternative=mealApproach(level,home,resident,pos,rejected);
            if(alternative==null)return nextMeal(level,data,home,resident,task,pos);
            setMealTarget(task,alternative);
            resetWalk(resident);
            return true;
        }

        lookAtMeal(resident, pos);
        if (!task.contains("bite_at")) {
            FarmerLogistics.stopRoute(resident);
            resident.swing(InteractionHand.MAIN_HAND);
            task.putLong("bite_at", now + EAT_TICKS);
        } else if (now >= task.getLong("bite_at")) {
            var state = level.getBlockState(pos);
            var food = type(state);
            if (takePortion(level, pos, state)) {
                ResidentHunger.feed(data, resident, food.nutrition);
                task.putBoolean("ate", true);
                level.gameEvent(resident, GameEvent.EAT, pos);
                level.playSound(null, pos, SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, .8F, 1F);
                level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(food.particle)),
                        resident.getX(), resident.getEyeY() - .25, resident.getZ(), 6, .13, .08, .13, .02);
            }
            task.remove("bite_at");
            if (data.residentHunger(id) == ResidentHunger.MAX) return finishMeal(level, data, resident, task);
            if (!edible(level.getBlockState(pos))) return nextMeal(level, data, home, resident, task, pos);
        }
        return true;
    }

    private static void setMealTarget(CompoundTag task, Target target) {
        task.putLong("block", target.block.asLong());
        task.putLong("feet", target.feet.asLong());
        task.remove("bite_at");
    }

    private static boolean nextMeal(ServerLevel level, ResidenceData data, ResidenceData.Home home,
                                    Villager resident, CompoundTag task, BlockPos previous) {
        var failed = task.getList("unreachable", Tag.TAG_LONG);
        if (level.hasChunkAt(previous)&&edible(level.getBlockState(previous))) {
            failed.add(net.minecraft.nbt.LongTag.valueOf(previous.asLong()));
            task.put("unreachable", failed);
        }
        var target = nearestFood(level, home, resident, failed);
        if (target == null) return finishMeal(level, data, resident, task);
        task.remove("unreachable_feet");
        setMealTarget(task, target);
        resetWalk(resident);
        return true;
    }

    private static boolean finishMeal(ServerLevel level, ResidenceData data, Villager resident, CompoundTag task) {
        var tags = resident.getPersistentData();
        int hunger = data.residentHunger(resident.getUUID());
        if (hunger == ResidentHunger.MAX) tags.remove(LAST_PARTIAL_MEAL);
        else if (task.getBoolean("ate")) tags.putInt(LAST_PARTIAL_MEAL, hunger);
        NEXT_EAT_SEARCH.put(resident, level.getGameTime() + (hunger <= 1 ? 20 : SEARCH_INTERVAL));
        stopEating(resident);
        resident.getPersistentData().putBoolean("KCIndustrialReturnToPost",true);
        Military.returnFromMeal(level, resident);
        return false;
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

    private static boolean mealVisible(ServerLevel level,Villager resident,Vec3 feet,BlockPos plate) {
        var food=Vec3.atCenterOf(plate);
        if(feet.distanceToSqr(food)>4)return false;
        var hit=level.clip(new net.minecraft.world.level.ClipContext(feet.add(0,resident.getEyeHeight(),0),food,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,resident));
        return hit.getType()==net.minecraft.world.phys.HitResult.Type.MISS||hit.getBlockPos().equals(plate);
    }

    private static void lookAtMeal(Villager villager, BlockPos pos) {
        var point = Vec3.atCenterOf(pos);
        villager.getLookControl().setLookAt(point.x, point.y, point.z);
    }

    private static boolean militaryAllowed(ServerLevel level, Villager resident, BlockPos pos) {
        var station = EmploymentData.get(level).assigned(resident.getUUID());
        return eating(resident)||!Military.military(station)||Military.areaBounds(station.pos).contains(Vec3.atCenterOf(pos));
    }

    private static int walk(ServerLevel level,Villager resident,BlockPos feet) {
        if(!militaryAllowed(level,resident,feet))return -1;
        var destination=Vec3.atBottomCenterOf(feet);
        if(eating(resident))destination=new Vec3(destination.x,
                net.minecraft.world.level.pathfinder.WalkNodeEvaluator.getFloorLevel(level,feet),destination.z);
        double remaining=resident.distanceToSqr(destination);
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
            if(BakerWork.withLongPathSearch(resident, () -> startRoute(level,resident,
                    ResidentWorkplaceRoutes.planResidentialApproach(resident,feet)) ? 0 : -1) < 0) return -1;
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
        resetWalk(resident);
    }

    private static void resetWalk(Villager resident) {
        WALKS.remove(resident);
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
        for(var meal:MENU)for(var entry:stock.getList(meal.name(),Tag.TAG_COMPOUND))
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
