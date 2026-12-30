package br.com.kraftcity.military;

import br.com.kraftcity.compat.BlockInteraction;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.ResidentialLadderRoute;
import br.com.kraftcity.industry.IndustrialWork;
import br.com.kraftcity.logistics.DiscardBinding;
import br.com.kraftcity.logistics.DiscardChests;
import br.com.kraftcity.logistics.DiscardLids;
import br.com.kraftcity.logistics.ProfessionalSupply;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

final class MilitaryAmmo {
    static final int LIMIT = 50;
    private static final int RESTOCK_AT = 15;
    private static final int LAST_SLOT = EmploymentData.PAYMENT;
    private enum Purpose { ARROWS, EXCESS, WEAPON, GEAR }
    private static final String WEAPON_NOTIFIED = "bow_shortage_reported";
    private static final java.util.Set<Villager> SHELTERING = java.util.Collections.newSetFromMap(new WeakHashMap<>());
    private static final String NOTIFIED = "arrow_shortage_reported";
    private static final Map<Villager, Long> RETRY = new WeakHashMap<>();
    private static final Map<Villager, Map<BlockPos, Long>> UNREACHABLE = new WeakHashMap<>();
    private static final Map<Villager, Trip> TRIPS = new WeakHashMap<>();
    private static final java.util.Set<Villager> REFILLING = java.util.Collections.newSetFromMap(new WeakHashMap<>());

    private static final class Trip {
        final ProfessionalSupply.Source source;
        final Purpose purpose;
        final MilitaryArea area;
        long lastProgress;
        double closest = Double.POSITIVE_INFINITY;

        Trip(EmploymentData.Station post, ProfessionalSupply.Source source, Purpose purpose, long now) {
            this.source = source;
            this.purpose = purpose;
            area = new MilitaryArea(ProfessionalSupply.detectionBounds(post.pos).inflate(2));
            lastProgress = now;
        }
    }

    private MilitaryAmmo() {}

    static boolean arrow(ItemStack stack) { return stack.getItem() instanceof ArrowItem; }

    static int count(EmploymentData.Station post) {
        int total = 0;
        for (int slot = 0; slot < LAST_SLOT; slot++) {
            var stack = post.getItem(slot);
            if (arrow(stack)) total += stack.getCount();
        }
        return total;
    }

    static boolean infinity(ServerLevel level, ItemStack weapon) {
        return weapon.getItem() instanceof BowItem && Military.enchantment(level, Enchantments.INFINITY, weapon) > 0;
    }

    static boolean usesInfinity(ServerLevel level, EmploymentData.Station post) {
        return MilitaryRole.of(post) == MilitaryRole.ARCHER && infinity(level, Military.weapon(post));
    }

    static int slot(EmploymentData.Station post) {
        for (int slot = 0; slot < LAST_SLOT; slot++) {
            if (arrow(post.getItem(slot))) return slot;
        }
        return -1;
    }

    static void notice(ServerLevel level, EmploymentData.Station post, Villager worker) {
        var weapon = Military.weapon(post);
        if (MilitaryRole.of(post) != MilitaryRole.ARCHER || !Military.rangedWeapon(weapon)) return;
        boolean ready = CrossbowItem.isCharged(weapon) || usesInfinity(level, post) || slot(post) >= 0;
        if (ready != post.military.getBooleanOr(NOTIFIED, false)) return;
        if (ready) post.military.remove(NOTIFIED);
        else {
            var name = ResidenceData.get(level).residentName(worker.getUUID());
            if (!Military.sendNotice(level, post, worker, Component.translatable("message.kraftcity.archer.no_arrows", name))) return;
            post.military.putBoolean(NOTIFIED, true);
        }
        post.setChanged();
    }

    static boolean travelling(Villager worker) { return TRIPS.containsKey(worker); }

    static void cancel(Villager worker) {
        if (TRIPS.remove(worker) != null) {
            ResidentialLadderRoute.cancelCommute(worker);
            worker.getNavigation().stop();
            var horse = MilitaryMount.ridden(worker);
            if (horse != null) MilitaryMount.brake(horse);
        }
    }

    static Vec3 limit(Villager worker, Vec3 movement) {
        return TRIPS.get(worker).area.limit(worker, movement);
    }

