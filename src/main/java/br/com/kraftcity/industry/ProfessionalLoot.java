package br.com.kraftcity.industry;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.military.MilitaryDropOrigin;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

public final class ProfessionalLoot {
    static boolean matches(Profession profession, ItemStack stack) {
        return stack.is(TagKey.create(net.minecraft.core.registries.Registries.ITEM, Identifier.fromNamespaceAndPath("kraftcity", "pickup/" + profession.path)))
                || switch (profession) {
            case FARMER -> IndustrialWork.food(stack) || FarmerWork.plant(stack) != null
                    || stack.is(Items.MELON) || stack.is(Items.MELON_SLICE) || stack.is(Items.PUMPKIN)
                    || tagged(stack, "forge:crops") || tagged(stack, "forge:seeds")
                    || stack.is(Items.BONE_MEAL) || stack.is(net.minecraft.tags.ItemTags.HOES);
            case LUMBERJACK -> forestResource(stack) || stack.is(ItemTags.PLANKS) || LumberjackWork.cutTicks(stack) > 0;
            case BEEKEEPER -> ApiaryHiveStock.isHive(stack) || stack.is(ItemTags.BEE_FOOD) || stack.is(Items.HONEYCOMB) || stack.is(Items.HONEY_BOTTLE)
                    || stack.is(Items.SHEARS) || stack.is(Items.GLASS_BOTTLE);
            case FISHERMAN -> stack.is(ItemTags.FISHES) || stack.is(Items.INK_SAC) || stack.is(Items.FISHING_ROD);
            case SHEPHERD -> stack.is(ItemTags.WOOL) || stack.is(Items.WHEAT) || stack.is(Items.SHEARS);
            case BUTCHER -> stack.is(Items.EGG) || stack.is(Items.BEEF) || stack.is(Items.PORKCHOP) || stack.is(Items.CHICKEN)
                    || stack.is(Items.MUTTON) || stack.is(Items.RABBIT) || stack.is(Items.LEATHER)
                    || stack.is(Items.RABBIT_HIDE) || stack.is(Items.RABBIT_FOOT) || stack.is(Items.FEATHER)
                    || stack.is(Items.BAMBOO) || stack.is(Items.BOWL) || stack.is(Items.SEAGRASS)
                    || stack.is(Items.STRING) || stack.is(Items.COD) || stack.is(Items.SALMON) || stack.is(ItemTags.WOOL)
                    || tagged(stack, "forge:raw_meats");
            case BREEDER -> stack.is(Items.EGG) || stack.is(Items.BUCKET) || stack.is(Items.MILK_BUCKET)
                    || stack.is(Items.ARMADILLO_SCUTE) || stack.is(Items.GOAT_HORN) || stack.is(Items.TURTLE_SCUTE)
                    || stack.is(Items.TORCHFLOWER_SEEDS) || stack.is(Items.PITCHER_POD) || stack.is(ItemTags.WOOL)
                    || stack.is(Items.SLIME_BALL) || stack.is(Items.MUSHROOM_STEW) || stack.is(Items.SUSPICIOUS_STEW)
                    || IndustrialWork.breederFood(stack);
            case WOLF_TRAINER -> stack.is(Items.BONE)
                    || stack.is(ItemTags.MEAT);
            default -> false;
        };
    }

    static boolean matches(ServerLevel level, EmploymentData.Station station, ItemStack stack) {
        return matches(station.profession,stack)
                || station.worker!=null && level.getEntity(station.worker) instanceof Villager worker
                    && br.com.kraftcity.employment.WorkerPickup.allows(worker,stack);
    }

    static boolean forestResource(ItemStack stack) {
        return stack.is(ItemTags.LOGS) || stack.is(ItemTags.LEAVES) || stack.is(ItemTags.SAPLINGS)
            || stack.is(Items.STICK) || stack.is(Items.APPLE) || tagged(stack, "kraftcity:pickup/lumberjack");
    }

    private static boolean tagged(ItemStack stack, String name) {
        return stack.is(TagKey.create(net.minecraft.core.registries.Registries.ITEM, Identifier.parse(name)));
    }

    static boolean active(ServerLevel level, EmploymentData.Station station) {
        if (station == null || !station.active || station.worker == null || !station.dimension.equals(level.dimension())
                || !level.hasChunkAt(station.pos) || !(level.getBlockEntity(station.pos) instanceof WorkBlockEntity post)
                || !station.id.equals(post.identity())) return false;
        var worker = level.getEntity(station.worker);
        return worker == null || worker instanceof Villager villager && villager.isAlive();
    }

