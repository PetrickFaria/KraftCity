package br.com.kraftcity.core;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class ClientCallbacks {
    private ClientCallbacks() {}

    public static void run(Runnable callback) {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            callback.run();
        }
    }
}
