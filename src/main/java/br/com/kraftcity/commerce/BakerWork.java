package br.com.kraftcity.commerce;

import br.com.kraftcity.compat.BlockInteraction;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.residenciasaldeoes.block.IronPlateBlock.Food;
import br.com.kraftcity.employment.WorkBlock;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkplaceVisits;
import br.com.kraftcity.industry.FarmerLogistics;
import br.com.kraftcity.industry.IndustrialIdle;
import br.com.kraftcity.industry.IndustrialWork;
import br.com.kraftcity.logistics.DiscardBinding;
import br.com.kraftcity.logistics.DiscardChests;
import br.com.kraftcity.logistics.ProfessionalSupply;
import java.util.Comparator;
import java.util.WeakHashMap;
import java.util.function.IntSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;
import net.minecraftforge.items.wrapper.InvWrapper;

public final class BakerWork {
    private static final String QUOTA = "KraftCityBakerQuota";
    private static final WeakHashMap<Villager, Long> NEXT_DEPOSIT = new WeakHashMap<>();
    private static final WeakHashMap<Villager, Source> ROUTE = new WeakHashMap<>();
    private static final WeakHashMap<Villager, Detour> DETOURS = new WeakHashMap<>();
    private static final WeakHashMap<Villager, DetourAttempts> DETOUR_ATTEMPTS = new WeakHashMap<>();
    private static final String RETURN = "baker_return";
    private static final int RETRY_TICKS = 40;
    // Return and delivery routes can include detours beyond the source discovery radius.
    private static final double ROUTE_RANGE = 278;
    private static final WeakHashMap<Villager, Long> NEXT_SCAN = new WeakHashMap<>();
    private static final java.util.Set<Villager> TAKING = new java.util.HashSet<>();

    public static final int AREA_SIZE = 15;
    public static final int STORAGE = 9;
    public static final int RECIPE_TICKS = 1200;
    public static final int WHEAT_PER_LOAF = 3;

    public static void recoverStorage(EmploymentData.Station station) {
        var stock = new SimpleContainer(STORAGE);
        for (int slot = 0; slot < STORAGE; slot++) EmploymentData.restoreStack(stock,slot,station.getItem(slot).copy());
        boolean moved = false;
        for (int slot = STORAGE; slot < EmploymentData.PAYMENT; slot++) {
            var stack = station.getItem(slot);
            if (stack.isEmpty()) continue;
            var remainder = stock.addItem(stack.copy());
            if (remainder.getCount() == stack.getCount()) continue;
            EmploymentData.restoreStack(station,slot,remainder);
            moved = true;
        }
        if (moved) for (int slot = 0; slot < STORAGE; slot++) EmploymentData.restoreStack(station,slot,stock.getItem(slot));
    }

    static void migrate(EmploymentData.Station station) {
        if (station.commerce.getBooleanOr("baker_production_slots", false)) return;
        recoverStorage(station);
        // Before production had a dedicated slot, a pending loaf was kept in shared stock.
        for (int slot = 0; slot < EmploymentData.TOOL; slot++) {
            if (station.getItem(slot).is(Items.BREAD)) {
                station.setItem(EmploymentData.BAKER_OUTPUT, station.removeItem(slot, 1));
                break;
            }
        }
        station.commerce.putBoolean("baker_production_slots", true);
        station.setChanged();
    }

    public static int displayedProgress(EmploymentData.Station station) {
        return pendingBread(station) || station.commerce.getBooleanOr("baker_completed", false) ? RECIPE_TICKS : station.commerce.getIntOr("elapsed", 0);
    }

    private static boolean pendingBread(EmploymentData.Station station) {
        return station.getItem(EmploymentData.BAKER_OUTPUT).is(Items.BREAD)
                || station.getItem(EmploymentData.BAKER_CARGO).is(Items.BREAD);
    }

    private static int stock(EmploymentData.Station station) {
        var input = station.getItem(EmploymentData.BAKER_INPUT);
        int wheat = input.is(Items.WHEAT) ? input.getCount() : 0;
        for (int slot = 0; slot < EmploymentData.PAYMENT; slot++) {
            if (station.getItem(slot).is(Items.WHEAT)) wheat += station.getItem(slot).getCount();
        }
        return wheat;
    }

    static int wheatToCollect(int limit, int collected, int baked, int stock) {
        return Math.max(0, Math.min(limit - collected, limit - baked * WHEAT_PER_LOAF - stock));
    }

