package br.com.residenciasaldeoes.test;

import br.com.kraftcity.test.ForgeFixtures;
import br.com.kraftcity.test.GameTest;
import br.com.residenciasaldeoes.CompatibilityGuide;
import com.mojang.authlib.GameProfile;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

public final class CompatibilityGuideGameTests {
    private CompatibilityGuideGameTests() {
    }

    @GameTest(structure = "residenciasaldeoes:empty", maxTicks = 100, environment = "residenciasaldeoes:batch/compatibility_guide")
    public static void compatibility_guide_is_given_on_first_login_and_not_on_reconnect_or_respawn(GameTestHelper helper) {
        var level = helper.getLevel();
        var players = level.getServer().getPlayerList();
        var profile = new GameProfile(UUID.randomUUID(), "KCGuideNew");
        var first = enterWorld(helper, profile);
        var item = CompatibilityGuide.ITEM.get();
        var inventory = first.getInventory();
        helper.assertTrue(inventory.countItem(item) == 1, "First login did not give exactly one guide");
        var guide = inventory.getItem(0);
        var content = guide.get(DataComponents.WRITTEN_BOOK_CONTENT);
        helper.assertTrue(guide.is(item) && guide.getComponentsPatch().isEmpty() && content != null && content.resolved()
                && content.getPages(false).size() == 1, "The guide is not a written book with default item content");
        helper.assertTrue(content.getPages(false).getFirst().getString().equals(
                "Caso estiver utilizando o mod T.M.U. (Transmutador Monetário Universal), realizar o comando \"/tmu set 1275\" segurando uma Esmeralda na mão. Isso fará ambos os mods terem um balanceamento mais satisfatório entre si."),
                "The written page differs from the requested wording");

        players.remove(first);
        var returning = enterWorld(helper, profile);
        helper.assertTrue(returning.getInventory().countItem(item) == 1, "The guide was lost or duplicated on reconnect");
        returning.getInventory().clearContent();
        var respawned = players.respawn(returning, false, Entity.RemovalReason.KILLED);
        helper.runAfterDelay(25, () -> {
            helper.assertTrue(respawned.getInventory().countItem(item) == 0, "Respawn gave the guide a second time");
            players.remove(respawned);
            var reconnected = enterWorld(helper, profile);
            helper.assertTrue(reconnected.getInventory().countItem(item) == 0, "Reconnect replaced a discarded guide");
            players.remove(reconnected);
            helper.succeed();
        });
    }

    @GameTest(structure = "residenciasaldeoes:empty", maxTicks = 100, environment = "residenciasaldeoes:batch/compatibility_guide_legacy")
    public static void compatibility_guide_waits_for_inventory_space_in_an_existing_save(GameTestHelper helper) {
        var level = helper.getLevel();
        var profile = new GameProfile(UUID.randomUUID(), "KCGuideLegacy");
        var oldPlayer = newPlayer(level, profile);
        var inventory = oldPlayer.getInventory();
        while (inventory.getFreeSlot() >= 0) {
            inventory.setItem(inventory.getFreeSlot(), new ItemStack(Items.COBBLESTONE, 64));
        }
        writeLegacyPlayer(level, oldPlayer);

        var player = enterWorld(helper, profile);
        var playerInventory = player.getInventory();
        var item = CompatibilityGuide.ITEM.get();
        helper.assertTrue(playerInventory.getFreeSlot() == -1 && playerInventory.countItem(item) == 0,
                "Login overwrote an existing stack in a full inventory");
        helper.runAfterDelay(22, () -> {
            helper.assertTrue(playerInventory.getFreeSlot() == -1 && playerInventory.countItem(item) == 0,
                    "The guide was delivered before a slot was available");
            playerInventory.setItem(8, ItemStack.EMPTY);
        });
        helper.runAfterDelay(46, () -> {
            helper.assertTrue(playerInventory.countItem(item) == 1 && playerInventory.getItem(8).is(item),
                    "The existing player did not get the guide in the newly freed slot");
            helper.assertTrue(playerInventory.getItem(7).is(Items.COBBLESTONE) && playerInventory.getItem(7).getCount() == 64,
                    "Delivery changed the neighboring stack");
            level.getServer().getPlayerList().remove(player);
            helper.succeed();
        });
    }

    private static ServerPlayer newPlayer(ServerLevel level, GameProfile profile) {
        var cookie = CommonListenerCookie.createInitial(profile, false);
        return new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
    }

    private static ServerPlayer enterWorld(GameTestHelper helper, GameProfile profile) {
        var level = helper.getLevel();
        var player = newPlayer(level, profile);
        var players = level.getServer().getPlayerList();
        players.loadPlayerData(player.nameAndId()).ifPresent(tag ->
                player.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag)));
        var flow = PacketFlow.SERVERBOUND;
        var type = ConnectionType.NEOFORGE;
        var connection = new Connection(flow) {
            @Override
            public boolean isMemoryConnection() {
                return true;
            }
        };
        var channel = new EmbeddedChannel(new ChannelInitializer<Channel>() {
            @Override
            protected void initChannel(Channel transport) {
                Connection.configureInMemoryPipeline(transport.pipeline(), flow);
                connection.configurePacketHandler(transport.pipeline());
            }
        });
        ForgeFixtures.onCleanup(helper, passed -> {
            var online = players.getPlayer(profile.id());
            if (online != null && online.connection.getConnection() == connection) {
                players.remove(online);
            }
            channel.finishAndReleaseAll();
        });
        var cookie = new CommonListenerCookie(profile, 0, ClientInformation.createDefault(), false, type);
        NetworkRegistry.configureMockConnection(connection);
        connection.setupOutboundProtocol(GameProtocols.CLIENTBOUND_TEMPLATE.bind(
                RegistryFriendlyByteBuf.decorator(level.registryAccess(), type)));
        players.placeNewPlayer(connection, player, cookie);
        return player;
    }

    private static void writeLegacyPlayer(ServerLevel level, ServerPlayer player) {
        var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        player.saveWithoutId(output);
        var path = level.getServer().getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player.getUUID() + ".dat");
        try {
            NbtIo.writeCompressed(NbtUtils.addCurrentDataVersion(output.buildResult()), path);
        } catch (IOException e) {
            throw new IllegalStateException("Could not create the legacy player save", e);
        }
    }
}
