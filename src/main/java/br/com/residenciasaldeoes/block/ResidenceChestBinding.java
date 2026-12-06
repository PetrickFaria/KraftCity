package br.com.residenciasaldeoes.block;

import br.com.kraftcity.logistics.DiscardChests;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.items.wrapper.InvWrapper;

public final class ResidenceChestBinding {
    private static final String POSITION="residence_chest_pos";
    private static final String ID="residence_chest_id";
    private static final String TILE_ID="KraftCityDiscardIdentity";
    private record Selection(ResidentialAnchorBlockEntity anchor,long expires) {}
    private static final WeakHashMap<ServerPlayer,Selection> SELECTIONS=new WeakHashMap<>();
    public record Target(BlockPos pos,UUID id) {}

    public static Target target(ServerLevel level,ResidentialAnchorBlockEntity anchor) {
        var data=anchor.getPersistentData();
        if(!data.hasUUID(ID))return null;
        var pos=BlockPos.of(data.getLong(POSITION));
        var id=data.getUUID(ID);
        if(!br.com.kraftcity.logistics.ProfessionalSupply.withinRange(anchor.getBlockPos(),pos))return null;
        if(level.hasChunkAt(pos)){
            var tile=level.getBlockEntity(pos);
            if(tile==null||!tile.getPersistentData().hasUUID(TILE_ID)
                    ||!id.equals(tile.getPersistentData().getUUID(TILE_ID)))return null;
        }
        return new Target(pos,id);
    }

    public static void begin(ServerPlayer player,ResidentialAnchorBlockEntity anchor) {
        if(!canEdit(player,anchor)||target(player.getLevel(),anchor)!=null)return;
        SELECTIONS.put(player,new Selection(anchor,player.getLevel().getGameTime()+600));
        player.closeContainer();
        say(player,"Clique no baú em até 30 segundos. Agache e clique na residência para cancelar.");
    }

    public static void unlink(ServerPlayer player,ResidentialAnchorBlockEntity anchor) {
        if(!canEdit(player,anchor))return;
        anchor.getPersistentData().remove(POSITION);
        anchor.getPersistentData().remove(ID);
        anchor.setChanged();
        SELECTIONS.remove(player);
        say(player,"Baú da residência desvinculado.");
    }

    @SubscribeEvent(priority=EventPriority.LOWEST,receiveCanceled=true)
    public static void select(PlayerInteractEvent.RightClickBlock event) {
        if(event.getHand()!=InteractionHand.MAIN_HAND||!(event.getEntity() instanceof ServerPlayer player))return;
        var selection=SELECTIONS.get(player);
        if(selection==null)return;
        var anchor=selection.anchor;
        var level=player.getLevel();
        if(selection.expires<level.getGameTime()||!canEdit(player,anchor)||target(level,anchor)!=null){
            SELECTIONS.remove(player);
            return;
        }
        if(event.isCanceled()||event.getUseBlock()==Event.Result.DENY||event.getUseItem()==Event.Result.DENY)return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        var pos=event.getPos();
        if(player.isShiftKeyDown()&&pos.equals(anchor.getBlockPos())){
            SELECTIONS.remove(player);
            return;
        }
        if(!br.com.kraftcity.logistics.ProfessionalSupply.withinRange(anchor.getBlockPos(),pos)){
            say(player,"O recipiente deve estar a até 100 blocos da residência.");
            return;
        }
        var tile=level.getBlockEntity(pos);
        if(!level.mayInteract(player,pos)||!DiscardChests.canOpen(level,pos,player)||!compatible(level,tile)){
            say(player,"O recipiente está bloqueado ou não oferece um inventário local compatível.");
            return;
        }
        bind(anchor,tile);
        SELECTIONS.remove(player);
        say(player,"Baú da residência vinculado.");
    }

    private static boolean compatible(ServerLevel level,BlockEntity tile) {
        if(tile==null)return false;
        if(tile instanceof EmeraldChestBlockEntity||DiscardChests.at(level,tile.getBlockPos())!=null)return true;
        for(var face:Direction.values()){
            var handler=localCapability(tile,face);
            if(handler==null)continue;
            for(int slot=0;slot<handler.getSlots();slot++)
                if(handler.isItemValid(slot,new ItemStack(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get())))return true;
        }
        return false;
    }

