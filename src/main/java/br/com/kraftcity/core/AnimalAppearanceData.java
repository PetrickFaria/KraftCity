package br.com.kraftcity.core;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public final class AnimalAppearanceData {
    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, ResidenciasDosAldeoes.MODID);

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Boolean>> BONDED_BEE =
            TYPES.register("bonded_bee", () -> AttachmentType.builder(() -> false).sync(ByteBufCodecs.BOOL).build());
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Boolean>> RESTING_WOLF =
            TYPES.register("resting_wolf", () -> AttachmentType.builder(() -> false).sync(ByteBufCodecs.BOOL).build());

    private AnimalAppearanceData() {
    }

    public static void register(IEventBus bus) {
        TYPES.register(bus);
    }

    public static boolean isSet(IAttachmentHolder entity, AttachmentType<Boolean> type) {
        return Boolean.TRUE.equals(entity.getExistingDataOrNull(type));
    }

    public static void update(IAttachmentHolder entity, AttachmentType<Boolean> type, boolean value) {
        if (value != isSet(entity, type)) {
            if (value) {
                entity.setData(type, true);
            } else {
                entity.removeData(type);
            }
        }
    }
}
