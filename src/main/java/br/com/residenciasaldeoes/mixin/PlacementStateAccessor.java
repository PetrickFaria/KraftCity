package br.com.residenciasaldeoes.mixin;

import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.level.BlockEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets permission listeners inspect a proposed placement before mutating the world. */
@Mixin(value = BlockEvent.EntityPlaceEvent.class, remap = false)
public interface PlacementStateAccessor {
    @Mutable
    @Accessor("placedBlock")
    void kraftcity$setPlacedBlock(BlockState state);
}
