package br.com.kraftcity.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.util.Result;
import net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock;
import net.minecraftforge.event.level.BlockEvent.BreakEvent;

public final class BlockInteraction {
    private BlockInteraction() {}

    public static boolean canUseBlock(Player player, InteractionHand hand, BlockPos pos, BlockHitResult hit) {
        var event = new RightClickBlock(player, hand, pos, hit);
        return !RightClickBlock.BUS.post(event) && event.getUseBlock() != Result.DENY;
    }

    public static boolean canUseItem(Player player, InteractionHand hand, BlockPos pos, BlockHitResult hit) {
        var event = new RightClickBlock(player, hand, pos, hit);
        return !RightClickBlock.BUS.post(event) && event.getUseItem() != Result.DENY;
    }

    public static boolean canBreak(Level level, BlockPos pos, BlockState state, Player player) {
        var event = new BreakEvent(level, pos, state, player, Result.DEFAULT);
        return !BreakEvent.BUS.post(event) && event.getResult() != Result.DENY;
    }
}
