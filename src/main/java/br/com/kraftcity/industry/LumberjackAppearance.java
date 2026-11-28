package br.com.kraftcity.industry;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.residenciasaldeoes.data.ResidenceData;
import br.com.residenciasaldeoes.network.ModNetwork;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraftforge.fml.loading.FMLPaths;

public final class LumberjackAppearance {
    private static final Set<java.nio.file.Path> MISSING = new HashSet<>();
    private static final java.util.Map<java.nio.file.Path,Long> RETRY_AFTER = new java.util.HashMap<>();

    private LumberjackAppearance(){}

    public static void update(ServerLevel level, EmploymentData.Station station, Villager worker){
        if(worker.tickCount%20==0)update(level,station,worker,FMLPaths.CONFIGDIR.get().resolve("residenciasaldeoes").resolve("skins"));
    }

    static void update(ServerLevel level,EmploymentData.Station station,Villager worker,java.nio.file.Path gallery){
        var data=ResidenceData.get(level);
        var id=worker.getUUID();
        if(data.skinOrigin(id)==ResidenceData.SkinOrigin.MANUAL)return;
        var current=data.residentSkin(id);
        if(station==null||station.profession!=Profession.LUMBERJACK){
            if(data.skinOrigin(id)==ResidenceData.SkinOrigin.AUTOMATIC){
                data.setAutomaticSkin(id,"",new byte[0]);
                ModNetwork.clearSkin(id);
            }
            return;
        }
        String key="A-Lenhador-"+IndustrialRules.level(level,station);
        if(current!=null&&key.equals(current.key()))return;
        var path=gallery.resolve(key+".png");
        long now=System.nanoTime();
        if(now<RETRY_AFTER.getOrDefault(path,Long.MIN_VALUE))return;
        try{
            if(Files.isRegularFile(path)&&Files.size(path)<=ModNetwork.MAX_SKIN_BYTES){
                try(var stream=Files.newInputStream(path)){
                    byte[] png=stream.readNBytes(ModNetwork.MAX_SKIN_BYTES+1);
                    if(png.length>0&&png[0]==(byte)137&&ModNetwork.validSkinPayload(png)){
                        data.setAutomaticSkin(id,key,png);
                        MISSING.remove(path);
                        RETRY_AFTER.remove(path);
                        ModNetwork.broadcastSkin(id,data.residentSkin(id));
                        return;
                    }
                }
            }
        }catch(IOException ignored){}
        RETRY_AFTER.put(path,now+java.util.concurrent.TimeUnit.SECONDS.toNanos(10));
        if(MISSING.add(path))LogUtils.getLogger().info("Skin automática indisponível ou inválida: {}",path);
    }
}
