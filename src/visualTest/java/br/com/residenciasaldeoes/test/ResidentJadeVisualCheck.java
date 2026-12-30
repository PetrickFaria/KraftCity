package br.com.residenciasaldeoes.test;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.io.File;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;
import snownee.jade.impl.WailaClientRegistration;
import snownee.jade.overlay.OverlayRenderer;

final class ResidentJadeVisualCheck {
    private static int ticks;
    private static int phase;
    private static int stable;
    private static volatile int target;

    static void tick(Minecraft client) {
        if(client.screen!=null||client.getOverlay()!=null)return;
        var server=client.getSingleplayerServer();
        var viewer=client.player.getUUID();
        if (++ticks > 450) throw new IllegalStateException("Jade did not synchronize resident fullness at phase "+phase);
        if (ticks==1) server.execute(()->{
            var level=server.overworld();
            var anchor=new BlockPos(8,-57,8);
            for (var at:BlockPos.betweenClosed(anchor.offset(-4,0,-4),anchor.offset(4,0,4)))
                level.setBlockAndUpdate(at,Blocks.SMOOTH_STONE.defaultBlockState());
            level.setBlockAndUpdate(anchor,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
            var resident=EntityType.VILLAGER.create(level,EntitySpawnReason.COMMAND);
            resident.snapTo(8.5,-56,8.5,0,0);
            resident.setNoAi(true);
            resident.setAge(0);
            level.addFreshEntity(resident);
            var data=ResidenceData.get(level);
            if (!"ok".equals(data.link(level,anchor,resident))) throw new IllegalStateException("Jade fixture resident could not register");
            data.setResidentHunger(resident.getUUID(),7);
            target=resident.getId();
            server.getPlayerList().getPlayer(viewer).teleportTo(level,8.5,-56,11.1,Set.of(),180,6,true);
        });
        var data=WailaClientRegistration.instance().getServerData();
        if (!(client.hitResult instanceof EntityHitResult hit) || hit.getEntity().getId()!=target || data==null
                || data.getIntOr("KraftCityFullness",-1)!=(phase==0?7:16) || !OverlayRenderer.shown) {
            stable=0;
            return;
        }
        if(++stable!=30)return;
        Screenshot.grab(new File("../build"),phase==0?"jade-fartura-parcial.png":"jade-fartura-cheia.png",
                client.getMainRenderTarget(),1,message->{});
        if (phase==0) {
            stable=0;
            phase=1;
            server.execute(()->{
                var level=server.overworld();
                ResidenceData.get(level).setResidentHunger(level.getEntity(target).getUUID(),16);
            });
        } else {
            System.out.println("JADE_RESIDENT_FULLNESS_SYNC_PASSED 7/16 -> 16/16");
            client.stop();
        }
    }
}