    static boolean tick(ServerLevel level, EmploymentData.Station post, Villager worker) {
        if (worker.isNoAi() || worker.isSleeping() || worker.isTrading()) {
            cancel(worker);
            return false;
        }
        boolean archer = MilitaryRole.of(post) == MilitaryRole.ARCHER;
        var trip = TRIPS.get(worker);
        if (trip != null && trip.purpose == Purpose.WEAPON) {
            cancel(worker);
            trip = null;
        }
        long now = level.getGameTime();
        if (trip == null && now < RETRY.getOrDefault(worker, Long.MIN_VALUE)) return false;
        var weapon = Military.weapon(post);
        int stock = archer ? count(post) : LIMIT;
        int needed = 0;
        boolean infinite = archer && infinity(level, weapon);
        if (!archer || infinite || stock >= LIMIT || !usableWeapon(weapon)) {
            REFILLING.remove(worker);
            if (infinite) needed = -stock;
            else if (stock > LIMIT) needed = LIMIT - stock;
        } else if (stock <= RESTOCK_AT || REFILLING.contains(worker)) {
            needed = LIMIT - stock;
        }
        boolean needsGear = trip == null && wantsGear(post);
        if ((trip != null || needed != 0 || needsGear) && archer && hasShot(level, post)
                && (trip == null || worker.tickCount % 10 == 0) && !Military.mealIsSafe(level, post, worker)) {
            if (trip != null) {
                cancel(worker);
                Military.resumeAfterAmmo(post, worker);
            }
            return false;
        }
        if (trip != null) {
            boolean valid = ProfessionalSupply.valid(level, trip.source) && switch (trip.purpose) {
                case EXCESS -> needed < 0;
                case ARROWS -> needed > 0 && stocked(level, worker, trip.source, post);
                case GEAR -> gearIn(level, worker, trip.source, post, false)
                        || needed > 0 && stocked(level, worker, trip.source, post);
                case WEAPON -> false;
            };
            if (valid) {
                if (DiscardLids.accessible(level, worker, trip.source.pos())) {
                    if (!transfer(level, post, worker, trip, needed))
                        avoid(worker, trip.source.pos(), now);
                } else if (move(level, post, worker, trip)) return true;
                else avoid(worker, trip.source.pos(), now);
            }
            cancel(worker);
            Military.resumeAfterAmmo(post, worker);
            RETRY.put(worker, now + 35);
            return true;
        }
        int interval = archer ? 35 : 80;
        RETRY.put(worker, now + interval + Math.floorMod(worker.getId(), 11));
        if (needed < 0) {
            var pos = DiscardBinding.boundPosition(level, post);
            if (pos == null || avoiding(worker, pos, now) || claimed(worker,pos)
                    || !DiscardChests.accepts(level, post, worker, pos, excess(post, -needed))) return false;
            return start(level, post, worker, new Trip(post, new ProfessionalSupply.Source(post, pos), Purpose.EXCESS, now), needed);
        }
        if (needed == 0 && !needsGear) return false;
        for (var source : sources(level,post)) {
            if (avoiding(worker,source.pos(),now) || claimed(worker,source.pos())) continue;
            boolean gear = needsGear && gearIn(level,worker,source,post,false);
            if (!gear && (needed == 0 || !stocked(level,worker,source,post))) continue;
            var purpose = gear ? Purpose.GEAR : Purpose.ARROWS;
            if (start(level,post,worker,new Trip(post,source,purpose,now),needed)) {
                if (needed > 0) REFILLING.add(worker);
                return true;
            }
        }
        REFILLING.remove(worker);
        return false;
    }

    static boolean hasShot(ServerLevel level, EmploymentData.Station post) {
        var weapon = Military.weapon(post);
        return usableWeapon(weapon) && (CrossbowItem.isCharged(weapon) || usesInfinity(level, post) || slot(post) >= 0);
    }

    private static boolean usableWeapon(ItemStack weapon) {
        return Military.rangedWeapon(weapon) && (!weapon.isDamageableItem() || weapon.getDamageValue() < weapon.getMaxDamage());
    }

    static boolean sheltering(Villager worker) { return SHELTERING.contains(worker); }

    static void interruptShelter(Villager worker) {
        if (SHELTERING.remove(worker) && !br.com.residenciasaldeoes.ResidentialMeals.ownsNavigation(worker)) {
            ResidentialLadderRoute.cancelCommute(worker);
            worker.getNavigation().stop();
        }
    }

