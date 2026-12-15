package br.com.kraftcity.industry;

import br.com.kraftcity.aquarium.AquaristWork;
import br.com.kraftcity.aquarium.AquariumAnimals;
import br.com.kraftcity.aquarium.AquaticSpecies;
import br.com.kraftcity.employment.*;
import br.com.kraftcity.military.MilitaryNetwork;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.*;

public final class IndustryNetwork {
    public record Options(int menu,UUID station,int size,int command){
        public void encode(FriendlyByteBuf b){b.writeInt(menu);b.writeUUID(station);b.writeInt(size);b.writeInt(command);}
        public static Options decode(FriendlyByteBuf b){return new Options(b.readInt(),b.readUUID(),b.readInt(),b.readInt());}
        public void handle(Supplier<NetworkEvent.Context> c){var p=c.get().getSender();
            if(p!=null&&p.containerMenu instanceof WorkMenu m&&m.containerId==menu&&m.stationId.equals(station)&&!m.hiring&&m.stillValid(p)){
                var s=m.station();if(s!=null&&s.profession!=null){
                    if (command >= 13 && command <= 15) {
                        if (s.profession == Profession.AQUARIST && s.worker != null && p.mayBuild()
                                && !p.isSpectator() && p.getLevel().mayInteract(p,m.pos)) {
                            var species = AquaticSpecies.values();
                            if (command == 15 && size >= 0 && size < m.aquaristCapacity())
                                AquariumAnimals.unlink(p.getLevel(), s, size);
                            else if (command != 15 && size >= 0 && size < species.length)
                                AquaristWork.adjustQueue(p.getLevel(),s,species[size],command==13?1:-1);
                            m.broadcastChanges();
                        }
                        c.get().setPacketHandled(true);
                        return;
                    }
                    if(s.profession==Profession.MINER&&(command==11||command==12)){
                        MinerWork.configure(p,m,s,size,command==12);
                        if(p.containerMenu==m)m.sync(p);
                        c.get().setPacketHandled(true);
                        return;
                    }
                    if(command==9||command==10){
                        var species=HerdQuotas.Species.values();
                        if(size>=0&&size<species.length&&s.worker!=null&&p.mayBuild()&&!p.isSpectator()
                                &&p.getLevel().mayInteract(p,m.pos))
                            HerdQuotas.adjust(p.getLevel(),s,species[size],command==9?1:-1);
                        m.sync(p);
                        c.get().setPacketHandled(true);
                        return;
                    }
                    if(command==0&&IndustrialRules.selectSize(p.getLevel(),s,size)){
                        if((FarmerLogistics.fieldWorker(s)||s.profession==Profession.COLLECTOR)&&s.worker!=null
                            &&p.getLevel().getEntity(s.worker) instanceof net.minecraft.world.entity.npc.Villager worker)FarmerLogistics.areaChanged(worker);
                        if(s.profession==Profession.LUMBERJACK&&s.worker!=null
                            &&p.getLevel().getEntity(s.worker) instanceof net.minecraft.world.entity.npc.Villager worker)LumberjackWork.pause(worker);
                        sendBounds(p);
                    }
                    else if(command==1){br.com.kraftcity.logistics.LimitViews.set(s,br.com.kraftcity.logistics.LimitViews.mode(s).next());sendBounds(p);br.com.kraftcity.logistics.LimitViews.sync(p);}
                    else if(command==4&&s.sector==Profession.Sector.COMMERCIAL){br.com.kraftcity.commerce.CommercialWork.cancel(s);}
                    else if(command==5&&br.com.kraftcity.logistics.DiscardBinding.supportsManualBinding(s.profession)){
                        br.com.kraftcity.logistics.DiscardBinding.begin(p,s);
                        if(p.containerMenu!=m){c.get().setPacketHandled(true);return;}
                    }
                    else if(command==6&&br.com.kraftcity.logistics.DiscardBinding.supportsManualBinding(s.profession))br.com.kraftcity.logistics.DiscardBinding.unlink(p,s);
                    else if(command==7&&s.profession==Profession.COLLECTOR){
                        br.com.kraftcity.logistics.DiscardBinding.beginSource(p,s);
                        if(p.containerMenu!=m){c.get().setPacketHandled(true);return;}
                    }
                    else if(command==8&&s.profession==Profession.COLLECTOR)
                        br.com.kraftcity.logistics.DiscardBinding.unlinkSource(p,s);
                    m.sync(p);
                }
            }c.get().setPacketHandled(true);
        }
    }
    public record TrainerPolicy(int menu,UUID station,int command,String mob){
        void encode(FriendlyByteBuf b){b.writeVarInt(menu);b.writeUUID(station);b.writeVarInt(command);b.writeUtf(mob,160);}
        static TrainerPolicy decode(FriendlyByteBuf b){return new TrainerPolicy(b.readVarInt(),b.readUUID(),b.readVarInt(),b.readUtf(160));}
        void handle(Supplier<NetworkEvent.Context> context){
            var player=context.get().getSender();
            if(player!=null&&player.containerMenu instanceof WorkMenu opened&&opened.containerId==menu
                    &&opened.stationId.equals(station)&&opened.stillValid(player)&&!opened.hiring
                    &&player.mayBuild()&&!player.isSpectator()&&player.getLevel().mayInteract(player,opened.pos)){
                var post=opened.station();
                if(post!=null&&post.profession==Profession.WOLF_TRAINER){
                    if(command==0){
                        var type=ResourceLocation.tryParse(mob);
                        var entity=type==null?null:net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getValue(type);
                        boolean changed=false;
                        if(entity!=null)try{
                            if(entity.create(player.getLevel()) instanceof net.minecraft.world.entity.Mob mobEntity
                                &&WolfTrainerWork.catalogTarget(mobEntity))changed=WolfTrainerWork.toggleEnemy(post,type);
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
            context.get().setPacketHandled(true);
        }
    }
    private static void sendTrainerCatalog(ServerPlayer player,WorkMenu menu,EmploymentData.Station post){
        var entries=MilitaryNetwork.catalog(player,WolfTrainerWork::catalogTarget,type->WolfTrainerWork.selected(post,type));
        WorkNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->player),new TrainerCatalog(menu.containerId,post.id,entries));
    }

    public record TrainerCatalog(int menu,UUID station,List<MilitaryNetwork.Entry> entries){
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
        void handle(Supplier<NetworkEvent.Context> context){
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->br.com.kraftcity.employment.client.WolfTrainerScreen.receive(this));
            context.get().setPacketHandled(true);
        }
    }

