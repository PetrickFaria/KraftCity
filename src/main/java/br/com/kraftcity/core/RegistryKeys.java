package br.com.kraftcity.core;

import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Builds the content key before NeoForge binds the deferred registry entry. */
public final class RegistryKeys {
    private RegistryKeys() {}

    public static <T> ResourceKey<T> key(DeferredRegister<T> registry, String path) {
        return ResourceKey.create(registry.getRegistryKey(),
                Identifier.fromNamespaceAndPath(registry.getNamespace(), path));
    }
}
