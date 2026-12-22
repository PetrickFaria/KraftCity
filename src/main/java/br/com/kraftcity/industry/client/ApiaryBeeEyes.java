package br.com.kraftcity.industry.client;

import br.com.kraftcity.industry.ApiaryBeeAppearance;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.animal.bee.BeeModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.entity.state.BeeRenderState;
import net.minecraft.client.renderer.entity.BeeRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="residenciasaldeoes",value=Dist.CLIENT)
public final class ApiaryBeeEyes extends RenderLayer<BeeRenderState,BeeModel> {
    private static final Identifier EYES=Identifier.fromNamespaceAndPath("residenciasaldeoes","textures/entity/apiary_bee_eyes.png");
    private static final Identifier CUSTOM_MODEL=Identifier.fromNamespaceAndPath("minecraft","optifine/cem/bee.jem");
    private static final Identifier CUSTOM_MODEL_EMF=Identifier.fromNamespaceAndPath("minecraft","emf/cem/bee.jem");
    private final BeeRenderer renderer;
    private final Map<Bee,Integer> sparkles=new WeakHashMap<>();

    private ApiaryBeeEyes(BeeRenderer renderer){
        super(renderer);
        this.renderer=renderer;
    }

    @SubscribeEvent public static void register(EntityRenderersEvent.AddLayers event){
        BeeRenderer renderer=event.getEntityRenderer(net.minecraft.world.entity.EntityTypes.BEE);
        if(renderer!=null)renderer.addLayer(new ApiaryBeeEyes(renderer));
    }

    @Override public void submit(PoseStack pose, SubmitNodeCollector collector, int light, BeeRenderState state,
                                 float yaw, float pitch) {
        if (!(state instanceof RenderState residentState) || residentState.bee == null) return;
        var bee = residentState.bee;
        if(bee.isInvisible()||bee.isAngry()||!((ApiaryBeeAppearance)bee).kraftcity$isBonded())return;
        var resources=Minecraft.getInstance().getResourceManager();
        var texture=resources.getResource(renderer.getTextureLocation(state));
        if(texture.filter(resource->(resource.sourcePackId().equals("vanilla") || resource.sourcePackId().equals("Default"))).isPresent()
            &&resources.getResource(CUSTOM_MODEL).isEmpty()&&resources.getResource(CUSTOM_MODEL_EMF).isEmpty()){
            collector.submitModel(getParentModel(), state, pose, RenderTypes.entityCutout(EYES), light, OverlayTexture.NO_OVERLAY, -1);
        }else if(bee.tickCount>=sparkles.getOrDefault(bee,0)){
            sparkles.put(bee,bee.tickCount+80);
            Minecraft.getInstance().level.addParticle(ParticleTypes.END_ROD,bee.getX(),bee.getY()+bee.getBbHeight()+.13,bee.getZ(),0,.01,0);
        }
    }
    public static final class RenderState extends BeeRenderState {
        public Bee bee;
    }
}
