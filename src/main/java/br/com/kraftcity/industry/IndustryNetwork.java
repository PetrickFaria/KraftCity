package br.com.kraftcity.industry;

import net.neoforged.neoforge.network.PacketDistributor;

import net.neoforged.neoforge.network.handling.IPayloadContext;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import net.minecraft.network.codec.StreamCodec;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import net.minecraft.core.registries.BuiltInRegistries;

import br.com.kraftcity.aquarium.AquaristWork;
import br.com.kraftcity.aquarium.AquaticSpecies;
import br.com.kraftcity.employment.*;
import br.com.kraftcity.military.MilitaryNetwork;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

public final class IndustryNetwork {
    public record Options(int menu,UUID station,int size,int command) implements CustomPacketPayload {
        public static final Type<Options> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "employment/options"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

        public void encode(FriendlyByteBuf b){b.writeInt(menu);b.writeUUID(station);b.writeInt(size);b.writeInt(command);}
        public static Options decode(FriendlyByteBuf b){return new Options(b.readInt(),b.readUUID(),b.readInt(),b.readInt());}
        public void handle(IPayloadContext c){var p=br.com.kraftcity.core.KraftNetworking.sender(c);
            if(p!=null&&p.containerMenu instanceof WorkMenu m&&m.containerId==menu&&m.stationId.equals(station)&&!m.hiring&&m.stillValid(p)){
                var s=m.station();if(s!=null&&s.profession!=null){
                    if (command == 13 || command == 14) {
                        if (s.profession == Profession.AQUARIST && s.worker != null && p.mayBuild()
                                && !p.isSpectator() && p.level().mayInteract(p,m.pos)) {
                            var species = AquaticSpecies.values();
                            if (size >= 0 && size < species.length)
                                AquaristWork.adjustQueue(p.level(),s,species[size],command==13?1:-1);
                            m.broadcastChanges();
                        }

                        return;
                    }
                    if(s.profession==Profession.MINER&&(command==11||command==12)){
                        MinerWork.configure(p,m,s,size,command==12);
                        if(p.containerMenu==m)m.sync(p);

                        return;
                    }
                    if(command==9||command==10){
                        var species=HerdQuotas.Species.values();
                        if(m.herdLayout && m.herdPage() == WorkMenu.HerdPage.ANIMALS
                                && size>=0&&size<species.length&&s.worker!=null&&p.mayBuild()&&!p.isSpectator()
                                &&p.level().mayInteract(p,m.pos))
                            HerdQuotas.adjust(p.level(),s,species[size],command==9?1:-1);
                        m.sync(p);

                        return;
                    }
                    if(command==0&&IndustrialRules.selectSize(p.level(),s,size)){
                        if((FarmerLogistics.fieldWorker(s)||s.profession==Profession.COLLECTOR)&&s.worker!=null
                            &&p.level().getEntity(s.worker) instanceof net.minecraft.world.entity.npc.villager.Villager worker)FarmerLogistics.areaChanged(worker);
                        if(s.profession==Profession.LUMBERJACK&&s.worker!=null
                            &&p.level().getEntity(s.worker) instanceof net.minecraft.world.entity.npc.villager.Villager worker)LumberjackWork.pause(worker);
                        sendBounds(p);
                    }
                    else if(command==1){br.com.kraftcity.logistics.LimitViews.set(s,br.com.kraftcity.logistics.LimitViews.mode(s).next());sendBounds(p);br.com.kraftcity.logistics.LimitViews.sync(p);}
                    else if(command==4&&s.sector==Profession.Sector.COMMERCIAL){br.com.kraftcity.commerce.CommercialWork.cancel(s);}
                    else if(command==5&&br.com.kraftcity.logistics.DiscardBinding.supportsManualBinding(s.profession)){
                        br.com.kraftcity.logistics.DiscardBinding.begin(p,s);
                        if(p.containerMenu!=m){return;}
                    }
                    else if(command==6&&br.com.kraftcity.logistics.DiscardBinding.supportsManualBinding(s.profession))br.com.kraftcity.logistics.DiscardBinding.unlink(p,s);
                    else if(command==7&&s.profession==Profession.COLLECTOR){
                        br.com.kraftcity.logistics.DiscardBinding.beginSource(p,s);
                        if(p.containerMenu!=m){return;}
                    }
                    else if(command==8&&s.profession==Profession.COLLECTOR)
                        br.com.kraftcity.logistics.DiscardBinding.unlinkSource(p,s);
                    m.sync(p);
                }
            }
        }
    }
    public record TrainerPolicy(int menu,UUID station,int command,String mob) implements CustomPacketPayload {
        public static final Type<TrainerPolicy> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "employment/trainer_policy"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

