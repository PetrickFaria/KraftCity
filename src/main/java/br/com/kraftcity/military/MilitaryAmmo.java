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
import java.util.HashMap;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

final class MilitaryAmmo {
    static final int LIMIT = 50;
    private static final int LAST_SLOT = EmploymentData.PAYMENT;
    private enum Purpose { ARROWS, EXCESS, WEAPON }
    private static final String WEAPON_NOTIFIED = "bow_shortage_reported";
    private static final java.util.Set<Villager> SHELTERING = java.util.Collections.newSetFromMap(new WeakHashMap<>());
    private static final String NOTIFIED = "arrow_shortage_reported";
    private static final Map<Villager, Long> RETRY = new WeakHashMap<>();
    private static final Map<Villager, Map<BlockPos, Long>> UNREACHABLE = new WeakHashMap<>();
    private static final Map<Villager, Trip> TRIPS = new WeakHashMap<>();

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

    static int slot(ServerLevel level, EmploymentData.Station post) {
        boolean plainFirst = infinity(level, Military.weapon(post));
        int first = -1;
        for (int slot = 0; slot < LAST_SLOT; slot++) {
            var stack = post.getItem(slot);
            if (!arrow(stack)) continue;
            if (!plainFirst || stack.is(Items.ARROW)) return slot;
            if (first < 0) first = slot;
        }
        return first;
    }

    static void notice(ServerLevel level, EmploymentData.Station post, Villager worker) {
        var weapon = Military.weapon(post);
        if (MilitaryRole.of(post) != MilitaryRole.ARCHER || !Military.rangedWeapon(weapon)) return;
        boolean ready = CrossbowItem.isCharged(weapon) || slot(level, post) >= 0;
        if (ready != post.military.getBooleanOr(NOTIFIED, false)) return;
        if (ready) post.military.remove(NOTIFIED);
        else {
            var name = br.com.residenciasaldeoes.data.ResidenceData.get(level).residentName(worker.getUUID());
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
        }
    }

    static Vec3 limit(Villager worker, Vec3 movement) {
        return TRIPS.get(worker).area.limit(worker, movement);
    }

    static boolean tick(ServerLevel level, EmploymentData.Station post, Villager worker) {
        if (MilitaryRole.of(post) != MilitaryRole.ARCHER) { cancel(worker); return false; }
        var trip = TRIPS.get(worker);
        if (trip != null && trip.purpose == Purpose.WEAPON) {
            cancel(worker);
            trip = null;
        }
        long now = level.getGameTime();
        if (trip == null && now < RETRY.getOrDefault(worker, Long.MIN_VALUE)) return false;
        var weapon = Military.weapon(post);
        int stock = count(post);
        boolean plainOnly = infinity(level, weapon);
        int needed = LIMIT - stock;
        if (needed > 0 && !Military.rangedWeapon(weapon)) needed = 0;
        if (needed > 0 && plainOnly) {
            int preferred = slot(level, post);
            needed = preferred >= 0 && post.getItem(preferred).is(Items.ARROW) ? 0 : 1;
        }
        if (trip != null) {
            boolean valid = ProfessionalSupply.valid(level, trip.source)
                    && (trip.purpose == Purpose.EXCESS ? needed < 0 : needed > 0 && stocked(level, worker, trip.source, post, plainOnly));
            if (valid) {
                if (DiscardLids.accessible(level, worker, trip.source.pos())) {
                    if (!transfer(level, post, worker, trip, plainOnly, needed))
                        avoid(worker, trip.source.pos(), now);
                } else if (move(level, post, worker, trip)) return true;
                else avoid(worker, trip.source.pos(), now);
            }
            cancel(worker);
            Military.resumeAfterAmmo(post, worker);
            RETRY.put(worker, now + 35);
            return true;
        }
        RETRY.put(worker, now + 35 + Math.floorMod(worker.getId(), 11));
        if (needed < 0) {
            var pos = DiscardBinding.boundPosition(level, post);
            if (pos == null || avoiding(worker, pos, now) || !DiscardChests.accepts(level, post, worker, pos, excess(post, -needed))) return false;
            return start(level, post, worker, new Trip(post, new ProfessionalSupply.Source(post, pos), Purpose.EXCESS, now), plainOnly, needed);
        }
        if (needed == 0) return false;
        for (var source : ProfessionalSupply.sources(level, post.pos, post, Military::military)) {
            if (!avoiding(worker, source.pos(), now) && stocked(level, worker, source, post, plainOnly)
                    && start(level, post, worker, new Trip(post, source, Purpose.ARROWS, now), plainOnly, needed)) return true;
        }
        return false;
    }

