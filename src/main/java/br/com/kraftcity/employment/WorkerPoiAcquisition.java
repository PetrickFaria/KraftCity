package br.com.kraftcity.employment;

import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;

/** Keeps vanilla residential POIs and reserves professional POIs for KraftCity employment. */
public record WorkerPoiAcquisition(BehaviorControl<PathfinderMob> delegate) implements BehaviorControl<PathfinderMob> {
    @Override public Behavior.Status getStatus() { return delegate.getStatus(); }
    @Override public Set<MemoryModuleType<?>> getRequiredMemories() { return delegate.getRequiredMemories(); }
    @Override public boolean tryStart(ServerLevel level, PathfinderMob mob, long time) {
        return !(mob instanceof Villager worker && Employment.active(worker)) && delegate.tryStart(level, mob, time);
    }
    @Override public void tickOrStop(ServerLevel level, PathfinderMob mob, long time) { delegate.tickOrStop(level, mob, time); }
    @Override public void doStop(ServerLevel level, PathfinderMob mob, long time) { delegate.doStop(level, mob, time); }
    @Override public String debugString() { return delegate.debugString(); }
}