        void encode(FriendlyByteBuf b){b.writeVarInt(menu);b.writeUUID(station);b.writeVarInt(command);b.writeUtf(mob,160);}
        static TrainerPolicy decode(FriendlyByteBuf b){return new TrainerPolicy(b.readVarInt(),b.readUUID(),b.readVarInt(),b.readUtf(160));}
        void handle(IPayloadContext context){
            var player=br.com.kraftcity.core.KraftNetworking.sender(context);
            if(player!=null&&player.containerMenu instanceof WorkMenu opened&&opened.containerId==menu
                    &&opened.stationId.equals(station)&&opened.stillValid(player)&&!opened.hiring
                    &&player.mayBuild()&&!player.isSpectator()&&player.level().mayInteract(player,opened.pos)){
                var post=opened.station();
                if(post!=null&&post.profession==Profession.WOLF_TRAINER){
                    if(command==0){
                        var type=Identifier.tryParse(mob);
                        var entity=type==null?null:net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(type).orElse(null);
                        boolean changed=false;
                        if(entity!=null)try{
                            if(entity.create(player.level(), net.minecraft.world.entity.EntitySpawnReason.COMMAND) instanceof net.minecraft.world.entity.Mob mobEntity
                                &&WolfTrainerWork.catalogTarget(mobEntity))changed=WolfTrainerWork.toggleEnemy(post,type,mobEntity);
                        }catch(RuntimeException ignored){}
                        if(!changed)player.sendSystemMessage(Component.literal("Tipo de criatura inválido ou lista cheia."));
                        sendTrainerCatalog(player,opened,post);
                    }else if(command==1||command==2){
                        var color=WolfTrainerWork.changeCollar(post,command==1?-1:1);
                        player.sendSystemMessage(Component.literal("Coleira: ").append(Component.translatable("color.minecraft."+color.getName())));
                    }else if(command==3){
                        sendTrainerCatalog(player,opened,post);
                    }
                }
            }

        }
    }
    private static void sendTrainerCatalog(ServerPlayer player,WorkMenu menu,EmploymentData.Station post){
        var entries=MilitaryNetwork.catalog(player,WolfTrainerWork::catalogTarget,type->WolfTrainerWork.selected(post,type));
        PacketDistributor.sendToPlayer(player, new TrainerCatalog(menu.containerId,post.id,entries));
    }

    public record TrainerCatalog(int menu,UUID station,List<MilitaryNetwork.Entry> entries) implements CustomPacketPayload {
        public static final Type<TrainerCatalog> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "employment/trainer_catalog"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

        void encode(FriendlyByteBuf buffer){
            buffer.writeVarInt(menu);
            buffer.writeUUID(station);
            buffer.writeVarInt(entries.size());
            entries.forEach(entry->entry.encode(buffer));
        }
        static TrainerCatalog decode(FriendlyByteBuf buffer){
            int menu=buffer.readVarInt();
            var station=buffer.readUUID();
            int count=buffer.readVarInt();
            if(count<0||count>32768)throw new IllegalArgumentException("Trainer catalog too large");
            var entries=new ArrayList<MilitaryNetwork.Entry>(count);
            for(int i=0;i<count;i++)entries.add(MilitaryNetwork.Entry.decode(buffer));
            return new TrainerCatalog(menu,station,List.copyOf(entries));
        }
        void handle(IPayloadContext context){
            br.com.kraftcity.core.ClientCallbacks.run(()->br.com.kraftcity.employment.client.WolfTrainerScreen.receive(this));

        }
    }

    public record Bound(Identifier dimension,BlockPos pos,int size,boolean farmer,boolean apiary,boolean lumberjack,boolean baker,boolean grill,boolean butcher,boolean collector,boolean miner,boolean fisherman,boolean aquarist){}
    public record Bounds(List<Bound> entries) implements CustomPacketPayload {
        public static final Type<Bounds> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "employment/bounds"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

