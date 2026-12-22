package br.com.residenciasaldeoes.block;

import br.com.kraftcity.persistence.KraftBlockMetadata;
import br.com.kraftcity.compat.BlockInteraction;
import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.logistics.ChestSelection;
import br.com.kraftcity.logistics.DiscardChests;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.items.wrapper.InvWrapper;

public final class ResidenceChestBinding {
    private static final String POSITION="residence_chest_pos";
    private static final String ID="residence_chest_id";
    private static final String TILE_ID="KraftCityDiscardIdentity";
    public record Target(BlockPos pos,UUID id) {}

    public static Target target(ServerLevel level,ResidentialAnchorBlockEntity anchor) {
        var data=KraftBlockMetadata.get(anchor);
        if(!data.read(ID, net.minecraft.core.UUIDUtil.CODEC).isPresent())return null;
        var pos=BlockPos.of(data.getLongOr(POSITION, 0L));
        var id=data.read(ID, net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
        if(!br.com.kraftcity.logistics.ProfessionalSupply.withinRange(anchor.getBlockPos(),pos))return null;
        if(level.hasChunkAt(pos)){
            var tile=level.getBlockEntity(pos);
            if(tile==null||!KraftBlockMetadata.get(tile).read(TILE_ID, net.minecraft.core.UUIDUtil.CODEC).isPresent()
                    ||!id.equals(KraftBlockMetadata.get(tile).read(TILE_ID, net.minecraft.core.UUIDUtil.CODEC).orElseThrow()))return null;
        }
        return new Target(pos,id);
    }

    public static void begin(ServerPlayer player,ResidentialAnchorBlockEntity anchor) {
        if(!canEdit(player,anchor))return;
        ChestSelection.begin(player, (actor, pos) -> select(actor, anchor, pos));
    }

    public static void unlink(ServerPlayer player,ResidentialAnchorBlockEntity anchor) {
        if(!canEdit(player,anchor))return;
        KraftBlockMetadata.get(anchor).remove(POSITION);
        KraftBlockMetadata.get(anchor).remove(ID);
        anchor.setChanged();
        ChestSelection.cancel(player);
        ChestSelection.message(player, "Baú da residência desvinculado.");
    }

    private static void select(ServerPlayer player,ResidentialAnchorBlockEntity anchor,BlockPos pos) {
        if(!canEdit(player,anchor)){
            ChestSelection.message(player, "Seleção encerrada. Abra a residência para tentar novamente.");
            return;
        }
        var level=player.level();
        if(!br.com.kraftcity.logistics.ProfessionalSupply.withinRange(anchor.getBlockPos(),pos)){
            ChestSelection.message(player,"O recipiente deve estar a até 100 blocos da residência.");
            return;
        }
        var tile=level.getBlockEntity(pos);
        if(!level.mayInteract(player,pos)||!DiscardChests.canOpen(level,pos,player)||!compatible(level,tile)){
            ChestSelection.message(player,"O recipiente está bloqueado ou não oferece um inventário local compatível.");
            return;
        }
        bind(anchor,tile);
        ChestSelection.message(player,"Baú da residência vinculado.");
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
        var data=KraftBlockMetadata.get(tile);
        if(!data.read(TILE_ID, net.minecraft.core.UUIDUtil.CODEC).isPresent()){
            data.store(TILE_ID, net.minecraft.core.UUIDUtil.CODEC,UUID.randomUUID());
            tile.setChanged();
        }
        KraftBlockMetadata.get(anchor).putLong(POSITION,tile.getBlockPos().asLong());
        KraftBlockMetadata.get(anchor).store(ID, net.minecraft.core.UUIDUtil.CODEC,data.read(TILE_ID, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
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
        boolean canInteract = BlockInteraction.canUseBlock(actor,InteractionHand.MAIN_HAND,pos,
            new BlockHitResult(Vec3.atCenterOf(pos),side,pos,false));
        return canInteract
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

    private static WorkerActor actor(ServerLevel level,Villager courier) {
        var actor=WorkerActor.get(level,new GameProfile(courier.getUUID(),"KraftCityCourier"));
        actor.setPos(courier.getX(),courier.getY(),courier.getZ());
        return actor;
    }

    private static boolean canEdit(ServerPlayer player,ResidentialAnchorBlockEntity anchor) {
        var level=player.level();
        return player.mayBuild()&&!player.isSpectator()&&!(player instanceof WorkerActor)
            &&level.hasChunkAt(anchor.getBlockPos())&&level.getBlockEntity(anchor.getBlockPos())==anchor
            &&level.mayInteract(player,anchor.getBlockPos());
    }

    private ResidenceChestBinding() {}
}
