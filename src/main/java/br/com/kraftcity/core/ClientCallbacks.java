package br.com.kraftcity.core;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

public final class ClientCallbacks {
    private ClientCallbacks() {}

    public static void run(Runnable callback) {
        if (FMLEnvironment.getDist() == Dist.CLIENT) {
            callback.run();
        }
    }
}
