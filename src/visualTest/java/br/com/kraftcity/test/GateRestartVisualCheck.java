package br.com.kraftcity.test;

import br.com.kraftcity.employment.WorkerGates;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class GateRestartVisualCheck {
    private static final BlockPos GATE=new BlockPos(183,-57,44);
    private static final String BLOCKER="KCVisualGateBlocker";
    private static boolean prepared;

    private GateRestartVisualCheck(){}

    public static void prepare(ServerLevel level){
        if(prepared)return;
        prepared=true;
        level.setChunkForced(GATE.getX()>>4,GATE.getZ()>>4,true);
        level.setBlockAndUpdate(GATE.below(),Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(GATE,Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.OPEN,true));
        var opener=net.minecraft.world.entity.EntityTypes.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        var blocker=net.minecraft.world.entity.EntityTypes.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        if(opener==null||blocker==null)throw new IllegalStateException("Gate fixture entities are missing");
        blocker.setPos(Vec3.atBottomCenterOf(GATE));
        blocker.setPersistenceRequired();
        blocker.setNoAi(true);
        blocker.addTag(BLOCKER);
        if(!level.addFreshEntity(blocker)||!WorkerGates.restoreFenceGateLease(level,opener,GATE,level.getGameTime()))
            throw new IllegalStateException("Gate fixture could not save a pending passage");
        System.out.println("FENCE_PASSAGE_OPEN_WITH_OCCUPANT_BEFORE_RESTART");
    }

    public static boolean restore(ServerLevel level){
        if(!level.isPositionEntityTicking(GATE))return false;
        var gate=level.getBlockState(GATE);
        if(!gate.is(Blocks.OAK_FENCE_GATE))throw new IllegalStateException("Saved fence gate missing");
        if(!prepared){
            var occupants=level.getEntitiesOfClass(net.minecraft.world.entity.npc.villager.Villager.class,
                AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(GATE)).inflate(.5),v->v.entityTags().contains(BLOCKER));
            if(occupants.isEmpty())return false;
            if(!gate.getValue(FenceGateBlock.OPEN))throw new IllegalStateException("Gate closed on its saved occupant");
            occupants.forEach(v->v.setPos(Vec3.atBottomCenterOf(GATE.south(2))));
            prepared=true;
        }
        if(gate.getValue(FenceGateBlock.OPEN))return false;
        level.setChunkForced(GATE.getX()>>4,GATE.getZ()>>4,false);
        System.out.println("FENCE_PASSAGE_CLOSED_AFTER_WORLD_RESTART");
        return true;
    }
}
