package br.com.kraftcity.industry;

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
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.level.saveddata.SavedData;

/** Records the home of outdoor bees even while their entity chunks are unloaded. */
final class ApiaryHiveVisitors extends SavedData {
    private record Visitor(BlockPos home,CompoundTag bond) {}
    private final Map<UUID,Visitor> homes = new HashMap<>();
    private final Map<BlockPos,Set<UUID>> visitors = new HashMap<>();

    static ApiaryHiveVisitors get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(ApiaryHiveVisitors::load,ApiaryHiveVisitors::new,"kraftcity_apiary_visitors");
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
        for (var record : tag.getList("bees",Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) record;
            if (entry.hasUUID("id")) index.set(entry.getUUID("id"),new Visitor(BlockPos.of(entry.getLong("home")),entry.getCompound("bond")));
        }
        index.setDirty(false);
        return index;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        var entries = new ListTag();
        homes.forEach((id,visitor)->{
            var entry = new CompoundTag();
            entry.putUUID("id",id);
            entry.putLong("home",visitor.home.asLong());
            entry.put("bond",visitor.bond.copy());
            entries.add(entry);
        });
        tag.put("bees",entries);
        return tag;
    }
}