    static boolean hasShot(ServerLevel level, EmploymentData.Station post) {
        var weapon = Military.weapon(post);
        return usableWeapon(weapon) && (CrossbowItem.isCharged(weapon) || slot(level, post) >= 0);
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
            var name = br.com.residenciasaldeoes.data.ResidenceData.get(level).residentName(worker.getUUID());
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
            if (ProfessionalSupply.valid(level, trip.source) && weaponIn(level, worker, trip.source)) {
                if (DiscardLids.accessible(level, worker, trip.source.pos())) {
                    if (transfer(level, post, worker, trip, false, 1)) {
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
        for (var source : ProfessionalSupply.sources(level, post.pos, post, supplier -> true)) {
            if (!avoiding(worker, source.pos(), now) && weaponIn(level, worker, source)
                    && start(level, post, worker, new Trip(post, source, Purpose.WEAPON, now), false, 1)) {
                if (Military.rangedWeapon(Military.weapon(post))) {
                    RETRY.remove(worker);
                    Military.resumeAfterAmmo(post, worker);
                }
                return true;
            }
        }
        return false;
    }

    private static boolean weaponIn(ServerLevel level, Villager worker, ProfessionalSupply.Source source) {
        var handler = inventory(level, worker, source);
        if (handler == null) return false;
        for (int slot = 0; slot < handler.getSlots(); slot++)
            if (usableWeapon(handler.extractItem(slot, 1, true))) return true;
        return false;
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
                                 Trip trip, boolean plainOnly, int needed) {
        long now = level.getGameTime();
        if (DiscardLids.accessible(level, worker, trip.source.pos())) {
            if (transfer(level, post, worker, trip, plainOnly, needed)) return true;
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
        if (now - trip.lastProgress > 125) return false;
        if (ResidentialLadderRoute.tick(level, worker, MilitaryArea.WALK)) return true;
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
                                   EmploymentData.Station post, boolean plainOnly) {
        var handler = inventory(level, worker, source);
        if (handler == null) return false;
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            var stack = handler.getStackInSlot(slot);
            if (arrow(stack) && (!plainOnly || stack.is(Items.ARROW)) && MilitaryLoot.capacity(post, stack) > 0
                    && !handler.extractItem(slot, 1, true).isEmpty()) return true;
        }
        return false;
    }

    private static boolean transfer(ServerLevel level, EmploymentData.Station post, Villager worker, Trip trip,
                                    boolean plainOnly, int needed) {
        BlockPos pos = trip.source.pos();
        if (trip.purpose == Purpose.EXCESS) {
            int before = count(post);
            DiscardChests.deposit(level, post, worker, pos, excess(post, before - LIMIT), "archer_ammo");
            return count(post) < before;
        }
        var actor = IndustrialWork.actor(level, post, worker);
        if (!level.mayInteract(actor, pos) || !IndustrialWork.allowed(level, post, worker, pos, null, trip.purpose == Purpose.WEAPON ? "archer_weapon" : "archer_ammo")
                || !BlockInteraction.canUseBlock(actor, InteractionHand.MAIN_HAND, pos,
                    new BlockHitResult(Vec3.atCenterOf(pos), DiscardChests.interactionSide(pos, worker), pos, false))
                || !Employment.valid(level, worker.getUUID()) || !ProfessionalSupply.valid(level, trip.source)
                || !DiscardLids.accessible(level, worker, pos)) return false;
        var handler = inventory(level, worker, trip.source);
        if (handler == null) return false;
        if (trip.purpose == Purpose.WEAPON) {
            if (usableWeapon(Military.weapon(post))) return false;
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                if (!usableWeapon(handler.extractItem(slot, 1, true))) continue;
                var extracted = handler.extractItem(slot, 1, false);
                if (!usableWeapon(extracted)) {
                    var remainder = handler.insertItem(slot, extracted, false);
                    if (!remainder.isEmpty()) net.minecraft.world.Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), remainder);
                    continue;
                }
                var displaced = post.equipment.removeItemNoUpdate(0);
                post.equipment.setItem(0, extracted);
                if (!displaced.isEmpty()) {
                    var remainder = handler.insertItem(slot, displaced, false);
                    if (!remainder.isEmpty()) net.minecraft.world.Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), remainder);
                }
                post.setChanged();
                Military.bind(post, worker);
                var tile = level.getBlockEntity(pos);
                if (tile != null) tile.setChanged();
                DiscardLids.afterApproval(level, tile, worker);
                return true;
            }
            return false;
        }
        int taken = 0;
        for (int slot = 0; slot < handler.getSlots() && taken < needed; slot++) {
            var sample = handler.getStackInSlot(slot);
            if (!arrow(sample) || plainOnly && !sample.is(Items.ARROW)) continue;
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
        if (taken == 0) return false;
        post.setChanged();
        var tile = level.getBlockEntity(pos);
        if (tile != null) tile.setChanged();
        DiscardLids.afterApproval(level, tile, worker);
        notice(level, post, worker);
        return true;
    }
}
