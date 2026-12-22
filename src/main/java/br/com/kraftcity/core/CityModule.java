package br.com.kraftcity.core;

import net.minecraft.resources.Identifier;

/** Block/UI module availability; profession production remains a separate stage. */
public enum CityModule {
    RESIDENTIAL("residential", true),
    INDUSTRIAL("industrial", true),
    COMMERCIAL("commercial", true),
    MILITARY("military", true),
    BUILDER("builder", true);

    private final Identifier id;
    private final boolean implemented;

    CityModule(String path, boolean implemented) {
        this.id = Identifier.fromNamespaceAndPath("kraftcity", path);
        this.implemented = implemented;
    }

    public Identifier id() { return id; }
    public boolean implemented() { return implemented; }
}
