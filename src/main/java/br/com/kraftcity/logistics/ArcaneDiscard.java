package br.com.kraftcity.logistics;

import br.com.kraftcity.employment.EmploymentData;
import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.wrapper.InvWrapper;
import net.minecraftforge.registries.ForgeRegistries;

/** Optional bridge to Baús Arcanos. */
final class ArcaneDiscard {
    private static final String MOD = "bausarcanos";
    private static final String CHEST_CLASS = "br.com.petrick.bausarcanos.ArcaneChest";
    private static final Identifier ENDER = Identifier.fromNamespaceAndPath(MOD, "bau_ender");
    private static final String OWNER = "discard_arcane_owner";
    private static final String CHANNEL = "discard_arcane_channel";
    private record Api(Field channel, Method get, Method inventory) {}
    private record Lid(Field openers, Method open, Method close, boolean quietClose) {}

    private static boolean knownProtocol(String version) {
        return version.equals("1.0.5") || version.equals("1.0.13");
    }

    private static final class Integration {
        private static final Api API = load();

        private static Api load() {
            var mod = ModList.get().getModContainerById(MOD);
            if (mod.isEmpty() || !knownProtocol(mod.get().getModInfo().getVersion().toString())) return null;
            try {
                ClassLoader loader = mod.get().getMod().getClass().getClassLoader();
                Class<?> chest = Class.forName(CHEST_CLASS, false, loader);
                Class<?> storage = Class.forName("br.com.petrick.bausarcanos.EnderStorage", false, loader);
                return new Api(chest.getField("channel"), storage.getMethod("get", MinecraftServer.class),
                    storage.getMethod("inventory", UUID.class, int.class));
            } catch (ReflectiveOperationException | LinkageError failure) {
                LogUtils.getLogger().warn("Baús Arcanos storage API unavailable", failure);
                return null;
            }
        }
    }

    private static final class Animation {
        private static final Lid API=load();

        private static Lid load(){
            var mod=ModList.get().getModContainerById(MOD);
            if(mod.isEmpty())return null;
            try {
                var chest=Class.forName(CHEST_CLASS,false,mod.get().getMod().getClass().getClassLoader());
                return new Lid(chest.getField("openers"),chest.getMethod("open"),chest.getMethod("close"),
                        knownProtocol(mod.get().getModInfo().getVersion().toString()));
            } catch(ReflectiveOperationException | LinkageError failure) {
                LogUtils.getLogger().warn("Baús Arcanos lid API unavailable",failure);
                return null;
            }
        }
    }

    static boolean isEnder(BlockEntity tile) {
        return tile!=null && ENDER.equals(ForgeRegistries.BLOCKS.getKey(tile.getBlockState().getBlock()));
    }

    private static int channel(BlockEntity tile) {
        var api = Integration.API;
        if (api==null || !api.channel.getDeclaringClass().isInstance(tile)) return 0;
        try {
            int channel = api.channel.getInt(tile);
            return channel>=1 && channel<=5 ? channel : 0;
        } catch (IllegalAccessException failure) {
            return 0;
        }
    }

    private static String bindingKey(String key,boolean source){return source?"source_"+key:key;}

    static boolean authorize(BlockEntity tile, ServerPlayer player, EmploymentData.Station station,boolean source) {
        int channel = channel(tile);
        if (channel==0 || !unobstructed(player.level(), tile)) return false;
        station.industry.store(bindingKey(OWNER,source), net.minecraft.core.UUIDUtil.CODEC, player.getUUID());
        station.industry.putInt(bindingKey(CHANNEL,source), channel);
        return true;
    }

    static boolean channelMatches(BlockEntity tile, EmploymentData.Station station,boolean source) {
        int channel = channel(tile);
        return channel!=0 && station.industry.read(bindingKey(OWNER,source), net.minecraft.core.UUIDUtil.CODEC).isPresent() && station.industry.getIntOr(bindingKey(CHANNEL,source), 0)==channel;
    }

    static void clear(EmploymentData.Station station,boolean source) {
        station.industry.remove(bindingKey(OWNER,source));
        station.industry.remove(bindingKey(CHANNEL,source));
    }

