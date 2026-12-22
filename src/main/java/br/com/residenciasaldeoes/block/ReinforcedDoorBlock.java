package br.com.residenciasaldeoes.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/** Iron-door durability and redstone behavior with vanilla wooden-door interaction. */
public final class ReinforcedDoorBlock extends DoorBlock {
    public ReinforcedDoorBlock(net.minecraft.resources.ResourceKey<Block> id) {
        super(net.minecraft.world.level.block.state.properties.BlockSetType.DEFAULT_WOOD, BlockBehaviour.Properties.of().setId(id).mapColor(MapColor.WOOD)
                .strength(5.0F, 5.0F)
                .sound(BlockSoundSets.WOOD)
                .noOcclusion());
    }

    // Keep DoorBlock's vanilla placement, hinge, open/closed collision and selection shapes.

}
