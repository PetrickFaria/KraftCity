package br.com.kraftcity.commerce;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkplaceVisits;
import br.com.kraftcity.industry.FarmerLogistics;
import br.com.kraftcity.industry.IndustrialIdle;
import br.com.kraftcity.industry.IndustrialWork;
import br.com.kraftcity.logistics.DiscardBinding;
import br.com.kraftcity.logistics.DiscardChests;
import java.util.Comparator;
import java.util.WeakHashMap;
import java.util.function.IntSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;
import net.minecraftforge.items.wrapper.InvWrapper;

public final class BakerWork {
    private static final String QUOTA = "KraftCityBakerQuota";
    private static final String BATCH = "baker_batch";
    private static final WeakHashMap<Villager, Source> ROUTE = new WeakHashMap<>();
    private static final WeakHashMap<Villager, Detour> DETOURS = new WeakHashMap<>();
    private static final String RETURN = "baker_return";
    private static final int RETRY_TICKS = 40;
    private static final int SUPPLY_RANGE = 100;
    private static final double ROUTE_RANGE = SUPPLY_RANGE + 28;
    private static final WeakHashMap<Villager, Long> NEXT_SCAN = new WeakHashMap<>();
    private static final java.util.Set<Villager> TAKING = new java.util.HashSet<>();

    public static final int AREA_SIZE = 9;

    public static net.minecraft.world.phys.AABB area(BlockPos post) {
        int radius = AREA_SIZE / 2;
        return new net.minecraft.world.phys.AABB(post.offset(-radius, 1, -radius),
                post.offset(radius + 1, AREA_SIZE + 1, radius + 1));
    }

    private BakerWork() {}

    public static int wheatLimit(int level) {
        return 15 * Math.max(1, Math.min(5, level));
    }

    private static long day(ServerLevel level) {
        // Commercial work starts again at tick 23000, ahead of the vanilla day boundary.
        return Math.floorDiv(level.getDayTime(), 24000) + (Math.floorMod(level.getDayTime(), 24000) >= 23000 ? 1 : 0);
    }

    private static CompoundTag quota(ServerLevel level, Villager worker) {
        var saved = worker.getPersistentData().getCompound(QUOTA);
        return saved.contains("day") && saved.getLong("day") >= day(level) ? saved : new CompoundTag();
    }

    public static int collected(ServerLevel level, Villager worker) {
        return quota(level, worker).getInt("wheat");
    }

    private static void increment(ServerLevel level, Villager worker, String key, int count) {
        var data = quota(level, worker);
        data.putLong("day", Math.max(day(level), data.contains("day") ? data.getLong("day") : Long.MIN_VALUE));
        data.putInt(key, data.getInt(key) + count);
        worker.getPersistentData().put(QUOTA, data);
    }

    static void recordBread(ServerLevel level, Villager worker) {
        increment(level, worker, "bread", 1);
    }

    static boolean atPost(ServerLevel level, EmploymentData.Station station, Villager worker) {
        var feet = station.pos.above();
        if (!level.hasChunkAt(feet.above()) || !(level.getBlockEntity(station.pos) instanceof WorkBlockEntity post)
                || !station.id.equals(post.identity())
                || !level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                || !level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()) return false;
        if (!worker.blockPosition().equals(feet) || Math.abs(worker.getY() - feet.getY()) > .125) {
            withLongPathSearch(worker, () -> approachTarget(level,worker,feet,
                    () -> FarmerLogistics.approachWalkableCell(level,worker,feet)));
            return false;
        }
        DETOURS.remove(worker);
        worker.getNavigation().stop();
        worker.getMoveControl().setWantedPosition(worker.getX(), worker.getY(), worker.getZ(), 0);
        worker.setDeltaMovement(0, worker.getDeltaMovement().y, 0);
        return true;
    }

    private record Detour(BlockPos destination, BlockPos side, BlockPos ahead) {}