    static boolean handleShortage(ServerLevel level, EmploymentData.Station post, Villager worker) {
        if (MilitaryRole.of(post) != MilitaryRole.ARCHER || hasShot(level, post)) {
            if (SHELTERING.remove(worker)) {
                ResidentialLadderRoute.cancelCommute(worker);
                Military.resumeAfterAmmo(post, worker);
            }
            if (Military.rangedWeapon(Military.weapon(post)) && post.military.contains(WEAPON_NOTIFIED)) {
                post.military.remove(WEAPON_NOTIFIED);
                post.setChanged();
            }
            return false;
        }
        boolean noWeapon = !usableWeapon(Military.weapon(post));
        if (worker.isSleeping() || !Military.onDuty(level, post)) {
            interruptShelter(worker);
            cancel(worker);
            return false;
        }
        boolean wasSheltering = SHELTERING.remove(worker);
        if ((noWeapon ? obtainWeapon(level, post, worker) : tick(level, post, worker))) return true;
        if (noWeapon && !post.military.getBooleanOr(WEAPON_NOTIFIED, false)) {
            var name = ResidenceData.get(level).residentName(worker.getUUID());
            if (Military.sendNotice(level, post, worker, Component.translatable("message.kraftcity.archer.no_weapon", name))) {
                post.military.putBoolean(WEAPON_NOTIFIED, true);
                post.setChanged();
            }
        } else if (!noWeapon) notice(level, post, worker);
        SHELTERING.add(worker);
        if (!wasSheltering) {
            Military.clearTask(worker, post);
            MilitaryDiscard.interrupt(worker);
            ResidentialLadderRoute.cancelCommute(worker);
        }
        if (!br.com.residenciasaldeoes.ResidentialMeals.ownsNavigation(worker))
            br.com.residenciasaldeoes.VillagerResidenceEvents.seekUnarmedShelter(level, worker);
        Military.healOnDuty(level, worker);
        return true;
    }

    private static boolean obtainWeapon(ServerLevel level, EmploymentData.Station post, Villager worker) {
        long now = level.getGameTime();
        var trip = TRIPS.get(worker);
        if (trip != null && trip.purpose != Purpose.WEAPON) {
            cancel(worker);
            trip = null;
        }
        if (trip != null) {
            if (ProfessionalSupply.valid(level, trip.source) && gearIn(level, worker, trip.source, post, true)) {
                if (DiscardLids.accessible(level, worker, trip.source.pos())) {
                    if (transfer(level, post, worker, trip, 0)) {
                        cancel(worker);
                        RETRY.remove(worker);
                        Military.resumeAfterAmmo(post, worker);
                        return true;
                    }
                } else if (move(level, post, worker, trip)) return true;
            }
            avoid(worker, trip.source.pos(), now);
            cancel(worker);
        }
        if (now < RETRY.getOrDefault(worker, Long.MIN_VALUE)) return false;
        RETRY.put(worker, now + 80 + Math.floorMod(worker.getId(), 21));
        for (var source : sources(level,post)) {
            if (!avoiding(worker, source.pos(), now) && !claimed(worker,source.pos()) && gearIn(level, worker, source, post, true)
                    && start(level, post, worker, new Trip(post, source, Purpose.WEAPON, now), 0)) {
                if (Military.rangedWeapon(Military.weapon(post))) {
                    RETRY.remove(worker);
                    Military.resumeAfterAmmo(post, worker);
                }
                return true;
            }
        }
        return false;
    }

    private static List<ProfessionalSupply.Source> sources(ServerLevel level, EmploymentData.Station post) {
        return ProfessionalSupply.sources(level,post.pos,post,supplier -> true).stream()
                .sorted(Comparator.comparingInt(source -> source.station() == post ? 0
                        : Military.military(source.station()) ? 1 : 2)).toList();
    }

    // A visit holds the linked container until arrival, interruption or failed progress.
    private static boolean claimed(Villager worker, BlockPos pos) {
        for (var entry : TRIPS.entrySet()) {
            var other = entry.getKey();
            if (other != null && other != worker && other.isAlive() && other.level() == worker.level()
                    && entry.getValue().source.pos().equals(pos)) return true;
        }
        return false;
    }

