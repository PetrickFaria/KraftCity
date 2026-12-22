package br.com.residenciasaldeoes.client;

import br.com.residenciasaldeoes.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import java.util.List;

public final class ResidencePreview {
    private static List<ModNetwork.PreviewEntry> entries=List.of();
    private ResidencePreview(){}
    public static void setEntries(List<ModNetwork.PreviewEntry> next){entries=List.copyOf(next);}
    public static void extract(net.minecraft.world.phys.Vec3 camera){
        if(entries.isEmpty())return;
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null)return;
        double renderDistance=mc.options.renderDistance().get()*16.0+16.0;
        for(var e:entries){
            if(!e.permanent()||!mc.level.dimension().identifier().equals(e.dimension()))continue;
            BlockPos pos=e.pos();int r=e.size()/2;
            if(camera.distanceToSqr(pos.getX()+.5,pos.getY()+1+e.height()*.5,pos.getZ()+.5)>renderDistance*renderDistance)continue;
            AABB box=new AABB(-r,1,-r,r+1,1+e.height(),r+1).move(pos);
            br.com.kraftcity.client.WorldPreviews.box(box,.08F,.88F,.42F,.95F,.035F,3F);
        }
    }
}
