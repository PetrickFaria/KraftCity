package br.com.kraftcity.residential;

import net.neoforged.bus.api.IEventBus;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;

/** Keeps the approved residential registries and event handlers together. */
public final class ResidentialModule {
    private ResidentialModule() {}

    public static void initialize(IEventBus bus, net.neoforged.fml.ModContainer context) {
        new ResidenciasDosAldeoes(bus, context);
    }
}