    public static void bind(ResidentialAnchorBlockEntity anchor,BlockEntity tile) {
        var data=tile.getPersistentData();
        if(!data.hasUUID(TILE_ID)){
            data.putUUID(TILE_ID,UUID.randomUUID());
            tile.setChanged();
        }
        anchor.getPersistentData().putLong(POSITION,tile.getBlockPos().asLong());
        anchor.getPersistentData().putUUID(ID,data.getUUID(TILE_ID));
        anchor.setChanged();
    }

    public static boolean hasSpace(ServerLevel level,Target target,Villager courier) {
        if(!level.hasChunkAt(target.pos)||!DiscardChests.canOpen(level,target.pos,actor(level,courier)))return false;
        var tile=level.getBlockEntity(target.pos);
        if(tile instanceof EmeraldChestBlockEntity chest)return chest.hasFragmentSpace();
        var fragment=new ItemStack(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get());
        for(var face:Direction.values()){
            var inventory=inventory(level,target.pos,courier,face);
            if(inventory!=null&&ItemHandlerHelper.insertItemStacked(inventory,fragment.copy(),true).isEmpty())return true;
        }
        return false;
    }

    public static boolean canDeposit(ServerLevel level,Target target,Villager courier) {
        var pos=target.pos;
        if(!level.hasChunkAt(pos)||courier.distanceToSqr(Vec3.atCenterOf(pos))>9)return false;
        var actor=actor(level,courier);
        if(!level.mayInteract(actor,pos)||!DiscardChests.canOpen(level,pos,actor))return false;
        var side=DiscardChests.interactionSide(pos,courier);
        var permission=ForgeHooks.onRightClickBlock(actor,InteractionHand.MAIN_HAND,pos,
            new BlockHitResult(Vec3.atCenterOf(pos),side,pos,false));
        return !permission.isCanceled()&&permission.getUseBlock()!=Event.Result.DENY
            &&DiscardChests.canOpen(level,pos,actor)&&level.getBlockEntity(pos)!=null;
    }

    public static IItemHandler inventory(ServerLevel level,BlockPos pos,Villager courier,Direction side) {
        var container=DiscardChests.at(level,pos);
        if(container!=null)return new InvWrapper(container);
        var tile=level.getBlockEntity(pos);
        if(tile instanceof br.com.kraftcity.logistics.WorkerDiscardAccess access)return access.discardInventory(courier,side);
        return tile==null?null:localCapability(tile,side);
    }

    private static IItemHandler localCapability(BlockEntity tile,Direction side) {
        if(DiscardChests.privateInventory(tile)
                ||tile.getBlockState().is(net.minecraft.world.level.block.Blocks.CHEST)
                ||tile.getBlockState().is(net.minecraft.world.level.block.Blocks.TRAPPED_CHEST)
                ||tile.getBlockState().is(net.minecraft.world.level.block.Blocks.BARREL))return null;
        var type=net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER;
        var exposed=tile.getCapability(type,side).orElse(null);
        if(exposed!=null)return exposed;
        for(var other:Direction.values())if(tile.getCapability(type,other).isPresent())return null;
        return tile.getCapability(type).orElse(null);
    }

    private static FakePlayer actor(ServerLevel level,Villager courier) {
        var actor=FakePlayerFactory.get(level,new GameProfile(courier.getUUID(),"KraftCityCourier"));
        actor.setPos(courier.getX(),courier.getY(),courier.getZ());
        return actor;
    }

    private static boolean canEdit(ServerPlayer player,ResidentialAnchorBlockEntity anchor) {
        var level=player.getLevel();
        return player.mayBuild()&&!player.isSpectator()&&!(player instanceof FakePlayer)
            &&level.hasChunkAt(anchor.getBlockPos())&&level.getBlockEntity(anchor.getBlockPos())==anchor
            &&level.mayInteract(player,anchor.getBlockPos());
    }

    private static void say(ServerPlayer player,String message) {
        player.sendSystemMessage(Component.literal(message));
    }

    private ResidenceChestBinding() {}
}