    static void stageBatch(EmploymentData.Station station, int remaining) {
        int batch = Math.min(remaining, Food.BREAD.itemsPerPlate());
        int wheat = batch * WHEAT_PER_LOAF;
        // Keep the single-loaf cycle for small withdrawals and player-fed recipes.
        fillInput(station, stock(station) < wheat ? WHEAT_PER_LOAF : wheat);
    }

    static void fillInput(EmploymentData.Station station, int wheat) {
        var input = station.getItem(EmploymentData.BAKER_INPUT);
        for (int slot = 0; slot < EmploymentData.PAYMENT && input.getCount() < wheat; slot++) {
            var stack = station.getItem(slot);
            if (!stack.is(Items.WHEAT) || !input.isEmpty() && !ItemStack.isSameItemSameComponents(input, stack)) continue;
            var moved = station.removeItem(slot, wheat - input.getCount());
            if (input.isEmpty()) input = moved;
            else input.grow(moved.getCount());
            station.setItem(EmploymentData.BAKER_INPUT, input);
        }
    }

    public static net.minecraft.world.phys.AABB area(BlockPos post) {
        int radius = AREA_SIZE / 2;
        return new net.minecraft.world.phys.AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(post.offset(-radius, 1, -radius)),
                net.minecraft.world.phys.Vec3.atLowerCornerOf(post.offset(radius + 1, AREA_SIZE + 1, radius + 1)));
    }

    private BakerWork() {}

    public static int wheatLimit(int level) {
        return CommercialWork.dailyProductionLimit(Profession.BAKER, level) * WHEAT_PER_LOAF;
    }

    private static long day(ServerLevel level) {
        // Commercial work starts again at tick 23000, ahead of the vanilla day boundary.
        return Math.floorDiv(level.getOverworldClockTime(), 24000) + (Math.floorMod(level.getOverworldClockTime(), 24000) >= 23000 ? 1 : 0);
    }

    private static CompoundTag quota(ServerLevel level, Villager worker) {
        var saved = worker.getPersistentData().getCompoundOrEmpty(QUOTA);
        long shift = BakerShift.observe(level);
        String dimension = level.dimension().identifier().toString();
        if (saved.contains("shift")) {
            if (saved.getLongOr("shift", 0L) == shift && saved.getStringOr("dimension", "").equals(dimension)) return saved;
            // Changing dimensions during a shift must not create a free new allowance.
            if (!saved.getStringOr("dimension", "").equals(dimension)) {
                saved.putString("dimension", dimension);
                saved.putLong("shift", shift);
                return saved;
            }
        } else if (saved.contains("day") && shift == 0 && saved.getLongOr("day", 0L) >= day(level)) {
            saved.putLong("shift", shift);
            saved.putString("dimension", dimension);
            return saved;
        }
        var next = new CompoundTag();
        next.putLong("shift", shift);
        next.putString("dimension", dimension);
        worker.getPersistentData().put(QUOTA, next);
        return next;
    }

    public static int collected(ServerLevel level, Villager worker) {
        return quota(level, worker).getIntOr("wheat", 0);
    }

    private static void increment(ServerLevel level, Villager worker, String key, int count) {
        var data = quota(level, worker);
        data.putInt(key, data.getIntOr(key, 0) + count);
    }

    static int breadRemaining(ServerLevel level, EmploymentData.Station station, Villager worker) {
        int limit = CommercialWork.dailyProductionLimit(Profession.BAKER, CommercialWork.level(level, station));
        return Math.max(0, limit - quota(level, worker).getIntOr("bread", 0));
    }

    static void recordBread(ServerLevel level, Villager worker, int loaves) {
        increment(level, worker, "bread", loaves);
    }

    static boolean atPost(ServerLevel level, EmploymentData.Station station, Villager worker) {
        var facing = level.getBlockState(station.pos).hasProperty(WorkBlock.FACING)
                ? level.getBlockState(station.pos).getValue(WorkBlock.FACING) : Direction.NORTH;
        boolean smoker = station.profession == Profession.GRILL_COOK;
        var feet = smoker ? station.pos.relative(facing) : station.pos.above();
        if (!level.hasChunkAt(feet.above()) || !(level.getBlockEntity(station.pos) instanceof WorkBlockEntity post)
                || !station.id.equals(post.identity())
                || smoker && !walkableWaypoint(level, feet)
                || !level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                || !level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()) return false;
        WorkplaceVisits.allowSupplyVisit(worker);
        if (!worker.blockPosition().equals(feet) || Math.abs(worker.getY() - feet.getY()) > .125) {
            withLongPathSearch(worker, () -> approachTarget(level,worker,feet,
                    () -> FarmerLogistics.approachWalkableCell(level,worker,feet)));
            return false;
        }
        DETOURS.remove(worker);
        worker.getNavigation().stop();
        var center = Vec3.atBottomCenterOf(feet);
        if (worker.position().subtract(center).horizontalDistanceSqr() > .0009) {
            worker.getMoveControl().setWantedPosition(center.x, center.y, center.z, .15);
            return false;
        }
        worker.getMoveControl().setWantedPosition(worker.getX(), worker.getY(), worker.getZ(), 0);
        worker.setDeltaMovement(0, worker.getDeltaMovement().y, 0);
        if (smoker) facing = facing.getOpposite();
        float yaw = facing.toYRot();
        worker.setYRot(yaw);
        worker.setYHeadRot(yaw);
        worker.setYBodyRot(yaw);
        worker.setXRot(0);
        worker.getLookControl().setLookAt(worker.getX() + facing.getStepX() * 4,
                worker.getEyeY(), worker.getZ() + facing.getStepZ() * 4);
        return true;
    }

    private record Detour(BlockPos destination, BlockPos side, BlockPos ahead) {}
    private record DetourAttempts(BlockPos destination, int count, long until) {}

    public static int approachTarget(ServerLevel level, Villager worker, BlockPos destination, IntSupplier route) {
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
        if (direct >= 0) {
            DETOUR_ATTEMPTS.remove(worker);
            return direct;
        }
        if (!worker.onGround() || worker.isNoAi() || Math.abs(worker.getY() - destination.getY()) > 4) return -1;
        long now = level.getGameTime();
        var attempts = DETOUR_ATTEMPTS.get(worker);
        int count = attempts != null && attempts.destination.equals(destination) && attempts.until > now ? attempts.count : 0;
        if (count >= 3) return -1;
        DETOUR_ATTEMPTS.put(worker, new DetourAttempts(destination, count + 1, now + 200));

        // Some modded containers report a passable path type while exposing a solid collision box.
        // Walk to one side and beyond that collision before requesting the long path again.
        // Farmland and dirt paths are one sixteenth lower than their logical walking cells.
        var from = BlockPos.containing(worker.position().add(0,.125,0));
        var forward = Direction.getApproximateNearest(destination.getX()-from.getX(),0,destination.getZ()-from.getZ());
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
        if (station.commerce.getBooleanOr(RETURN, false) || !pendingBread(station)) return false;
        var target = DiscardBinding.boundPosition(level, station);
        if (target == null) {
            releaseCargo(station);
            CommercialWork.state(station, "Vincule o baú de descarte para entregar o pão.");
            return false;
        }
        boolean carrying = station.getItem(EmploymentData.BAKER_CARGO).is(Items.BREAD);
        var offers = new int[EmploymentData.COMMERCIAL_SLOTS];
        int slot = carrying ? EmploymentData.BAKER_CARGO : EmploymentData.BAKER_OUTPUT;
        offers[slot] = station.getItem(slot).getCount();
        long now = level.getGameTime();
        if (now < NEXT_DEPOSIT.getOrDefault(worker, Long.MIN_VALUE)) return false;
        if (!DiscardChests.accepts(level, station, worker, target, offers)) {
            releaseCargo(station);
            NEXT_DEPOSIT.put(worker, now + RETRY_TICKS);
            CommercialWork.state(station, "Pão reservado. Aguardando espaço no baú vinculado.");
            return false;
        }
        WorkplaceVisits.allowSupplyVisit(worker);
        int travel = withLongPathSearch(worker, () -> approachTarget(level, worker, target,
                () -> FarmerLogistics.approachBakeryDiscard(level, worker, station, target, offers)));
        if (travel < 0) {
            releaseCargo(station);
            NEXT_DEPOSIT.put(worker, now + RETRY_TICKS);
            CommercialWork.state(station, "Baú de descarte inacessível.");
            return false;
        }
        if (!carrying) {
            station.setItem(EmploymentData.BAKER_CARGO, station.removeItemNoUpdate(EmploymentData.BAKER_OUTPUT));
            offers[EmploymentData.BAKER_OUTPUT] = 0;
            offers[EmploymentData.BAKER_CARGO] = station.getItem(EmploymentData.BAKER_CARGO).getCount();
        }
        CommercialWork.state(station, offers[EmploymentData.BAKER_CARGO] == 1
                ? "Levando um pão ao baú vinculado." : "Levando pães ao baú vinculado.");
        if (travel > 0) {
            DiscardChests.deposit(level, station, worker, target, offers, "commercial_deposit");
            if (offers[EmploymentData.BAKER_CARGO] != 0) {
                releaseCargo(station);
                NEXT_DEPOSIT.put(worker, now + RETRY_TICKS);
                return false;
            }
            markReturn(station);
        }
        return true;
    }

    public static void releaseCargo(EmploymentData.Station station) {
        if (!station.getItem(EmploymentData.BAKER_CARGO).isEmpty() && station.getItem(EmploymentData.BAKER_OUTPUT).isEmpty()) {
            station.setItem(EmploymentData.BAKER_OUTPUT, station.removeItemNoUpdate(EmploymentData.BAKER_CARGO));
        }
    }

    static boolean handleLogistics(ServerLevel level, EmploymentData.Station station, Villager worker) {
        IndustrialIdle.interrupt(worker);
        if (station.commerce.getBooleanOr(RETURN, false)) {
            if (!atPost(level, station, worker)) {
                CommercialWork.state(station, "Voltando ao posto de padeiro.");
                return true;
            }
            station.commerce.remove(RETURN);
            station.setChanged();
        }
        if (pendingBread(station)) {
            if (!deposit(level, station, worker)) atPost(level, station, worker);
            return true;
        }
        int limit = wheatLimit(CommercialWork.level(level, station));
        var quota = quota(level, worker);
        int bread = quota.getIntOr("bread", 0);
        int stock = stock(station);
        int remaining = wheatToCollect(limit, quota.getIntOr("wheat", 0), bread, stock);
        boolean processing = station.commerce.getIntOr("elapsed", 0) > 0 || station.getItem(EmploymentData.BAKER_INPUT).getCount() >= WHEAT_PER_LOAF;
        int excess = stock - Math.max(0, limit - bread * WHEAT_PER_LOAF);
        if (!processing && excess > 0 && depositExcess(level, station, worker, excess)) return true;
        if (bread < limit / WHEAT_PER_LOAF && remaining > 0 && (!processing || stock < WHEAT_PER_LOAF)
                && IndustrialWork.insert(station, new ItemStack(Items.WHEAT), false)
                && findSupply(level, station, worker)) return true;
        if (bread < limit / WHEAT_PER_LOAF && stock >= WHEAT_PER_LOAF) return false;
        if (atPost(level, station, worker) && bread < limit / WHEAT_PER_LOAF) {
            stageBatch(station, limit / WHEAT_PER_LOAF - bread);
        }
        CommercialWork.state(station, bread >= limit / WHEAT_PER_LOAF ? "Limite diário de pães atingido."
                : remaining <= 0 ? "Cota de coleta atingida." : "Aguardando trigo no descarte profissional.");
        return true;
    }

    private static boolean depositExcess(ServerLevel level, EmploymentData.Station station, Villager worker, int excess) {
        var target = DiscardBinding.boundPosition(level, station);
        long now = level.getGameTime();
        if (target == null || now < NEXT_DEPOSIT.getOrDefault(worker, Long.MIN_VALUE)) return false;
        var offers = new int[EmploymentData.COMMERCIAL_SLOTS];
        // Keep the production input untouched. Prefer the overflow left by old saves.
        for (int slot = EmploymentData.PAYMENT - 1; slot >= 0 && excess > 0; slot--) {
            var stack = station.getItem(slot);
            if (!stack.is(Items.WHEAT)) continue;
            offers[slot] = Math.min(stack.getCount(), excess);
            excess -= offers[slot];
        }
        if (!DiscardChests.hasOffers(offers) || !DiscardChests.accepts(level, station, worker, target, offers)) {
            NEXT_DEPOSIT.put(worker, now + RETRY_TICKS);
            return false;
        }
        WorkplaceVisits.allowSupplyVisit(worker);
        int travel = withLongPathSearch(worker, () -> approachTarget(level, worker, target,
                () -> FarmerLogistics.approachBakeryDiscard(level, worker, station, target, offers)));
        if (travel < 0) {
            NEXT_DEPOSIT.put(worker, now + RETRY_TICKS);
            return false;
        }
        CommercialWork.state(station, "Levando o trigo excedente ao baú vinculado.");
        if (travel > 0) {
            DiscardChests.deposit(level, station, worker, target, offers, "commercial_deposit");
            NEXT_DEPOSIT.put(worker, now + RETRY_TICKS);
            markReturn(station);
        }
        return true;
    }

    private static boolean findSupply(ServerLevel level, EmploymentData.Station station, Villager worker) {
        var route = ROUTE.remove(worker);
        if (route != null) {
            if (posStillBound(level, station, route) && visit(level, station, worker, route)) return true;
            worker.getNavigation().stop();
        }
        long now = level.getGameTime();
        if (now < NEXT_SCAN.getOrDefault(worker, Long.MIN_VALUE)) return false;
        var suppliers = ProfessionalSupply.sources(level,station.pos,station,post->true);
        for (var candidate : suppliers) {
            var source=new Source(candidate.station(),candidate.pos());
            if (visit(level, station, worker, source)) return true;
        }
        NEXT_SCAN.put(worker, now + RETRY_TICKS);
        return false;
    }

    private static boolean visit(ServerLevel level, EmploymentData.Station station, Villager worker, Source source) {
        if (!hasWheat(level, worker, source)
                || !DiscardChests.canOpen(level, source.pos, IndustrialWork.actor(level, station, worker))) return false;
        IndustrialIdle.interrupt(worker);
        WorkplaceVisits.allowSupplyVisit(worker);
        int travel = withLongPathSearch(worker, () -> approachTarget(level,worker,source.pos,
                () -> approachSupply(level,worker,source)));
        if (travel < 0) return false;
        CommercialWork.state(station, "Buscando trigo em um baú profissional.");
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
        return farmer.active && farmer.profession != null && farmer.dimension.equals(baker.dimension)
                && source.pos != null && ProfessionalSupply.withinRange(baker.pos,source.pos)
                && level.hasChunkAt(source.pos) && level.hasChunkAt(farmer.pos)
                && level.getBlockEntity(farmer.pos) instanceof WorkBlockEntity post && farmer.id.equals(post.identity());
    }

    public static <T> T withLongPathSearch(Villager worker, java.util.function.Supplier<T> findRoute) {
        var attribute = worker.getAttribute(Attributes.FOLLOW_RANGE);
        if (attribute == null || attribute.getValue() >= ROUTE_RANGE) return findRoute.get();
        double previous = attribute.getBaseValue();
        attribute.setBaseValue(ROUTE_RANGE);
        try {
            return findRoute.get();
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
            boolean canInteract = BlockInteraction.canUseBlock(actor, InteractionHand.MAIN_HAND, pos,
                    new BlockHitResult(Vec3.atCenterOf(pos), worker.getDirection().getOpposite(), pos, false));
            if (!canInteract
                    || !CommercialWork.stillWorker(level, station, worker) || !IndustrialWork.day(level)
                    || !CommercialWork.ownsNavigation(worker)
                    || !posStillBound(level, station, source)
                    || !DiscardChests.canOpen(level, pos, actor)
                    || approachSupply(level, worker, source) != 1) return false;
            var container = supplyInventory(level, worker, source, DiscardChests.interactionSide(source.pos,worker));
            if (container == null) return false;
            var daily = quota(level, worker);
            int remaining = wheatToCollect(wheatLimit(CommercialWork.level(level, station)),
                    daily.getIntOr("wheat", 0), daily.getIntOr("bread", 0), stock(station));
            int moved = 0;
            for (int slot = 0; slot < container.getSlots() && moved < remaining; slot++) {
                var stack = container.getStackInSlot(slot);
                if (!stack.is(Items.WHEAT)) continue;
                var offered = stack.copy();
                offered.setCount(Math.min(stack.getCount(), remaining - moved));
                while (!offered.isEmpty() && !IndustrialWork.insert(station, offered, false)) offered.shrink(1);
                if (offered.isEmpty()) break;
                var possible = container.extractItem(slot, offered.getCount(), true);
                if (possible.isEmpty() || !ItemStack.isSameItemSameComponents(possible, offered)
                        || possible.getCount() > offered.getCount()) continue;
                ItemStack original = stack.copy();
                ItemStack removed = container.extractItem(slot, possible.getCount(), false);
                if (removed.isEmpty()) continue;
                if (!ItemStack.isSameItemSameComponents(removed, possible) || removed.getCount() > possible.getCount()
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
            br.com.kraftcity.logistics.DiscardLids.afterApproval(level,level.getBlockEntity(pos),worker);
            return true;
        } finally {
            TAKING.remove(worker);
        }
    }
}
