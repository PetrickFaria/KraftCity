package br.com.residenciasaldeoes;

import com.mojang.serialization.Codec;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.WrittenBookItem;
import net.minecraft.world.item.component.WrittenBookContent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import br.com.kraftcity.core.RegistryKeys;

public final class CompatibilityGuide {
    private static final String ID = "compatibility_guide";
    private static final String MESSAGE = "Caso estiver utilizando o mod T.M.U. (Transmutador Monetário Universal), "
            + "realizar o comando \"/tmu set 1275\" segurando uma Esmeralda na mão. "
            + "Isso fará ambos os mods terem um balanceamento mais satisfatório entre si.";
    // The complete display name comes from the item translation because the book title field only accepts 32 characters.
    private static final WrittenBookContent CONTENT = new WrittenBookContent(Filterable.passThrough(""), "KraftCity", 0,
            List.of(Filterable.passThrough(Component.literal(MESSAGE))), true);

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, ResidenciasDosAldeoes.MODID);
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Boolean>> DELIVERED =
            ATTACHMENTS.register("compatibility_guide_delivered", () -> AttachmentType.builder(() -> false)
                    .serialize(Codec.BOOL.fieldOf("delivered")).copyOnDeath().build());

    public static final DeferredHolder<Item, WrittenBookItem> ITEM = ResidenciasDosAldeoes.ITEMS.register(ID,
            () -> new WrittenBookItem(new Item.Properties().setId(RegistryKeys.key(ResidenciasDosAldeoes.ITEMS, ID))
                    .stacksTo(1).component(DataComponents.WRITTEN_BOOK_CONTENT, CONTENT)));

    private CompatibilityGuide() {
    }

    static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        NeoForge.EVENT_BUS.register(CompatibilityGuide.class);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            tryDeliver(player);
        }
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (server.getTickCount() % 20 == 0) {
            server.getPlayerList().getPlayers().forEach(CompatibilityGuide::tryDeliver);
        }
    }

    private static void tryDeliver(ServerPlayer player) {
        if (player instanceof FakePlayer || !player.isAlive() || Boolean.TRUE.equals(player.getExistingDataOrNull(DELIVERED))) {
            return;
        }
        var inventory = player.getInventory();
        int slot = inventory.getFreeSlot();
        if (slot < 0) {
            return;
        }
        inventory.setItem(slot, new ItemStack(ITEM.get()));
        inventory.setChanged();
        player.setData(DELIVERED, true);
    }
}