    private static int approachTarget(ServerLevel level, Villager worker, BlockPos destination, IntSupplier route) {
        var detour = DETOURS.get(worker);
        if (detour != null && detour.destination.equals(destination)) {
            if (detour.side != null) {
                int progress = FarmerLogistics.approachWalkableCell(level,worker,detour.side);
                if (progress == 0) return 0;
                if (progress == 1) {
                    detour = new Detour(destination,null,detour.ahead);
                    DETOURS.put(worker,detour);
                }
            }
            if (detour.side == null && FarmerLogistics.approachWalkableCell(level,worker,detour.ahead) == 0) return 0;
        }
        DETOURS.remove(worker);
        int direct = route.getAsInt();
        if (direct >= 0 || !worker.isOnGround() || worker.isNoAi()) return direct;

        // Some modded containers report a passable path type while exposing a solid collision box.
        // Walk to one side and beyond that collision before requesting the long path again.
        // Farmland and dirt paths are one sixteenth lower than their logical walking cells.
        var from = new BlockPos(worker.position().add(0,.125,0));
        var forward = Direction.getNearest(destination.getX()-from.getX(),0,destination.getZ()-from.getZ());
        if (forward.getAxis().isVertical()) return -1;
        // A short route can cross an open gate without including an unrelated collision farther away.
        for (int distance=4; distance>=1; distance--) {
            var ahead = from.relative(forward,distance);
            if (ahead.equals(destination) || ahead.distSqr(destination)>=from.distSqr(destination)
                    || !walkableWaypoint(level,ahead) || FarmerLogistics.approachWalkableCell(level,worker,ahead)!=0) continue;
            DETOURS.put(worker,new Detour(destination,null,ahead));
            return 0;
        }
        for (var direction : java.util.List.of(forward.getClockWise(),forward.getCounterClockWise())) {
            var side = from.relative(direction,2);
            var ahead = side.relative(forward,4);
            if (!walkableWaypoint(level,ahead) || FarmerLogistics.approachWalkableCell(level,worker,side)!=0) continue;
            DETOURS.put(worker,new Detour(destination,side,ahead));
            return 0;
        }
        return -1;
    }

    private static boolean walkableWaypoint(ServerLevel level,BlockPos feet) {
        var support=feet.below();
        return level.hasChunkAt(feet) && level.getFluidState(feet).isEmpty()
                && level.getBlockState(feet).getCollisionShape(level,feet).isEmpty()
                && !level.getBlockState(support).getCollisionShape(level,support).isEmpty();
    }

    static boolean deposit(ServerLevel level, EmploymentData.Station station, Villager worker) {
        var offers = DiscardChests.offers(station, stack -> stack.is(Items.BREAD));
        if (!DiscardChests.hasOffers(offers)) return false;
        var target = DiscardBinding.boundPosition(level, station);
        if (target == null || !DiscardChests.accepts(level, station, worker, target, offers)) return false;
        IndustrialIdle.interrupt(worker);
        WorkplaceVisits.allowSupplyVisit(worker);
        int travel = withLongPathSearch(worker, () -> FarmerLogistics.approachDiscard(level, worker, target));
        if (travel < 0) return false;
        CommercialWork.state(station, "Levando pão ao baú vinculado.");
        if (travel > 0) {
            int before = CommercialWork.count(station, Items.BREAD);
            DiscardChests.deposit(level, station, worker, target, offers, "commercial_deposit");
            if (CommercialWork.count(station, Items.BREAD) == before) return false;
            markReturn(station);
        }
        return true;
    }

