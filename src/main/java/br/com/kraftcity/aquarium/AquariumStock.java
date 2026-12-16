package br.com.kraftcity.aquarium;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.industry.IndustrialRules;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;

/** The inventory stack is a receipt while its animal is in the world and a filled bucket on collection. */
public final class AquariumStock {
    private static final int LEGACY_RETURNS = 16;
    private static final Set<UUID> CHANGING = new HashSet<>();

    public static boolean linked(EmploymentData.Station post, int slot) {
        return AquariumAnimals.link(post, slot).hasUUID("animal");
    }

    public static void prepare(ServerLevel level, EmploymentData.Station post) {
        returnLegacyItem(level, post, LEGACY_RETURNS);
        for (int slot = 0; slot < AquaristWork.MAX_ANIMALS; slot++) {
            var bond = AquariumAnimals.link(post, slot);
            var stack = post.getItem(slot);
            if (!bond.hasUUID("animal")) {
                if (AquariumBuckets.isBound(stack)) post.setItem(slot, ItemStack.EMPTY);
                continue;
            }
            var animalId = bond.getUUID("animal");
            if (AquariumBuckets.represents(stack, animalId)) continue;
            int species = bond.getInt("species");
            var types = AquaticSpecies.values();
            if (species < 0 || species >= types.length) continue;
            if (!stack.isEmpty() && !AquariumBuckets.isBound(stack) && !returnLegacyItem(level, post, slot)) continue;
            var animal = AquariumAnimals.linked(level, post, bond);
            post.setItem(slot, AquariumBuckets.representation(types[species], animalId, animal));
        }
    }

    private static boolean returnLegacyItem(ServerLevel level, EmploymentData.Station post, int slot) {
        var stack = post.getItem(slot);
        if (stack.isEmpty()) return true;
        var item = new ItemEntity(level, post.pos.getX() + .5, post.pos.getY() + 1.1, post.pos.getZ() + .5, stack.copy());
        item.setDefaultPickUpDelay();
        if (!level.addFreshEntity(item)) return false;
        post.setItem(slot, ItemStack.EMPTY);
        return true;
    }

    public static boolean collect(ServerLevel level, EmploymentData.Station post, int slot, Predicate<ItemStack> accept) {
        if (slot < 0 || slot >= AquaristWork.MAX_ANIMALS || !CHANGING.add(post.id)) return false;
        try {
            var animal = AquariumAnimals.linked(level, post, AquariumAnimals.link(post, slot));
            var species = animal == null ? null : AquaticSpecies.of(animal.getType());
            if (species == null) {
                if (linked(post, slot)) AquaristWork.status(post, "Aguardando o carregamento do animal vinculado.");
                return false;
            }
            var output = AquariumBuckets.captureItem(species, animal);
            // Both the destination and the entity change on the server thread, before the menu is synchronized.
            if (!accept.test(output)) return false;
            AquariumBuckets.recordCapture(level, animal, output);
            AquariumAnimals.unlink(level, post, slot);
            animal.discard();
            AquaristWork.status(post, species.label + " recolhido.");
            return true;
        } finally {
            CHANGING.remove(post.id);
        }
    }

    public static boolean stock(ServerLevel level, EmploymentData.Station post) {
        if (post.worker == null || !(level.getEntity(post.worker) instanceof Villager worker)
                || !AquaristWork.current(level, post, worker) || !CHANGING.add(post.id)) return false;
        try {
            int capacity = AquaristWork.capacity(IndustrialRules.level(level, post));
            for (int index = 0; index < capacity; index++) {
                var original = post.getItem(index);
                var species = AquaticSpecies.of(original);
                if (species == null || original.getCount() != 1 || linked(post, index)
                        || AquariumBuckets.isBound(original)) continue;
                var snapshot = original.copy();
                var animal = species.fromBucket(level, snapshot);
                if (animal == null) continue;
                var point = AquariumWater.birthSite(level, animal, post.pos, null);
                if (point == null) {
                    AquaristWork.status(post, "Aguardando espaço aquático para soltar o animal.");
                    continue;
                }
                final int slot = index;
                if (!br.com.kraftcity.industry.IndustrialWork.allowed(level, post, worker, new BlockPos(point), null, "aquarium_release")
                        || !AquaristWork.current(level, post, worker) || !AquariumWater.wet(level, new BlockPos(point))
                        || !ItemStack.matches(post.getItem(slot), snapshot)) continue;
                animal.setPos(point);
                if (AquariumBuckets.release(level, animal, snapshot, () -> {
                    if (!level.addFreshEntity(animal)) return false;
                    if (!AquaristWork.current(level, post, worker) || !ItemStack.matches(post.getItem(slot), snapshot)
                            || linked(post, slot)) {
                        animal.discard();
                        return false;
                    }
                    AquariumAnimals.bind(post, slot, species, animal);
                    post.setItem(slot, AquariumBuckets.representation(species, animal.getUUID(), animal));
                    return true;
                })) {
                    AquaristWork.status(post, species.label + " vinculado.");
                    return true;
                }
            }
            return false;
        } finally {
            CHANGING.remove(post.id);
        }
    }

    private AquariumStock() {}
}
