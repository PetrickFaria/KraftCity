package br.com.kraftcity.aquarium;

import br.com.kraftcity.persistence.KraftEntityMetadata;
import br.com.kraftcity.persistence.KraftSavedData;

import br.com.residenciasaldeoes.mixin.MobBucketTypeAccessor;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import br.com.kraftcity.persistence.ItemMetadata;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Bucketable;
import net.minecraft.world.entity.animal.fish.TropicalFish;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MobBucketItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class AquariumBuckets {
    private static final String CONTENT = "KraftCityCapturedSquid";
    private static final String TOKEN = "KraftCitySquidCaptureToken";
    private static final String ANIMAL = "KraftCityCapturedAquaticAnimal";
    private static final String BOUND = "KraftCityAquariumBound";
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(net.minecraft.core.registries.Registries.ITEM, "residenciasaldeoes");
    public static final DeferredHolder<Item, Item> SQUID = ITEMS.register("squid_bucket", () -> new AquaticBucket(AquaticSpecies.SQUID, br.com.kraftcity.core.RegistryKeys.key(ITEMS, "squid_bucket")));
    public static final DeferredHolder<Item, Item> GLOW_SQUID = ITEMS.register("glow_squid_bucket", () -> new AquaticBucket(AquaticSpecies.GLOW_SQUID, br.com.kraftcity.core.RegistryKeys.key(ITEMS, "glow_squid_bucket")));

    public static final DeferredHolder<Item, Item> NAUTILUS = ITEMS.register("nautilus_bucket",
            () -> new AquaticBucket(AquaticSpecies.NAUTILUS, br.com.kraftcity.core.RegistryKeys.key(ITEMS, "nautilus_bucket")));

    private static final ClassValue<Boolean> STANDARD_RELEASE = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            for (var parent=type; parent!=MobBucketItem.class; parent=parent.getSuperclass()) {
                for (var method:parent.getDeclaredMethods()) {
                    var parameters=method.getParameterTypes();
                    // The descriptors also identify overrides in an obfuscated client.
                    if (Arrays.equals(parameters,new Class<?>[]{net.minecraft.world.entity.LivingEntity.class,Level.class,ItemStack.class,BlockPos.class})
                            || Arrays.equals(parameters,new Class<?>[]{net.minecraft.world.entity.LivingEntity.class,Level.class,BlockPos.class,BlockHitResult.class})
                            || Arrays.equals(parameters,new Class<?>[]{net.minecraft.world.entity.LivingEntity.class,Level.class,BlockPos.class,BlockHitResult.class,ItemStack.class})
                            || Arrays.equals(parameters,new Class<?>[]{Level.class,Player.class,InteractionHand.class})) return false;
                }
            }
            return true;
        }
    };

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
    }

    public static boolean capture(PlayerInteractEvent.EntityInteractSpecific event) {
        var player = event.getEntity();
        var stack = player.getItemInHand(event.getHand());
        if (!stack.is(Items.WATER_BUCKET) || !(event.getTarget() instanceof Mob animal) || !animal.isAlive()
                || animal.isVehicle() || animal.isPassenger() || animal.isLeashed()
                || !player.mayBuild() || player.isSpectator() || !player.level().mayInteract(player, animal.blockPosition())) return false;
        var species = AquaticSpecies.of(animal.getType());
        if (species == null || !(species.bucket() instanceof AquaticBucket)
                || animal instanceof TamableAnimal pet && pet.isTame()
                    && (pet.getOwnerReference() == null || !pet.getOwnerReference().matches(player))) return false;
        if (player.level() instanceof ServerLevel level) {
            var output = captureItem(species, animal);
            if (output.isEmpty()) return false;
            recordCapture(level, animal, output);
            player.setItemInHand(event.getHand(), ItemUtils.createFilledResult(stack, player, output, false));
            animal.playSound(SoundEvents.BUCKET_FILL_FISH, 1, 1);
            animal.discard();
        }
        event.setCancellationResult(player.level().isClientSide() ? InteractionResult.SUCCESS : InteractionResult.CONSUME);
        return true;
    }

    static void loadCustomBucket(Mob animal, ItemStack stack) {
        var tag = ItemMetadata.copy(stack);
        if (tag != null) tag.getCompound(CONTENT).ifPresent(data -> animal.load(TagValueInput.create(
                ProblemReporter.DISCARDING, animal.registryAccess(), data)));
    }

    public static boolean supports(ItemStack stack) {
        if (stack.isEmpty() || isBound(stack)) return false;
        if (AquaticSpecies.of(stack)!=null) return true;
        if (!(stack.getItem() instanceof MobBucketItem bucket)) return false;
        try {
            return bucket.getContent().defaultFluidState().is(FluidTags.WATER)&&STANDARD_RELEASE.get(bucket.getClass());
        } catch (RuntimeException | LinkageError incompatible) {
            return false;
        }
    }

    public static boolean canInsert(ServerLevel level,ItemStack stack) {
        if(!canEmpty(level,stack))return false;
        return AquaticSpecies.of(stack)!=null||fromBucket(level,stack)!=null;
    }

    static Mob fromBucket(ServerLevel level,ItemStack stack) {
        if (!supports(stack)) return null;
        try {
            var species=AquaticSpecies.of(stack);
            if (species!=null) return species.fromBucket(level,stack);
            var type=((MobBucketTypeAccessor)stack.getItem()).kraftcity$bucketEntityType();
            if (type==null||!(type.create(level, EntitySpawnReason.BUCKET) instanceof Mob animal)||!(animal instanceof Bucketable bucketable)
                    || !animal.canBreatheUnderwater()) return null;
            restoreVanillaBucketData(animal, bucketable, stack);
            if (!bucketable.getBucketItemStack().is(stack.getItem())) return null;
            bucketable.setFromBucket(true);
            restoreIdentity(animal,stack);
            if (stack.has(DataComponents.CUSTOM_NAME)) animal.setCustomName(stack.getHoverName());
            animal.setPersistenceRequired();
            return animal;
        } catch (RuntimeException | LinkageError incompatible) {
            return null;
        }
    }

    static void restoreVanillaBucketData(Mob animal, Bucketable bucketable, ItemStack stack) {
        var bucketData = stack.get(DataComponents.BUCKET_ENTITY_DATA);
        var tag = bucketData == null ? new CompoundTag() : bucketData.copyTag();
        var legacyVariant = tag.getInt("BucketVariantTag");
        if (animal instanceof TropicalFish && legacyVariant.isPresent()) {
            var variant = new TropicalFish.Variant(legacyVariant.get());
            stack = stack.copy();
            if (!stack.has(DataComponents.TROPICAL_FISH_PATTERN)) stack.set(DataComponents.TROPICAL_FISH_PATTERN, variant.pattern());
            if (!stack.has(DataComponents.TROPICAL_FISH_BASE_COLOR)) stack.set(DataComponents.TROPICAL_FISH_BASE_COLOR, variant.baseColor());
            if (!stack.has(DataComponents.TROPICAL_FISH_PATTERN_COLOR)) stack.set(DataComponents.TROPICAL_FISH_PATTERN_COLOR, variant.patternColor());
        }
        animal.applyComponentsFromItemStack(stack);
        bucketable.loadFromBucketTag(tag);
    }

    static ItemStack representation(ItemStack source, UUID animalId) {
        var stack = source.copy();
        ItemMetadata.update(stack, tag -> {
            tag.remove(ANIMAL);
            tag.remove(TOKEN);
            tag.store(BOUND, UUIDUtil.CODEC, animalId);
        });
        return stack;
    }

    public static boolean isBound(ItemStack stack) {
        return ItemMetadata.copyOrEmpty(stack).read(BOUND, UUIDUtil.CODEC).isPresent();
    }

    static boolean represents(ItemStack stack, UUID animal) {
        return ItemMetadata.copyOrEmpty(stack).read(BOUND, UUIDUtil.CODEC).filter(animal::equals).isPresent();
    }

    static ItemStack captureItem(AquaticSpecies species, Mob animal) {
        return captureItem(new ItemStack(species.bucket()),animal);
    }

    static ItemStack captureItem(ItemStack receipt, Mob animal) {
        var stack=receipt.copy();
        ItemMetadata.update(stack, tag -> tag.remove(BOUND));
        if (animal instanceof Bucketable bucketable) {
            try {
                if (!bucketable.getBucketItemStack().is(stack.getItem())) return ItemStack.EMPTY;
                bucketable.saveToBucketTag(stack);
            } catch (RuntimeException | LinkageError incompatible) {
                return ItemStack.EMPTY;
            }
        } else {
            var species = AquaticSpecies.of(animal.getType());
            if (!(stack.getItem() instanceof AquaticBucket) || species == null || !stack.is(species.bucket())) return ItemStack.EMPTY;
        }
        if (animal.hasCustomName()) stack.set(DataComponents.CUSTOM_NAME, animal.getCustomName());
        else stack.remove(DataComponents.CUSTOM_NAME);
        ItemMetadata.update(stack, tag -> {
            tag.store(ANIMAL, UUIDUtil.CODEC, animal.getUUID());
            tag.store(TOKEN, UUIDUtil.CODEC, UUID.randomUUID());
            if (stack.getItem() instanceof AquaticBucket) {
                var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, animal.registryAccess());
                animal.saveWithoutId(output);
                var data = output.buildResult();
                for (var key : java.util.List.of("Pos", "Motion", "Rotation", "Leash", "Passengers")) data.remove(key);
                AquariumAnimals.clearTags(KraftEntityMetadata.storedData(data));
                tag.put(CONTENT, data);
            }
        });
        return stack;
    }

    static void recordCapture(ServerLevel level, Mob animal, ItemStack stack) {
        var ledger = ledger(level);
        ledger.captured.put(animal.getUUID(), ItemMetadata.copyOrEmpty(stack).read(TOKEN, UUIDUtil.CODEC).orElseThrow());
        ledger.setDirty();
    }

    static void restoreIdentity(Mob animal, ItemStack stack) {
        ItemMetadata.copyOrEmpty(stack).read(ANIMAL, UUIDUtil.CODEC).ifPresent(animal::setUUID);
    }

    public static boolean canEmpty(ServerLevel level, ItemStack stack) {
        if (isBound(stack)) return false;
        var tag = ItemMetadata.copy(stack);
        if (tag == null || !tag.contains(ANIMAL)) return true;
        if (!tag.read(ANIMAL, UUIDUtil.CODEC).isPresent() || !tag.read(TOKEN, UUIDUtil.CODEC).isPresent()) return false;
        var id = tag.read(ANIMAL, UUIDUtil.CODEC).orElseThrow();
        if (!tag.read(TOKEN, UUIDUtil.CODEC).orElseThrow().equals(ledger(level).captured.get(id))) return false;
        for (var world : level.getServer().getAllLevels()) if (world.getEntity(id) != null) return false;
        return true;
    }

    public static boolean emptyCapturedVanilla(ServerLevel level, ItemStack stack, BlockPos pos) {
        if (isBound(stack)) return true;
        if (!ItemMetadata.copyOrEmpty(stack).contains(ANIMAL)) return false;
        if (canEmpty(level, stack)) {
            var animal = fromBucket(level, stack);
            if (animal != null) {
                animal.setPos(Vec3.atBottomCenterOf(pos));
                release(level, animal, stack, () -> level.addFreshEntity(animal));
            }
        }
        return true;
    }

    static boolean release(ServerLevel level, Mob animal, ItemStack stack, BooleanSupplier commit) {
        var tag = ItemMetadata.copy(stack);
        if (isBound(stack)) return false;
        if (tag == null || !tag.contains(CONTENT) && !tag.contains(ANIMAL)) return commit.getAsBoolean();
        if (!tag.read(TOKEN, UUIDUtil.CODEC).isPresent()) return false;
        CaptureLedger ledger = ledger(level);
        UUID id = animal.getUUID(), token = tag.read(TOKEN, UUIDUtil.CODEC).orElseThrow();
        if (!ledger.captured.remove(id, token)) return false;
        boolean finished = false;
        try {
            for (var world : level.getServer().getAllLevels())
                if (world.getEntity(id) != null) return false;
            finished = commit.getAsBoolean();
            return finished;
        } finally {
            if (!finished) ledger.captured.put(id, token);
            ledger.setDirty();
        }
    }

    private static CaptureLedger ledger(ServerLevel level) {
        return KraftSavedData.get(level.getServer().overworld(), CaptureLedger.TYPE);
    }

    private static final class CaptureLedger extends SavedData {
        private static final SavedDataType<CaptureLedger> TYPE = KraftSavedData.type(
                "kraftcity_aquarium_captures", CaptureLedger::new, CaptureLedger::load, CaptureLedger::save);
        final Map<UUID, UUID> captured = new HashMap<>();

        static CaptureLedger load(CompoundTag tag) {
            var ledger = new CaptureLedger();
            for (Tag value : tag.getListOrEmpty("captures")) {
                var entry = (CompoundTag)value;
                if (entry.read("animal", net.minecraft.core.UUIDUtil.CODEC).isPresent() && entry.read("token", net.minecraft.core.UUIDUtil.CODEC).isPresent())
                    ledger.captured.put(entry.read("animal", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(), entry.read("token", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
            }
            return ledger;
        }

        private CompoundTag save(CompoundTag tag) {
            var entries = new ListTag();
            captured.forEach((animal, token) -> {
                var entry = new CompoundTag();
                entry.store("animal", net.minecraft.core.UUIDUtil.CODEC, animal);
                entry.store("token", net.minecraft.core.UUIDUtil.CODEC, token);
                entries.add(entry);
            });
            tag.put("captures", entries);
            return tag;
        }
    }

    private static final class AquaticBucket extends BucketItem {
        private final AquaticSpecies species;

        AquaticBucket(AquaticSpecies species, net.minecraft.resources.ResourceKey<Item> key) {
            super(Fluids.WATER, new Item.Properties().stacksTo(1).craftRemainder(Items.BUCKET).setId(key));
            this.species = species;
        }

        @Override
        public boolean emptyContents(net.minecraft.world.entity.LivingEntity player, Level world, BlockPos pos, BlockHitResult hit, ItemStack stack) {
            if (isBound(stack) || !world.hasChunkAt(pos) || !world.getWorldBorder().isWithinBounds(pos)
                    || world.environmentAttributes().getValue(net.minecraft.world.attribute.EnvironmentAttributes.WATER_EVAPORATES,pos)) return false;
            var state = world.getBlockState(pos);
            if (!state.getFluidState().is(FluidTags.WATER) && !state.canBeReplaced(Fluids.WATER)) {
                if (hit == null) return false;
                var adjacent = hit.getBlockPos().relative(hit.getDirection());
                return !pos.equals(adjacent) && emptyContents(player, world, adjacent, null, stack);
            }
            if (!(world instanceof ServerLevel level)) return true;
            var animal = species.fromBucket(level, stack);
            if (animal == null) return false;
            animal.setPos(Vec3.atBottomCenterOf(pos));
            if (level.getBlockCollisions(animal, animal.getBoundingBox()).iterator().hasNext()) return false;
            return release(level, animal, stack, () -> {
                boolean wet = state.getFluidState().is(FluidTags.WATER);
                // This phase places only the water. The outer transaction already claimed the animal's token.
                if (!wet && !super.emptyContents(player, level, pos, null, ItemStack.EMPTY)) return false;
                if (level.getFluidState(pos).is(FluidTags.WATER) && level.addFreshEntity(animal)) {
                    if (wet) playEmptySound(player, level, pos);
                    return true;
                }
                if (!wet && level.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.WATER))
                    level.setBlockAndUpdate(pos, state);
                return false;
            });
        }

        @Override protected void playEmptySound(net.minecraft.world.entity.LivingEntity player, LevelAccessor level, BlockPos pos) {
            level.playSound(player instanceof Player p ? p : null, pos, SoundEvents.BUCKET_EMPTY_FISH, SoundSource.BLOCKS, 1, 1);
        }
    }

    private AquariumBuckets() {}
}