    static boolean handleLogistics(ServerLevel level, EmploymentData.Station station, Villager worker) {
        if (station.commerce.getBoolean(RETURN)) {
            if (!atPost(level, station, worker)) {
                CommercialWork.state(station, "Voltando ao posto de padeiro.");
                return true;
            }
            station.commerce.remove(RETURN);
            station.setChanged();
            if (CommercialWork.count(station, Items.WHEAT) < 3) return true;
        }
        int limit = wheatLimit(CommercialWork.level(level, station));
        boolean canBake = quota(level, worker).getInt("bread") < limit / 3
                && CommercialWork.count(station, Items.WHEAT) >= 3;
        if (!canBake && station.commerce.contains(BATCH)) {
            station.commerce.remove(BATCH);
            station.setChanged();
        }
        if (!station.commerce.getBoolean(BATCH) && deposit(level, station, worker)) return true;
        if (canBake) {
            IndustrialIdle.interrupt(worker);
            if (!station.commerce.getBoolean(BATCH)) {
                station.commerce.putBoolean(BATCH, true);
                station.setChanged();
            }
            return false;
        }
        if (quota(level, worker).getInt("bread") >= limit / 3) {
            atPost(level, station, worker);
            CommercialWork.state(station, "Limite diário de pães atingido.");
            return true;
        }
        int remaining = limit - collected(level, worker);
        if (remaining <= 0) {
            atPost(level, station, worker);
            CommercialWork.state(station, "Cota de coleta atingida.");
            return true;
        }
        var route = ROUTE.remove(worker);
        if (route != null) {
            if (posStillBound(level, station, route) && visit(level, station, worker, route)) return true;
            worker.getNavigation().stop();
        }
        long now = level.getGameTime();
        if (now >= NEXT_SCAN.getOrDefault(worker, Long.MIN_VALUE)) {
            var farmers = EmploymentData.get(level).stations().stream()
                    .filter(source -> source.profession == Profession.FARMER && source.dimension.equals(station.dimension))
                    .map(source -> new Source(source, DiscardBinding.boundPosition(level, source)))
                    .filter(source -> validSource(level, station, source))
                    .sorted(Comparator.<Source>comparingDouble(source -> source.pos.distSqr(station.pos))
                            .thenComparing(source -> source.pos)).toList();
            for (var source : farmers) {
                if (visit(level, station, worker, source)) return true;
            }
            NEXT_SCAN.put(worker, now + RETRY_TICKS);
        }
        IndustrialIdle.tick(level, station, worker);
        CommercialWork.state(station, "Aguardando trigo no descarte dos Fazendeiros.");
        return true;
    }

    private static boolean visit(ServerLevel level, EmploymentData.Station station, Villager worker, Source source) {
        if (!hasWheat(level, worker, source)
                || !DiscardChests.canOpen(level, source.pos, IndustrialWork.actor(level, station, worker))) return false;
        IndustrialIdle.interrupt(worker);
        WorkplaceVisits.allowSupplyVisit(worker);
        int travel = withLongPathSearch(worker, () -> approachTarget(level,worker,source.pos,
                () -> approachSupply(level,worker,source)));
        if (travel < 0) return false;
        CommercialWork.state(station, "Buscando trigo no descarte do Fazendeiro.");
        if (travel > 0) return take(level, station, worker, source);
        ROUTE.put(worker, source);
        return true;
    }

    private static int approachSupply(ServerLevel level, Villager worker, Source source) {
        return FarmerLogistics.approachSupply(level, worker, source.pos, BakerWork::containsWheat,
                side -> supplyInventory(level,worker,source,side));
    }

    private static boolean hasWheat(ServerLevel level, Villager worker, Source source) {
        var container = DiscardChests.at(level, source.pos);
        if (container != null) return containsWheat(new InvWrapper(container));
        for (var side : Direction.values()) {
            var inventory = supplyInventory(level,worker,source,side);
            if (inventory != null && containsWheat(inventory)) return true;
        }
        return false;
    }

