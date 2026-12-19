package br.com.kraftcity.aquarium;

import java.util.function.Supplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Bucketable;
import net.minecraft.world.entity.animal.TropicalFish;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public enum AquaticSpecies {
    TROPICAL_FISH("tropical_fish", "Peixe Tropical", EntityType.TROPICAL_FISH, () -> Items.TROPICAL_FISH_BUCKET),
    AXOLOTL("axolotl", "Axolote", EntityType.AXOLOTL, () -> Items.AXOLOTL_BUCKET),
    SQUID("squid", "Lula", EntityType.SQUID, () -> AquariumBuckets.SQUID.get()),
    GLOW_SQUID("glow_squid", "Lula Brilhante", EntityType.GLOW_SQUID, () -> AquariumBuckets.GLOW_SQUID.get()),
    COD("cod", "Bacalhau", EntityType.COD, () -> Items.COD_BUCKET),
    SALMON("salmon", "Salmão", EntityType.SALMON, () -> Items.SALMON_BUCKET),
    PUFFERFISH("pufferfish", "Baiacu", EntityType.PUFFERFISH, () -> Items.PUFFERFISH_BUCKET);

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
        Mob animal = type.create(level);
        if (animal instanceof Bucketable vanilla) {
            if (stack.hasTag()) vanilla.loadFromBucketTag(stack.getTag());
            if (animal instanceof TropicalFish fish && stack.hasTag() && stack.getTag().contains("BucketVariantTag", 3))
                fish.setVariant(stack.getTag().getInt("BucketVariantTag"));
            vanilla.setFromBucket(true);
        } else if (animal != null) {
            AquariumBuckets.loadSquid(animal, stack);
        }
        if (animal != null) {
            AquariumBuckets.restoreIdentity(animal, stack);
            if (stack.hasCustomHoverName()) animal.setCustomName(stack.getHoverName());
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
        var child = type.create(level);
        if (child instanceof TropicalFish fish) {
            var parent = (TropicalFish)(level.random.nextBoolean() ? first : second);
            fish.setVariant(parent.getVariant());
        }
        return child;
    }
}