    record Reservation(EmploymentData.Station station, AABB area, AABB search) {}

    static AABB pickupFootprint(ServerLevel level, EmploymentData.Station station) {
        var area = IndustrialWork.area(level, station);
        if (!IndustrialRules.husbandry(station.profession)) return area;
        // A pen can stand on ground below the station's preview. Protect that same floor for pickup.
        int postY = station.pos.getY();
        int floor = station.industry.contains("butcher_fence_y") ? station.industry.getIntOr("butcher_fence_y", 0) : postY;
        if (Math.abs(floor - postY) > 2) floor = postY;
        return area.expandTowards(0, Math.min(postY, floor) - area.minY, 0);
    }

    static AABB collectionFootprint(ServerLevel level, EmploymentData.Station station) {
        var area = pickupFootprint(level, station);
        return HerdQuotas.applies(station.profession) ? area.inflate(1, 0, 1) : area;
    }

    static List<Reservation> reservations(ServerLevel level, AABB search) {
        // The forest margin is the furthest any non-collector pickup footprint can reach.
        int reach = (IndustrialRules.lumberjackWidth(4) + 1) / 2 + 3;
        var reservations = new ArrayList<Reservation>();
        for (var station : nearbyPosts(level, search, reach, post -> post.profession != Profession.COLLECTOR)) {
            var area = collectionFootprint(level, station);
            if (FarmerLogistics.fieldWorker(station)) area = area.expandTowards(0, -1, 0);
            var range = station.profession == Profession.LUMBERJACK ? LumberjackWork.forestPickupArea(area) : area;
            if (range.intersects(search)) reservations.add(new Reservation(station, area, range));
        }
        return reservations;
    }

    /** Snapshot used by military pickup scans, using the same filters as industrial pickup. */
    public static Predicate<ItemEntity> professionalPriority(ServerLevel level, AABB area) {
        var protections = reservations(level, area);
        var collectors = new ArrayList<AABB>();
        int reach = (IndustrialRules.collectorWidth(4) + 1) / 2;
        for (var station : nearbyPosts(level, area, reach, post -> post.profession == Profession.COLLECTOR)) {
            var bounds = pickupFootprint(level, station);
            if (bounds.intersects(area)) collectors.add(bounds);
        }
        return item -> reservedForOther(level, null, item, protections, false)
                || collectors.stream().anyMatch(bounds -> bounds.contains(item.position()));
    }

    private static List<EmploymentData.Station> nearbyPosts(ServerLevel level, AABB search, int reach,
                                                            Predicate<EmploymentData.Station> select) {
        var result = new ArrayList<EmploymentData.Station>();
        for (var station : EmploymentData.get(level).nearbyStations(level, search, reach)) {
            if (station.profession != null && select.test(station)
                    && (station.sector == Profession.Sector.INDUSTRIAL || station.sector == Profession.Sector.COMMERCIAL)
                    && active(level,station)) result.add(station);
        }
        return result;
    }

    static boolean eligible(ServerLevel level, EmploymentData.Station station, ItemEntity item, List<Reservation> reservations) {
        if (MilitaryDropOrigin.reserved(level, item)) return false;
        var source = FarmerLogistics.harvestStation(item);
        if (station.profession != Profession.COLLECTOR) {
            if (item.getItem().is(Items.EGG) && source != null && !station.id.equals(source)) {
                var owner=EmploymentData.get(level).station(source);
                if(active(level,owner)&&(owner.profession==Profession.BREEDER||owner.profession==Profession.BUTCHER)
                        &&collectionFootprint(level,owner).contains(item.position()))return false;
            }
            return station.id.equals(source) || matches(level, station, item.getItem());
        }
        return !reservedForOther(level, station, item, reservations, true);
    }

    static boolean reservedForOther(ServerLevel level, EmploymentData.Station station, ItemEntity item,
                                    List<Reservation> reservations, boolean includeForestMargin) {
        var source = FarmerLogistics.harvestStation(item);
        for (var reservation : reservations) {
            var other = reservation.station;
            if (other == station) continue;
            if (reservation.area.contains(item.position())
                    && (other.id.equals(source) || matches(level, other, item.getItem()))) return true;
            if (includeForestMargin && other.profession == Profession.LUMBERJACK && reservation.search.contains(item.position())
                    && (other.id.equals(source) || forestResource(item.getItem()))) return true;
        }
        return false;
    }
}
