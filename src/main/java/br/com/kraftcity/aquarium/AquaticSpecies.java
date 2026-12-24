package br.com.kraftcity.aquarium;

import java.util.function.Supplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Bucketable;
import net.minecraft.world.entity.animal.nautilus.Nautilus;
import net.minecraft.world.entity.animal.fish.TropicalFish;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public enum AquaticSpecies {
    TROPICAL_FISH("tropical_fish", "Peixe Tropical", net.minecraft.world.entity.EntityType.TROPICAL_FISH, () -> Items.TROPICAL_FISH_BUCKET),
    AXOLOTL("axolotl", "Axolote", net.minecraft.world.entity.EntityType.AXOLOTL, () -> Items.AXOLOTL_BUCKET),
    SQUID("squid", "Lula", net.minecraft.world.entity.EntityType.SQUID, () -> AquariumBuckets.SQUID.get()),
    GLOW_SQUID("glow_squid", "Lula Brilhante", net.minecraft.world.entity.EntityType.GLOW_SQUID, () -> AquariumBuckets.GLOW_SQUID.get()),
    COD("cod", "Bacalhau", net.minecraft.world.entity.EntityType.COD, () -> Items.COD_BUCKET),
    SALMON("salmon", "Salmão", net.minecraft.world.entity.EntityType.SALMON, () -> Items.SALMON_BUCKET),
    PUFFERFISH("pufferfish", "Baiacu", net.minecraft.world.entity.EntityType.PUFFERFISH, () -> Items.PUFFERFISH_BUCKET),
    NAUTILUS("nautilus", "Náutilo", EntityType.NAUTILUS, () -> AquariumBuckets.NAUTILUS.get());

    final String key;
    public final String label;
    final EntityType<? extends Mob> type;
    private final Supplier<Item> bucket;

    AquaticSpecies(String key, String label, EntityType<? extends Mob> type, Supplier<Item> bucket) {
        this.key = key;
        this.label = label;
        this.type = type;
        this.bucket = bucket;
    }

    public Item bucket() {
        return bucket.get();
    }

    public static AquaticSpecies of(ItemStack stack) {
        for (var species : values()) if (stack.is(species.bucket())) return species;
        return null;
    }

    static AquaticSpecies of(EntityType<?> type) {
        for (var species : values()) if (species.type == type) return species;
        return null;
    }

    Mob fromBucket(ServerLevel level, ItemStack stack) {
        Mob animal = type.create(level, net.minecraft.world.entity.EntitySpawnReason.BUCKET);
        if (animal instanceof Bucketable vanilla) {
            AquariumBuckets.restoreVanillaBucketData(animal, vanilla, stack);
            vanilla.setFromBucket(true);
        } else if (animal != null) {
            AquariumBuckets.loadCustomBucket(animal, stack);
        }
        if (animal != null) {
            AquariumBuckets.restoreIdentity(animal, stack);
            if (stack.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)) animal.setCustomName(stack.getHoverName());
            animal.setPersistenceRequired();
        }
        return animal;
    }

    Mob offspring(ServerLevel level, Mob first, Mob second) {
        if (first instanceof Axolotl axolotl && second instanceof Axolotl mate) {
            var child = axolotl.getBreedOffspring(level, mate);
            if (child != null) child.setAge(-24000);
            return child;
        }
        if (first instanceof Nautilus nautilus && second instanceof Nautilus mate) {
            if (!nautilus.isTame() || !mate.isTame() || !java.util.Objects.equals(nautilus.getOwnerReference(), mate.getOwnerReference())) return null;
            var child = nautilus.getBreedOffspring(level, mate);
            if (child != null) child.setAge(-24000);
            return child;
        }
        var child = type.create(level, net.minecraft.world.entity.EntitySpawnReason.BREEDING);
        if (child instanceof TropicalFish fish) {
            var parent = (TropicalFish)(level.getRandom().nextBoolean() ? first : second);
            var inherited = new ItemStack(Items.TROPICAL_FISH_BUCKET);
                inherited.set(net.minecraft.core.component.DataComponents.TROPICAL_FISH_PATTERN,parent.getPattern());
                inherited.set(net.minecraft.core.component.DataComponents.TROPICAL_FISH_BASE_COLOR,parent.getBaseColor());
                inherited.set(net.minecraft.core.component.DataComponents.TROPICAL_FISH_PATTERN_COLOR,parent.getPatternColor());
                fish.applyComponentsFromItemStack(inherited);
        }
        return child;
    }
}
