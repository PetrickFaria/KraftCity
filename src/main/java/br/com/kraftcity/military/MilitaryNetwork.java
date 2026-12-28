package br.com.kraftcity.military;

import net.neoforged.neoforge.network.PacketDistributor;

import net.neoforged.neoforge.network.handling.IPayloadContext;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import net.minecraft.network.codec.StreamCodec;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import br.com.kraftcity.employment.*;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.core.registries.BuiltInRegistries;

public final class MilitaryNetwork {

    public record Command(int menu,UUID station,int command,String value) implements CustomPacketPayload {
        public static final Type<Command> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "military/command"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

        void encode(FriendlyByteBuf b){b.writeInt(menu);b.writeUUID(station);b.writeInt(command);b.writeUtf(value,160);}
        static Command decode(FriendlyByteBuf b){return new Command(b.readInt(),b.readUUID(),b.readInt(),b.readUtf(160));}
        void handle(IPayloadContext c){var p=br.com.kraftcity.core.KraftNetworking.sender(c);if(p!=null&&p.containerMenu instanceof SoldierMenu m&&m.containerId==menu&&m.stationId.equals(station)&&m.stillValid(p))apply(p,m,command,value);}
    }
    public record Entry(String id,String name,int category,boolean selected){
        public void encode(FriendlyByteBuf buffer){
            buffer.writeUtf(id,160);buffer.writeUtf(name,160);buffer.writeInt(category);buffer.writeBoolean(selected);
        }
        public static Entry decode(FriendlyByteBuf buffer){
            return new Entry(buffer.readUtf(160),buffer.readUtf(160),buffer.readInt(),buffer.readBoolean());
        }
    }
    public record State(int menu,UUID station,int mode,Military.Shift shift,float hp,float max,int level,long xp,long kills,boolean employed,long epoch,boolean zombie,MilitaryRole role,String workerName,net.minecraft.core.BlockPos discard,List<Entry> entries) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "military/state"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

