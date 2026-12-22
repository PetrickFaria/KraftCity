package br.com.kraftcity.commerce;

import br.com.kraftcity.persistence.KraftSavedData;

import br.com.kraftcity.industry.IndustrialWork;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Tracks the professional day even when workplaces and workers are unloaded. */
public final class BakerShift extends SavedData {
    private static final SavedDataType<BakerShift> TYPE = KraftSavedData.type(
            "kraftcity_baker_shift", BakerShift::new, BakerShift::load, BakerShift::save);
    private boolean observed;
    private boolean daytime;
    private long shift;

    private static BakerShift load(CompoundTag tag) {
        var clock = new BakerShift();
        clock.observed = tag.getBooleanOr("observed", false);
        clock.daytime = tag.getBooleanOr("daytime", false);
        clock.shift = tag.getLongOr("shift", 0L);
        return clock;
    }

    public static long observe(ServerLevel level) {
        var clock = KraftSavedData.get(level, TYPE);
        boolean daytime = IndustrialWork.day(level);
        if (!clock.observed || clock.daytime != daytime) {
            if (clock.observed && daytime) clock.shift++;
            clock.observed = true;
            clock.daytime = daytime;
            clock.setDirty();
        }
        return clock.shift;
    }

    private CompoundTag save(CompoundTag tag) {
        tag.putBoolean("observed", observed);
        tag.putBoolean("daytime", daytime);
        tag.putLong("shift", shift);
        return tag;
    }
}
