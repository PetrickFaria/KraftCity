package br.com.kraftcity.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock;
import net.neoforged.neoforge.event.level.BlockEvent.BreakEvent;

public final class BlockInteraction {
    private BlockInteraction() {}

    public static boolean canUseBlock(Player player, InteractionHand hand, BlockPos pos, BlockHitResult hit) {
        var event = new RightClickBlock(player, hand, pos, hit);
        return !net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event).isCanceled() && event.getUseBlock() != TriState.FALSE;
    }

    public static boolean canUseItem(Player player, InteractionHand hand, BlockPos pos, BlockHitResult hit) {
        var event = new RightClickBlock(player, hand, pos, hit);
        return !net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event).isCanceled() && event.getUseItem() != TriState.FALSE;
    }

    public static boolean canBreak(Level level, BlockPos pos, BlockState state, Player player) {
        var event = new BreakEvent(level, pos, state, player);
        return !net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event).isCanceled();
    }
}
