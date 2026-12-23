package br.com.kraftcity.client;

import java.lang.reflect.Method;
import net.neoforged.fml.ModList;

public final class ShaderPasses {
    private static final boolean IRIS_LOADED = ModList.get().isLoaded("iris");
    private static final IrisShadowQuery IRIS = IRIS_LOADED ? findIrisApi() : null;

    private ShaderPasses() {
    }

    public static boolean isShadowPass() {
        if (!IRIS_LOADED) return false;
        if (IRIS == null) return true;
        try {
            return (boolean) IRIS.shadowPass().invoke(IRIS.api());
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return true;
        }
    }

    private static IrisShadowQuery findIrisApi() {
        try {
            var apiType = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            return new IrisShadowQuery(apiType.getMethod("getInstance").invoke(null), apiType.getMethod("isRenderingShadowPass"));
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return null;
        }
    }

    private record IrisShadowQuery(Object api, Method shadowPass) {
    }
}