    public record Bound(ResourceLocation dimension,BlockPos pos,int size,boolean farmer,boolean apiary,boolean lumberjack,boolean baker,boolean grill,boolean butcher,boolean collector,boolean miner,boolean fisherman,boolean aquarist){}
    public record Bounds(List<Bound> entries){
        public void encode(FriendlyByteBuf b){b.writeVarInt(entries.size());for(var e:entries){b.writeResourceLocation(e.dimension);b.writeBlockPos(e.pos);b.writeVarInt(e.size);b.writeBoolean(e.farmer);b.writeBoolean(e.apiary);b.writeBoolean(e.lumberjack);b.writeBoolean(e.baker);b.writeBoolean(e.grill);b.writeBoolean(e.butcher);b.writeBoolean(e.collector);b.writeBoolean(e.miner);b.writeBoolean(e.fisherman);b.writeBoolean(e.aquarist);}}
        public static Bounds decode(FriendlyByteBuf b){int n=b.readVarInt();if(n<0||n>4096)throw new IllegalArgumentException("bounds");var out=new ArrayList<Bound>();for(int i=0;i<n;i++)out.add(new Bound(b.readResourceLocation(),b.readBlockPos(),b.readVarInt(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean()));return new Bounds(List.copyOf(out));}
        public void handle(Supplier<NetworkEvent.Context> c){DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->br.com.kraftcity.industry.client.WorkPreview.set(entries));c.get().setPacketHandled(true);}
    }
    public record FishingLine(int entity,UUID worker,BlockPos hook,float x,float z,boolean bite,int timeout){
        void encode(FriendlyByteBuf b){
            b.writeVarInt(entity);b.writeUUID(worker);b.writeBlockPos(hook);b.writeFloat(x);b.writeFloat(z);b.writeBoolean(bite);b.writeVarInt(timeout);
        }
        static FishingLine decode(FriendlyByteBuf b){
            return new FishingLine(b.readVarInt(),b.readUUID(),b.readBlockPos(),b.readFloat(),b.readFloat(),b.readBoolean(),b.readVarInt());
        }
        void handle(Supplier<NetworkEvent.Context> c){
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->br.com.kraftcity.industry.client.FishingLines.receive(entity,worker,hook,x,z,bite,timeout));
            c.get().setPacketHandled(true);
        }
    }

