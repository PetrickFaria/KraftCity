package br.com.kraftcity.industry;

import br.com.kraftcity.persistence.KraftSavedData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Records the home of outdoor bees even while their entity chunks are unloaded. */
final class ApiaryHiveVisitors extends SavedData {
    private static final SavedDataType<ApiaryHiveVisitors> TYPE = KraftSavedData.type(
            "kraftcity_apiary_visitors", ApiaryHiveVisitors::new, ApiaryHiveVisitors::load, ApiaryHiveVisitors::save);
    private record Visitor(BlockPos home,CompoundTag bond) {}
    private final Map<UUID,Visitor> homes = new HashMap<>();
    private final Map<BlockPos,Set<UUID>> visitors = new HashMap<>();

    static ApiaryHiveVisitors get(ServerLevel level) {
        return KraftSavedData.get(level, TYPE);
    }

    void observe(Bee bee) {
        var home=bee.isDeadOrDying()?null:bee.getHivePos();
        set(bee.getUUID(),home==null?null:new Visitor(home.immutable(),ApiaryWork.bondIdentity(bee)));
    }

    void forget(UUID bee) {
        set(bee,null);
    }

    Set<UUID> at(BlockPos hive) {
        return Set.copyOf(visitors.getOrDefault(hive,Set.of()));
    }

    CompoundTag bond(UUID bee) {
        var known=homes.get(bee);
        return known==null?new CompoundTag():known.bond;
    }

    private void set(UUID bee,Visitor current) {
        var previous = homes.get(bee);
        if (java.util.Objects.equals(previous,current)) return;
        if (previous != null) {
            var occupants = visitors.get(previous.home);
            occupants.remove(bee);
            if (occupants.isEmpty()) visitors.remove(previous.home);
            homes.remove(bee);
        }
        if (current != null) {
            homes.put(bee,current);
            visitors.computeIfAbsent(current.home,key->new HashSet<>()).add(bee);
        }
        setDirty();
    }

    private static ApiaryHiveVisitors load(CompoundTag tag) {
        var index = new ApiaryHiveVisitors();
        for (var record : tag.getListOrEmpty("bees")) {
            var entry = (CompoundTag) record;
            if (entry.read("id", net.minecraft.core.UUIDUtil.CODEC).isPresent()) index.set(entry.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(),new Visitor(BlockPos.of(entry.getLongOr("home", 0L)),entry.getCompoundOrEmpty("bond")));
        }
        index.setDirty(false);
        return index;
    }

    private CompoundTag save(CompoundTag tag) {
        var entries = new ListTag();
        homes.forEach((id,visitor)->{
            var entry = new CompoundTag();
            entry.store("id", net.minecraft.core.UUIDUtil.CODEC,id);
            entry.putLong("home",visitor.home.asLong());
            entry.put("bond",visitor.bond.copy());
            entries.add(entry);
        });
        tag.put("bees",entries);
        return tag;
    }
}
