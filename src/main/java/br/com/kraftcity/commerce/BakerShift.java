package br.com.kraftcity.commerce;

import br.com.kraftcity.industry.IndustrialWork;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Tracks the professional day even when workplaces and workers are unloaded. */
public final class BakerShift extends SavedData {
    private boolean observed;
    private boolean daytime;
    private long shift;

    private static BakerShift load(CompoundTag tag) {
        var clock = new BakerShift();
        clock.observed = tag.getBoolean("observed");
        clock.daytime = tag.getBoolean("daytime");
        clock.shift = tag.getLong("shift");
        return clock;
    }

    public static long observe(ServerLevel level) {
        var clock = level.getDataStorage().computeIfAbsent(BakerShift::load, BakerShift::new, "kraftcity_baker_shift");
        boolean daytime = IndustrialWork.day(level);
        if (!clock.observed || clock.daytime != daytime) {
            if (clock.observed && daytime) clock.shift++;
            clock.observed = true;
            clock.daytime = daytime;
            clock.setDirty();
        }
        return clock.shift;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putBoolean("observed", observed);
        tag.putBoolean("daytime", daytime);
        tag.putLong("shift", shift);
        return tag;
    }
}