    static void fishingLine(net.minecraft.world.entity.npc.Villager worker,BlockPos hook,net.minecraft.world.phys.Vec3 bobber,boolean bite){
        WorkNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(()->worker),
                new FishingLine(worker.getId(),worker.getUUID(),hook,(float)(bobber.x-hook.getX()),
                        (float)(bobber.z-hook.getZ()),bite,Math.min(20,EmploymentConfig.ACTION_TICKS.get())+8));
    }

    static void clearFishingLine(net.minecraft.world.entity.npc.Villager worker,BlockPos hook){
        WorkNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(()->worker),
                new FishingLine(worker.getId(),worker.getUUID(),hook,.5F,.5F,false,0));
    }

    public static void register(){
        WorkNetwork.CHANNEL.messageBuilder(FishingLine.class,10,NetworkDirection.PLAY_TO_CLIENT)
            .encoder(FishingLine::encode).decoder(FishingLine::decode).consumerMainThread(FishingLine::handle).add();
        WorkNetwork.CHANNEL.messageBuilder(Options.class,2,NetworkDirection.PLAY_TO_SERVER).encoder(Options::encode).decoder(Options::decode).consumerMainThread(Options::handle).add();
        WorkNetwork.CHANNEL.messageBuilder(Bounds.class,3,NetworkDirection.PLAY_TO_CLIENT).encoder(Bounds::encode).decoder(Bounds::decode).consumerMainThread(Bounds::handle).add();
        WorkNetwork.CHANNEL.messageBuilder(TrainerPolicy.class,8,NetworkDirection.PLAY_TO_SERVER)
            .encoder(TrainerPolicy::encode).decoder(TrainerPolicy::decode).consumerMainThread(TrainerPolicy::handle).add();
        WorkNetwork.CHANNEL.messageBuilder(TrainerCatalog.class,9,NetworkDirection.PLAY_TO_CLIENT)
            .encoder(TrainerCatalog::encode).decoder(TrainerCatalog::decode).consumerMainThread(TrainerCatalog::handle).add();
    }
    public static void sendBounds(ServerPlayer p){
        var list=new ArrayList<Bound>();for(var s:EmploymentData.get(p.getLevel()).stations())if(s.active&&s.profession!=null&&s.dimension.equals(p.level.dimension())&&(s.sector==Profession.Sector.INDUSTRIAL||s.sector==Profession.Sector.COMMERCIAL)
                &&br.com.kraftcity.logistics.LimitViews.mode(s)==br.com.kraftcity.logistics.LimitViews.Mode.AREA&&p.distanceToSqr(s.pos.getX(),s.pos.getY(),s.pos.getZ())<65536&&list.size()<4096)
            list.add(new Bound(s.dimension.location(),s.pos,IndustrialRules.size(p.getLevel(),s),s.profession==Profession.FARMER,s.profession==Profession.BEEKEEPER,IndustrialRules.centeredArea(s.profession),s.sector==Profession.Sector.COMMERCIAL,s.profession==Profession.GRILL_COOK,IndustrialRules.husbandry(s.profession),s.profession==Profession.COLLECTOR,s.profession==Profession.MINER,s.profession==Profession.FISHERMAN,s.profession==Profession.AQUARIST));
        WorkNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new Bounds(List.copyOf(list)));
    }
    private IndustryNetwork(){}
}
