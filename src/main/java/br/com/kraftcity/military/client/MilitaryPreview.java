package br.com.kraftcity.military.client;

import br.com.kraftcity.military.Military;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

public final class MilitaryPreview {
    public static boolean enabled(BlockPos pos) {
        return br.com.kraftcity.employment.client.LimitRenderer.mode(pos) == br.com.kraftcity.logistics.LimitViews.Mode.AREA;
    }

    public static void extract(net.minecraft.world.phys.Vec3 camera){
        var level=Minecraft.getInstance().level;
        if(level==null)return;
        var posts=br.com.kraftcity.employment.client.LimitRenderer.shown(br.com.kraftcity.logistics.LimitViews.System.MILITARY);
        for(var pos:posts){
            var bounds=Military.areaBounds(pos);
            if(bounds.inflate(96).contains(camera)){
                br.com.kraftcity.client.WorldPreviews.box(bounds,1F,.13F,.15F,.8F,.035F,1F);
            }
        }
    }

    private MilitaryPreview(){}
}