    static boolean sameChannel(EmploymentData.Station station){
        var data=station.industry;
        return data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).isPresent()&&data.read(bindingKey(OWNER,true), net.minecraft.core.UUIDUtil.CODEC).isPresent()
            &&data.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(data.read(bindingKey(OWNER,true), net.minecraft.core.UUIDUtil.CODEC).orElseThrow())
            &&data.getIntOr(CHANNEL, 0)==data.getIntOr(bindingKey(CHANNEL,true), 0);
    }

    private static boolean unobstructed(ServerLevel level, BlockEntity tile) {
        var above = tile.getBlockPos().above();
        return !level.getBlockState(above).isRedstoneConductor(level, above);
    }

    static SimpleContainer builderInventory(ServerLevel level, BlockEntity tile, EmploymentData.Station station, UUID owner) {
        if (!isEnder(tile) || !tile.getBlockPos().equals(DiscardBinding.peekBoundPosition(level,station))
                || !channelMatches(tile, station, false) || !unobstructed(level, tile)
                || !owner.equals(station.industry.read(OWNER, net.minecraft.core.UUIDUtil.CODEC).orElseThrow())) return null;
        var player = level.getServer().getPlayerList().getPlayer(owner);
        if (player == null || player.isSpectator() || !level.mayInteract(player, tile.getBlockPos())) return null;
        return ownerInventory(level, owner, station.industry.getIntOr(CHANNEL, 0));
    }

    private static SimpleContainer ownerInventory(ServerLevel level, UUID owner, int channel) {
        var api = Integration.API;
        try {
            return (SimpleContainer) api.inventory.invoke(api.get.invoke(null, level.getServer()), owner, channel);
        } catch (ReflectiveOperationException | ClassCastException failure) {
            return null;
        }
    }

    static IItemHandler inventory(ServerLevel level, BlockEntity tile, EmploymentData.Station station) {
        return inventory(level, tile, station, false,false);
    }

    static IItemHandler supplyInventory(ServerLevel level, BlockEntity tile, EmploymentData.Station station) {
        return inventory(level, tile, station, true,false);
    }

    static IItemHandler collectInventory(ServerLevel level, BlockEntity tile, EmploymentData.Station station){
        return inventory(level,tile,station,false,true);
    }

    private static IItemHandler inventory(ServerLevel level, BlockEntity tile, EmploymentData.Station station,
                                          boolean wheatSupply,boolean source) {
        boolean linked=source?tile.getBlockPos().equals(DiscardBinding.sourcePosition(level,station))
            :DiscardBinding.targets(level,station,tile.getBlockPos());
        if (!linked || !channelMatches(tile, station,source)
            || !unobstructed(level, tile)) return null;
        var owner = level.getServer().getPlayerList().getPlayer(station.industry.read(bindingKey(OWNER,source), net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        if (owner==null || !level.mayInteract(owner, tile.getBlockPos())) return null;
        var inventory = ownerInventory(level, owner.getUUID(), station.industry.getIntOr(bindingKey(CHANNEL,source), 0));
        if (inventory == null) return null;
        return new InvWrapper(inventory) {
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return source || wheatSupply && getStackInSlot(slot).is(net.minecraft.world.item.Items.WHEAT)
                        ? super.extractItem(slot, amount, simulate) : ItemStack.EMPTY;
            }
        };
    }

    static Runnable open(BlockEntity tile) {
        var api = Animation.API;
        if (api==null || !api.openers.getDeclaringClass().isInstance(tile)) return null;
        try {
            api.open.invoke(tile);
            return ()->{
                if (!tile.isRemoved()) {
                    try {
                        int openers=api.openers.getInt(tile);
                        if(api.quietClose&&openers==2&&tile.getLevel()!=null){
                            // The native close() plays its opening sound at count 1.
                            // Sync the native lid counter quietly while a player still has it open.
                            api.openers.setInt(tile,1);
                            tile.getLevel().blockEvent(tile.getBlockPos(),tile.getBlockState().getBlock(),1,1);
                        }else if(openers>0)api.close.invoke(tile);
                    } catch (ReflectiveOperationException failure) {
                        LogUtils.getLogger().warn("Could not close Baús Arcanos lid", failure);
                    }
                }
            };
        } catch (ReflectiveOperationException failure) {
            LogUtils.getLogger().warn("Could not open Baús Arcanos lid", failure);
            return null;
        }
    }

    private ArcaneDiscard() {}
}