        public void encode(FriendlyByteBuf b){b.writeVarInt(entries.size());for(var e:entries){b.writeIdentifier(e.dimension);b.writeBlockPos(e.pos);b.writeVarInt(e.size);b.writeBoolean(e.farmer);b.writeBoolean(e.apiary);b.writeBoolean(e.lumberjack);b.writeBoolean(e.baker);b.writeBoolean(e.grill);b.writeBoolean(e.butcher);b.writeBoolean(e.collector);b.writeBoolean(e.miner);b.writeBoolean(e.fisherman);b.writeBoolean(e.aquarist);}}
        public static Bounds decode(FriendlyByteBuf b){int n=b.readVarInt();if(n<0||n>4096)throw new IllegalArgumentException("bounds");var out=new ArrayList<Bound>();for(int i=0;i<n;i++)out.add(new Bound(b.readIdentifier(),b.readBlockPos(),b.readVarInt(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean()));return new Bounds(List.copyOf(out));}
        public void handle(IPayloadContext c){br.com.kraftcity.core.ClientCallbacks.run(()->br.com.kraftcity.industry.client.WorkPreview.set(entries));}
    }
    public record FishingLine(int entity,UUID worker,BlockPos hook,float x,float z,boolean bite,int timeout) implements CustomPacketPayload {
        public static final Type<FishingLine> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "employment/fishing_line"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

        void encode(FriendlyByteBuf b){
            b.writeVarInt(entity);b.writeUUID(worker);b.writeBlockPos(hook);b.writeFloat(x);b.writeFloat(z);b.writeBoolean(bite);b.writeVarInt(timeout);
        }
        static FishingLine decode(FriendlyByteBuf b){
            return new FishingLine(b.readVarInt(),b.readUUID(),b.readBlockPos(),b.readFloat(),b.readFloat(),b.readBoolean(),b.readVarInt());
        }
        void handle(IPayloadContext c){
            br.com.kraftcity.core.ClientCallbacks.run(()->br.com.kraftcity.industry.client.FishingLines.receive(entity,worker,hook,x,z,bite,timeout));

        }
    }

    static void fishingLine(net.minecraft.world.entity.npc.villager.Villager worker,BlockPos hook,net.minecraft.world.phys.Vec3 bobber,boolean bite){
        PacketDistributor.sendToPlayersTrackingEntity(worker, new FishingLine(worker.getId(),worker.getUUID(),hook,(float)(bobber.x-hook.getX()),
                        (float)(bobber.z-hook.getZ()),bite,Math.min(20,EmploymentConfig.ACTION_TICKS.get())+8));
    }

    static void clearFishingLine(net.minecraft.world.entity.npc.villager.Villager worker,BlockPos hook){
        PacketDistributor.sendToPlayersTrackingEntity(worker, new FishingLine(worker.getId(),worker.getUUID(),hook,.5F,.5F,false,0));
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("39");
        registrar.playToClient(FishingLine.TYPE, StreamCodec.ofMember(FishingLine::encode, FishingLine::decode), FishingLine::handle);
        registrar.playToServer(Options.TYPE, StreamCodec.ofMember(Options::encode, Options::decode), Options::handle);
        registrar.playToClient(Bounds.TYPE, StreamCodec.ofMember(Bounds::encode, Bounds::decode), Bounds::handle);
        registrar.playToServer(TrainerPolicy.TYPE, StreamCodec.ofMember(TrainerPolicy::encode, TrainerPolicy::decode), TrainerPolicy::handle);
        registrar.playToClient(TrainerCatalog.TYPE, StreamCodec.ofMember(TrainerCatalog::encode, TrainerCatalog::decode), TrainerCatalog::handle);
    }
    public static void sendBounds(ServerPlayer p){
        var list=new ArrayList<Bound>();for(var s:EmploymentData.get(p.level()).stations())if(s.active&&s.profession!=null&&s.dimension.equals(p.level().dimension())&&(s.sector==Profession.Sector.INDUSTRIAL||s.sector==Profession.Sector.COMMERCIAL)
                &&br.com.kraftcity.logistics.LimitViews.mode(s)==br.com.kraftcity.logistics.LimitViews.Mode.AREA&&p.distanceToSqr(s.pos.getX(),s.pos.getY(),s.pos.getZ())<65536&&list.size()<4096)
            list.add(new Bound(s.dimension.identifier(),s.pos,IndustrialRules.size(p.level(),s),s.profession==Profession.FARMER,s.profession==Profession.BEEKEEPER,IndustrialRules.centeredArea(s.profession),s.sector==Profession.Sector.COMMERCIAL,s.profession==Profession.GRILL_COOK,IndustrialRules.husbandry(s.profession),s.profession==Profession.COLLECTOR,s.profession==Profession.MINER,s.profession==Profession.FISHERMAN,s.profession==Profession.AQUARIST));
        PacketDistributor.sendToPlayer(p, new Bounds(List.copyOf(list)));
    }
    private IndustryNetwork(){}
}