        void encode(FriendlyByteBuf b){b.writeInt(menu);b.writeUUID(station);b.writeInt(mode);b.writeUtf(shift.name(), 16);b.writeFloat(hp);b.writeFloat(max);b.writeInt(level);b.writeLong(xp);b.writeLong(kills);b.writeBoolean(employed);b.writeLong(epoch);b.writeBoolean(zombie);b.writeEnum(role);b.writeUtf(workerName,256);b.writeBoolean(discard!=null);if(discard!=null)b.writeBlockPos(discard);b.writeVarInt(entries.size());for(var e:entries){b.writeUtf(e.id,160);b.writeUtf(e.name,160);b.writeInt(e.category);b.writeBoolean(e.selected);}}
        static State decode(FriendlyByteBuf b){int m=b.readInt();var id=b.readUUID();int mode=b.readInt();var shift=Military.Shift.read(b.readUtf(16));float hp=b.readFloat(),max=b.readFloat();int lv=b.readInt();long xp=b.readLong();long kills=b.readLong();boolean employed=b.readBoolean();long epoch=b.readLong();boolean zombie=b.readBoolean();var role=b.readEnum(MilitaryRole.class);String workerName=b.readUtf(256);var discard=b.readBoolean()?b.readBlockPos():null;int count=b.readVarInt();if(count<0||count>32768)throw new IllegalArgumentException("Military catalog too large");var entries=new ArrayList<Entry>();for(int i=0;i<count;i++)entries.add(new Entry(b.readUtf(160),b.readUtf(160),b.readInt(),b.readBoolean()));return new State(m,id,mode,shift,hp,max,lv,xp,kills,employed,epoch,zombie,role,workerName,discard,List.copyOf(entries));}
        void handle(IPayloadContext c){br.com.kraftcity.core.ClientCallbacks.run(()->br.com.kraftcity.military.client.SoldierScreen.receive(this));}
    }
    private static final Set<String> NEUTRAL=Set.of("enderman","spider","cave_spider","zombified_piglin","piglin","wolf","bee","iron_golem","polar_bear","llama","trader_llama","panda","dolphin","goat");
    static boolean vanillaNeutral(Identifier key) {
        return key != null && key.getNamespace().equals("minecraft") && NEUTRAL.contains(key.getPath());
    }

    public static int category(EntityType<?> type, Entity probe) {
        return MilitaryHostility.neutral(type, probe instanceof LivingEntity living ? living : null) ? 1
                : probe instanceof net.minecraft.world.entity.monster.Enemy || MilitaryHostility.hostileType(type) ? 2 : 0;
    }
    public static List<Entry> catalog(ServerPlayer player,EmploymentData.Station station){
        return catalogMobs(player, mob -> true, mob -> Military.selected(station, mob));
    }
    public static List<Entry> catalog(ServerPlayer player,java.util.function.Predicate<Mob> eligible,
                                      java.util.function.Predicate<EntityType<?>> selected){
        return catalogMobs(player, eligible, mob -> selected.test(mob.getType()));
    }

    private static List<Entry> catalogMobs(ServerPlayer player, java.util.function.Predicate<Mob> eligible,
                                            java.util.function.Predicate<Mob> selected) {
        var entries=new ArrayList<Entry>();
        for(var type:BuiltInRegistries.ENTITY_TYPE){
            var key=BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if(key==null||type==net.minecraft.world.entity.EntityType.PLAYER)continue;
            try{
                if(type.create(player.level(), net.minecraft.world.entity.EntitySpawnReason.COMMAND) instanceof Mob mob&&eligible.test(mob))
                    entries.add(new Entry(key.toString(),type.getDescription().getString(),category(type,mob),selected.test(mob)));
            }catch(RuntimeException ignored){}
        }
        entries.sort(Comparator.comparing(Entry::id));
        return List.copyOf(entries);
    }
    public static void apply(ServerPlayer p,SoldierMenu m,int command,String value){var s=m.station();if(s==null||!m.stillValid(p))return;
        switch(command){case 0->{try{Military.applyOrder(p,s,Military.Mode.valueOf(value));}catch(IllegalArgumentException ignored){}}
            case 1->{if(value.equals("DAY")||value.equals("NIGHT")||value.equals("INTEGRAL"))s.military.putString("shift",value);}
            case 2->{var key=Identifier.tryParse(value);var type=key==null?null:BuiltInRegistries.ENTITY_TYPE.getOptional(key).orElse(null);if(type!=null&&type!=net.minecraft.world.entity.EntityType.PLAYER){
                boolean selected = Military.selected(s,type);
                try {
                    if (type.create(p.level(), EntitySpawnReason.COMMAND) instanceof Mob mob) selected = Military.selected(s,mob);
                } catch (RuntimeException ignored) {}
                Military.select(s,type,!selected);
            }}
            case 3->{}case 4->{if(s.worker==null){p.closeContainer();WorkBlock.open(p,s,null,true);return;}}
            case 5->{if(s.worker!=null)br.com.kraftcity.logistics.DiscardBinding.begin(p,s);if(p.containerMenu!=m)return;}
            case 6->{if(s.worker!=null)br.com.kraftcity.logistics.DiscardBinding.unlink(p,s);}
            default->{return;}}
        s.setChanged();send(p,m,command==2||command==3);
    }
    public static void send(ServerPlayer p,SoldierMenu m,boolean catalog){var s=m.station();if(s==null)return;var v=s.worker==null?null:p.level().getEntity(s.worker);var progress=s.worker==null?new br.com.kraftcity.workforce.WorkforceData.Progress(1,0):br.com.kraftcity.workforce.WorkforceData.get(p.level()).progress(s.worker,Profession.SOLDIER.id());var living=v instanceof LivingEntity x?x:null;
        String workerName=s.worker==null?"":br.com.residenciasaldeoes.data.ResidenceData.get(p.level()).residentName(s.worker);
        if(workerName.length()>256)workerName=workerName.substring(0,256);
        PacketDistributor.sendToPlayer(p, new State(m.containerId,s.id,Military.mode(s).ordinal(),Military.shift(s),living==null?0:living.getHealth(),living==null?0:living.getMaxHealth(),s.worker==null?1:Military.level(p.level(),s.worker),progress.xp(),s.worker==null?0:br.com.kraftcity.workforce.WorkforceData.get(p.level()).soldierKills(s.worker),s.worker!=null,Employment.epoch(s),s.military.getBooleanOr("zombie", false),MilitaryRole.of(s),workerName,br.com.kraftcity.logistics.DiscardBinding.boundPosition(p.level(),s),catalog?catalog(p,s):List.of()));}
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("8");
        registrar.playToServer(Command.TYPE, StreamCodec.ofMember(Command::encode, Command::decode), Command::handle);
        registrar.playToClient(State.TYPE, StreamCodec.ofMember(State::encode, State::decode), State::handle);
        registrar.playToClient(MilitaryStrike.Aim.TYPE,
                StreamCodec.ofMember(MilitaryStrike.Aim::encode,MilitaryStrike.Aim::decode),MilitaryStrike.Aim::handle);
    }
}