    private static boolean gearIn(ServerLevel level, Villager worker, ProfessionalSupply.Source source,
                                  EmploymentData.Station post, boolean weaponOnly) {
        var handler = inventory(level,worker,source);
        if (handler == null) return false;
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            if (gearSlot(post,handler.extractItem(slot,1,true),weaponOnly) >= 0) return true;
        }
        return false;
    }

    private static boolean wantsGear(EmploymentData.Station post) {
        for (int slot = 0; slot < Military.GEAR.length; slot++) {
            if (vacant(post,slot)) return true;
        }
        return false;
    }

    private static boolean vacant(EmploymentData.Station post, int slot) {
        var stack = post.equipment.getItem(slot);
        return stack.isEmpty() || stack.isBroken()
                || slot == 0 && !MilitaryRole.of(post).acceptsWeapon(stack);
    }

    private static int gearSlot(EmploymentData.Station post, ItemStack gear, boolean weaponOnly) {
        if (gear.isEmpty() || gear.isBroken()) return -1;
        if (MilitaryRole.of(post).acceptsWeapon(gear) && vacant(post,0)) return 0;
        if (weaponOnly) return -1;
        for (int slot = 1; slot < Military.GEAR.length; slot++) {
            if (vacant(post,slot) && SoldierMenu.validGear(slot,gear)) return slot;
        }
        return -1;
    }

    private static void avoid(Villager worker, BlockPos pos, long now) {
        UNREACHABLE.computeIfAbsent(worker, ignored -> new HashMap<>()).put(pos, now + 240);
    }

    private static boolean avoiding(Villager worker, BlockPos pos, long now) {
        var recent = UNREACHABLE.get(worker);
        if (recent == null) return false;
        recent.values().removeIf(expiration -> expiration <= now);
        return recent.containsKey(pos);
    }

    private static boolean start(ServerLevel level, EmploymentData.Station post, Villager worker,
                                 Trip trip, int needed) {
        long now = level.getGameTime();
        if (DiscardLids.accessible(level, worker, trip.source.pos())) {
            if (transfer(level, post, worker, trip, needed)) return true;
            avoid(worker, trip.source.pos(), now);
            return false;
        }
        MilitaryLoot.finish(worker);
        if (!move(level, post, worker, trip)) {
            avoid(worker, trip.source.pos(), now);
            return false;
        }
        TRIPS.put(worker, trip);
        return true;
    }

    private static boolean move(ServerLevel level, EmploymentData.Station post, Villager worker, Trip trip) {
        var pos = trip.source.pos();
        var center = Vec3.atCenterOf(pos);
        double distance = worker.distanceToSqr(center);
        long now = level.getGameTime();
        if (distance + .09 < trip.closest) {
            trip.closest = distance;
            trip.lastProgress = now;
        }
        var horse = MilitaryMount.ridden(worker);
        // Ladder travel has its own progress timeout. A route from an apartment
        // may first lead away from a supplier before reaching the lower landing.
        if (horse == null && ResidentialLadderRoute.tick(level, worker, MilitaryArea.WALK)) return true;
        if (now - trip.lastProgress > 125) return false;
        if (horse != null) {
            for (var side : Direction.Plane.HORIZONTAL) {
                var beside = pos.relative(side,2);
                if (MilitaryMount.approachDiscard(level,horse,trip.area,beside)
                        || MilitaryMount.approachDiscard(level,horse,trip.area,beside.below())) return true;
            }
            MilitaryMount.parkForSupply(level,post,worker);
            return true;
        }
        var home = ResidenceData.get(level).owner(worker.getUUID());
        if (worker.getBlockY() - pos.getY() >= 3 && home != null && home.dimension.equals(level.dimension())
                && home.contains(worker.blockPosition())
                && ResidentialLadderRoute.descendForMilitaryTravel(level, worker, pos, MilitaryArea.WALK)) return true;
        if (worker.getY() - center.y >= 2 && Military.mode(post) == Military.Mode.GUARD
                && worker.distanceToSqr(Vec3.atBottomCenterOf(post.pos.above())) <= 16
                && ResidentialLadderRoute.startWorkplace(level, worker, post.pos.above(), false, MilitaryArea.WALK)) return true;
        for (var side : Direction.Plane.HORIZONTAL) {
            var beside = pos.relative(side);
            if (trip.area.move(worker, Vec3.atBottomCenterOf(beside), MilitaryArea.WALK)
                    || trip.area.move(worker, Vec3.atBottomCenterOf(beside.below()), MilitaryArea.WALK)) return true;
        }
        return false;
    }

    private static int[] excess(EmploymentData.Station post, int surplus) {
        var amounts = new int[LAST_SLOT];
        for (int slot = LAST_SLOT - 1; slot >= 0 && surplus > 0; slot--) {
            var stack = post.getItem(slot);
            if (!arrow(stack)) continue;
            amounts[slot] = Math.min(surplus, stack.getCount());
            surplus -= amounts[slot];
        }
        return amounts;
    }

    private static IItemHandler inventory(ServerLevel level, Villager soldier, ProfessionalSupply.Source source) {
        var pos = source.pos();
        var tile = level.getBlockEntity(pos);
        if (tile == null) return null;
        if (tile instanceof ChestBlockEntity || tile instanceof BarrelBlockEntity) {
            var vanilla = DiscardChests.at(level, pos);
            return vanilla == null ? null : new InvWrapper(vanilla);
        }
        if (source.station() == EmploymentData.get(level).assigned(soldier.getUUID()))
            return DiscardChests.accessibleHandler(tile, soldier);
        return DiscardChests.supplyHandler(level, tile, soldier, source.station(), DiscardChests.interactionSide(pos, soldier));
    }

    private static boolean stocked(ServerLevel level, Villager worker, ProfessionalSupply.Source source,
                                   EmploymentData.Station post) {
        var handler = inventory(level, worker, source);
        if (handler == null) return false;
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            var stack = handler.getStackInSlot(slot);
            if (arrow(stack) && MilitaryLoot.capacity(post, stack) > 0
                    && !handler.extractItem(slot, 1, true).isEmpty()) return true;
        }
        return false;
    }

    private static boolean transfer(ServerLevel level, EmploymentData.Station post, Villager worker, Trip trip,
                                    int needed) {
        BlockPos pos = trip.source.pos();
        if (trip.purpose == Purpose.EXCESS) {
            int before = count(post);
            DiscardChests.deposit(level, post, worker, pos, excess(post, -needed), "archer_ammo");
            return count(post) < before;
        }
        var actor = IndustrialWork.actor(level, post, worker);
        if (!level.mayInteract(actor, pos) || !IndustrialWork.allowed(level, post, worker, pos, null, trip.purpose == Purpose.ARROWS ? "archer_ammo" : "military_equipment")
                || !BlockInteraction.canUseBlock(actor, InteractionHand.MAIN_HAND, pos,
                    new BlockHitResult(Vec3.atCenterOf(pos), DiscardChests.interactionSide(pos, worker), pos, false))
                || !Employment.valid(level, worker.getUUID()) || !ProfessionalSupply.valid(level, trip.source)
                || !DiscardLids.accessible(level, worker, pos)) return false;
        var handler = inventory(level, worker, trip.source);
        if (handler == null) return false;
        boolean equipped = trip.purpose != Purpose.ARROWS && takeGear(level,post,handler,pos,trip.purpose);
        if (equipped && usesInfinity(level, post)) needed = 0;
        int taken = 0;
        for (int slot = 0; slot < handler.getSlots() && taken < needed; slot++) {
            var sample = handler.getStackInSlot(slot);
            if (!arrow(sample)) continue;
            int amount = Math.min(needed - taken, MilitaryLoot.capacity(post, sample));
            if (amount <= 0) continue;
            var extracted = handler.extractItem(slot, amount, false);
            if (extracted.isEmpty()) continue;
            taken += MilitaryLoot.store(post, extracted, amount);
            if (!extracted.isEmpty()) {
                var rest = handler.insertItem(slot, extracted, false);
                if (!rest.isEmpty()) net.minecraft.world.Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), rest);
            }
        }
        if (taken == 0 && !equipped) return false;
        post.setChanged();
        if (equipped) Military.bind(post,worker);
        var tile = level.getBlockEntity(pos);
        if (tile != null) tile.setChanged();
        DiscardLids.afterApproval(level, tile, worker);
        notice(level, post, worker);
        return true;
    }

    private static boolean takeGear(ServerLevel level, EmploymentData.Station post,
                                    IItemHandler handler, BlockPos pos, Purpose purpose) {
        boolean equipped = false;
        boolean weaponOnly = purpose == Purpose.WEAPON;
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            int destination = gearSlot(post,handler.extractItem(slot,1,true),weaponOnly);
            if (destination < 0) continue;
            var extracted = handler.extractItem(slot,1,false);
            if (gearSlot(post,extracted,weaponOnly) != destination) {
                returnToSource(level,handler,pos,slot,extracted);
                continue;
            }
            var displaced = post.equipment.removeItemNoUpdate(destination);
            post.equipment.setItem(destination,extracted);
            returnToSource(level,handler,pos,slot,displaced);
            equipped = true;
            if (weaponOnly) break;
        }
        return equipped;
    }

    private static void returnToSource(ServerLevel level, IItemHandler handler, BlockPos pos, int slot, ItemStack stack) {
        if (stack.isEmpty()) return;
        var remainder = handler.insertItem(slot,stack,false);
        if (!remainder.isEmpty()) net.minecraft.world.Containers.dropItemStack(level,pos.getX(),pos.getY(),pos.getZ(),remainder);
    }
}
