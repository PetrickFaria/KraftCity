package br.com.kraftcity.industry.client;

import br.com.kraftcity.industry.IndustryNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.neoforged.fml.ModList;
import net.minecraft.world.phys.AABB;
import java.util.List;

public final class WorkPreview {
    private static List<IndustryNetwork.Bound> entries=List.of();
    private WorkPreview(){}
    public static void set(List<IndustryNetwork.Bound> next){entries=List.copyOf(next);}
    static boolean shouldRender(boolean permanentEnabled,boolean playerInside){return permanentEnabled||playerInside;}
    public static void extract(net.minecraft.world.phys.Vec3 camera) {
        if(entries.isEmpty())return;
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null)return;
        double renderDistance=mc.options.renderDistance().get()*16.0+16.0;
        for(var e:entries){
            if(!mc.level.dimension().identifier().equals(e.dimension()))continue;
            BlockPos pos=e.pos();int r=e.size()/2;
            if(camera.distanceToSqr(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)>renderDistance*renderDistance)continue;
            AABB box=e.aquarist()?br.com.kraftcity.aquarium.AquaristWork.bounds(BlockPos.ZERO):e.miner()?br.com.kraftcity.industry.MinerWork.circulation(BlockPos.ZERO):e.fisherman()?br.com.kraftcity.industry.FishermanWork.bounds(BlockPos.ZERO):e.baker()?br.com.kraftcity.commerce.CommercialWork.area(BlockPos.ZERO,e.grill()):e.collector()?br.com.kraftcity.industry.LumberjackWork.collectorBounds(BlockPos.ZERO,e.size()):e.lumberjack()?br.com.kraftcity.industry.LumberjackWork.bounds(BlockPos.ZERO,e.size()):e.farmer()?new AABB(-r,1,-r,r+1,br.com.kraftcity.industry.FarmerWork.HEIGHT+1,r+1):e.apiary()?br.com.kraftcity.industry.IndustrialRules.apiaryBounds(BlockPos.ZERO,e.size()):e.butcher()?br.com.kraftcity.industry.IndustrialRules.butcherBounds(BlockPos.ZERO,e.size()):new AABB(-r,-2,-r,r+1,3,r+1);
            double playerX=mc.player.getX()-pos.getX(),playerY=mc.player.getY()-pos.getY(),playerZ=mc.player.getZ()-pos.getZ();
            boolean playerInside=playerX>=box.minX&&playerX<box.maxX&&playerY>=box.minY&&playerY<box.maxY&&playerZ>=box.minZ&&playerZ<box.maxZ;
            if(!shouldRender(true,playerInside))continue;
            float red=e.baker()?1F:.12F,green=e.baker()?.84F:.42F,blue=e.baker()?.18F:1F;
            br.com.kraftcity.client.WorldPreviews.box(box.move(pos),red,green,blue,.95F,.035F,3F);
            if(e.aquarist())br.com.kraftcity.client.WorldPreviews.box(
                    br.com.kraftcity.aquarium.AquariumAnimals.territory(pos),.27F,.79F,.76F,.65F,0F,3F);
        }
    }
    public static boolean isOculusShadowPass(){
        if(!ModList.get().isLoaded("oculus"))return false;
        try{
            Class<?> state=Class.forName("net.coderbot.iris.shadows.ShadowRenderingState",false,WorkPreview.class.getClassLoader());
            return (Boolean)state.getMethod("areShadowsCurrentlyBeingRendered").invoke(null);
        }catch(ReflectiveOperationException|LinkageError unavailable){
            // If Oculus is present but its shadow state cannot be queried, fail closed:
            // do not submit preview vertices into an unknown shader vertex format.
            return true;
        }
    }
}