    private static boolean containsWheat(IItemHandler inventory) {
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            if (inventory.getStackInSlot(slot).is(Items.WHEAT)
                    && inventory.extractItem(slot, 1, true).is(Items.WHEAT)) return true;
        }
        return false;
    }

    private static IItemHandler supplyInventory(ServerLevel level, Villager worker, Source source, Direction side) {
        var container = DiscardChests.at(level, source.pos);
        if (container != null) return new InvWrapper(container);
        var block = DiscardChests.capability(level, source.pos);
        return block == null ? null : DiscardChests.supplyHandler(level, block, worker, source.station, side);
    }

    private static boolean posStillBound(ServerLevel level, EmploymentData.Station station, Source source) {
        return validSource(level, station, source) && source.pos.equals(DiscardBinding.boundPosition(level, source.station));
    }

    private record Source(EmploymentData.Station station, BlockPos pos) {}

    private static boolean validSource(ServerLevel level, EmploymentData.Station baker, Source source) {
        var farmer = source.station;
        return farmer.active && farmer.profession == Profession.FARMER && farmer.dimension.equals(baker.dimension)
                && source.pos != null && source.pos.distSqr(baker.pos) <= (double)SUPPLY_RANGE * SUPPLY_RANGE
                && level.hasChunkAt(source.pos) && level.hasChunkAt(farmer.pos)
                && level.getBlockEntity(farmer.pos) instanceof WorkBlockEntity post && farmer.id.equals(post.identity());
    }

    private static int withLongPathSearch(Villager worker, IntSupplier findRoute) {
        var attribute = worker.getAttribute(Attributes.FOLLOW_RANGE);
        if (attribute == null || attribute.getValue() >= ROUTE_RANGE) return findRoute.getAsInt();
        double previous = attribute.getBaseValue();
        attribute.setBaseValue(ROUTE_RANGE);
        try {
            return findRoute.getAsInt();
        } finally {
            attribute.setBaseValue(previous);
        }
    }

    private static void markReturn(EmploymentData.Station station) {
        station.commerce.putBoolean(RETURN, true);
        station.setChanged();
    }

    private static boolean take(ServerLevel level, EmploymentData.Station station, Villager worker, Source source) {
        if (!TAKING.add(worker)) return false;
        try {
            var pos = source.pos;
            if (!IndustrialWork.allowed(level, station, worker, pos, null, "commercial_supply")) return false;
            var actor = IndustrialWork.actor(level, station, worker);
            if (!level.mayInteract(actor, pos)) return false;
            var permission = ForgeHooks.onRightClickBlock(actor, InteractionHand.MAIN_HAND, pos,
                    new BlockHitResult(Vec3.atCenterOf(pos), worker.getDirection().getOpposite(), pos, false));
            if (permission.isCanceled() || permission.getUseBlock() == Event.Result.DENY
                    || !CommercialWork.stillWorker(level, station, worker) || !IndustrialWork.day(level)
                    || !CommercialWork.ownsNavigation(worker)
                    || !posStillBound(level, station, source)
                    || !DiscardChests.canOpen(level, pos, actor)
                    || approachSupply(level, worker, source) != 1) return false;
            var container = supplyInventory(level, worker, source, DiscardChests.interactionSide(source.pos,worker));
            if (container == null) return false;
            int remaining = wheatLimit(CommercialWork.level(level, station)) - collected(level, worker);
            int moved = 0;
            for (int slot = 0; slot < container.getSlots() && moved < remaining; slot++) {
                var stack = container.getStackInSlot(slot);
                if (!stack.is(Items.WHEAT)) continue;
                var offered = stack.copy();
                offered.setCount(Math.min(stack.getCount(), remaining - moved));
                while (!offered.isEmpty() && !IndustrialWork.insert(station, offered, false)) offered.shrink(1);
                if (offered.isEmpty()) break;
                var possible = container.extractItem(slot, offered.getCount(), true);
                if (possible.isEmpty() || !ItemStack.isSameItemSameTags(possible, offered)
                        || possible.getCount() > offered.getCount()) continue;
                ItemStack original = stack.copy();
                ItemStack removed = container.extractItem(slot, possible.getCount(), false);
                if (removed.isEmpty()) continue;
                if (!ItemStack.isSameItemSameTags(removed, possible) || removed.getCount() > possible.getCount()
                        || !IndustrialWork.insert(station, removed, true)) {
                    if (container instanceof IItemHandlerModifiable modifiable) modifiable.setStackInSlot(slot, original);
                    else {
                        var remainder = container.insertItem(slot, removed, false);
                        if (!remainder.isEmpty()) net.minecraft.world.Containers.dropItemStack(
                                level, pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5, remainder);
                    }
                    break;
                }
                moved += removed.getCount();
                increment(level, worker, "wheat", removed.getCount());
            }
            if (moved == 0) return false;
            br.com.kraftcity.logistics.DiscardLids.afterApproval(level, level.getBlockEntity(pos));
            markReturn(station);
            return true;
        } finally {
            TAKING.remove(worker);
        }
    }
}
