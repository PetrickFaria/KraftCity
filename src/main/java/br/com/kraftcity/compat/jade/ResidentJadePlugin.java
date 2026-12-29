package br.com.kraftcity.compat.jade;

import br.com.residenciasaldeoes.ResidentHunger;
import br.com.residenciasaldeoes.data.ResidenceData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

/** Discovered by Jade when present. No other KraftCity class references Jade's API. */
@WailaPlugin
public final class ResidentJadePlugin implements IWailaPlugin {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("residenciasaldeoes", "resident_fullness");
    private static final String TAG = "KraftCityFullness";

    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerEntityDataProvider(new FullnessData(), Villager.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerEntityComponent(new FullnessTooltip(), Villager.class);
    }

    private static final class FullnessData implements IServerDataProvider<EntityAccessor> {
        @Override public Identifier getUid() { return ID; }

        @Override
        public void appendServerData(CompoundTag target, EntityAccessor accessor) {
            if (!(accessor.getLevel() instanceof ServerLevel level) || !(accessor.getEntity() instanceof Villager resident)) return;
            var data = ResidenceData.get(level);
            if (data.owner(resident.getUUID()) != null)
                target.putInt(TAG, data.residentHunger(resident.getUUID()));
        }
    }

    private static final class FullnessTooltip implements IEntityComponentProvider {
        @Override public Identifier getUid() { return ID; }

        @Override
        public void appendTooltip(ITooltip tooltip, EntityAccessor accessor, IPluginConfig configuration) {
            var data = accessor.getServerData();
            if (!data.contains(TAG)) return;
            int fullness = Math.clamp(data.getIntOr(TAG, 0), 0, ResidentHunger.MAX);
            int percent = Math.round(fullness * 100f / ResidentHunger.MAX);
            tooltip.add(Component.translatable("gui.residenciasaldeoes.jade_fullness", percent));
            tooltip.add(Component.literal("▮".repeat(fullness)).withColor(0x43D789)
                    .append(Component.literal("▮".repeat(ResidentHunger.MAX - fullness)).withColor(0x375244)));
        }
    }
}
