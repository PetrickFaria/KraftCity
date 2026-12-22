package br.com.residenciasaldeoes.mixin;

import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets="net.minecraft.world.level.block.entity.BeehiveBlockEntity$BeeData")
public interface ApiaryHiveOccupantAccessor {
    @Accessor("occupant") BeehiveBlockEntity.Occupant kraftcity$occupant();
    @Mutable @Accessor("occupant") void kraftcity$setOccupant(BeehiveBlockEntity.Occupant occupant);
}
