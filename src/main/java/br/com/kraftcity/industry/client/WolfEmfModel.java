package br.com.kraftcity.industry.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.neoforged.fml.ModList;

/** Select EMF's vanilla model state before Minecraft applies its sitting pose. */
public final class WolfEmfModel {
    private static final Access ACCESS=find();

    private WolfEmfModel() {}

    public static int select(Object model,boolean resting,int previous){
        if(ACCESS==null||!ACCESS.root().getDeclaringClass().isInstance(model))return previous;
        try {
            var root=ACCESS.root().invoke(model);
            if(root==null)return previous;
            int current=ACCESS.variant().getInt(root);
            if(resting&&current!=0){
                ACCESS.setVariant().invoke(root,0);
                return current;
            }
            if(!resting&&current==0&&previous>0)ACCESS.setVariant().invoke(root,previous);
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return previous;
        }
        return previous;
    }

    private record Access(Method root,Field variant,Method setVariant) {}

    private static Access find(){
        if(!ModList.get().isLoaded("entity_model_features"))return null;
        try {
            var model=Class.forName("traben.entity_model_features.models.IEMFModel");
            var root=model.getMethod("emf$getEMFRootModel");
            return new Access(root,root.getReturnType().getField("currentModelVariant"),
                    root.getReturnType().getMethod("setVariantStateTo",int.class));
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return null;
        }
    }
    public static final class RestState extends net.minecraft.client.renderer.entity.state.WolfRenderState {
        public boolean resting;
    }
}
