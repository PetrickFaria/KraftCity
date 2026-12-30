package br.com.kraftcity.compat.jade;

import br.com.residenciasaldeoes.ResidentHunger;
import br.com.residenciasaldeoes.data.ResidenceData;
import br.com.residenciasaldeoes.client.FullnessIcons;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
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
import snownee.jade.api.JadeIds;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;
import snownee.jade.api.ui.Element;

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
        // Jade registers entity hearts at -8000.
        @Override public int getDefaultPriority() { return -7999; }

        @Override
        public void appendTooltip(ITooltip tooltip, EntityAccessor accessor, IPluginConfig configuration) {
            var data = accessor.getServerData();
            if (!data.contains(TAG)) return;
            int fullness = Math.clamp(data.getIntOr(TAG, 0), 0, ResidentHunger.MAX);
            var row = new FullnessRow(fullness).tag(ID);
            if (!tooltip.replace(JadeIds.MC_ENTITY_HEALTH, lines -> {
                var withFullness = new ArrayList<>(lines);
                withFullness.add(List.of(row));
                return withFullness;
            })) tooltip.add(row);
        }
    }

    private static final class FullnessRow extends Element {
        private static final int ICONS = 10;
        private final int halves;
        private final int fullness;

        FullnessRow(int fullness) {
            this.fullness = fullness;
            halves = Math.round(fullness * (ICONS * 2f) / ResidentHunger.MAX);
            width = FullnessIcons.STEP * ICONS + 1;
            height = FullnessIcons.SIZE;
        }

        @Override public Component getNarration() {
            return Component.translatable("gui.residenciasaldeoes.jade_fullness",fullness,ResidentHunger.MAX);
        }

        @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            for (int icon = 0; icon < ICONS; icon++)
                FullnessIcons.draw(graphics,getX()+icon*FullnessIcons.STEP,getY(),halves-2*icon);
        }
    }
}
