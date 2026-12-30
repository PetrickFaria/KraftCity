package br.com.residenciasaldeoes.network;

import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import net.neoforged.neoforge.network.PacketDistributor;

import net.neoforged.neoforge.network.handling.IPayloadContext;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import net.minecraft.network.codec.StreamCodec;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import br.com.residenciasaldeoes.data.ResidentModelType;
import br.com.residenciasaldeoes.data.SkinApplicationMode;
import br.com.residenciasaldeoes.data.WardrobePackage;
import br.com.residenciasaldeoes.menu.AnchorMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.network.chat.Component;
import java.util.*;
import java.io.ByteArrayInputStream;
import javax.imageio.ImageIO;

public final class ModNetwork {

 public static final int MAX_SKIN_BYTES=WardrobePackage.MAX_ARCHIVE_BYTES;

 private ModNetwork(){}
 public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("18");
        registrar.playToServer(Action.TYPE, StreamCodec.ofMember(Action::encode, Action::decode), Action::handle);
  registrar.playToClient(Previews.TYPE, StreamCodec.ofMember(Previews::encode, Previews::decode), Previews::handle);
  registrar.playToClient(Residents.TYPE, StreamCodec.ofMember(Residents::encode, Residents::decode), Residents::handle);
  registrar.playToServer(AssignSkin.TYPE, StreamCodec.ofMember(AssignSkin::encode, AssignSkin::decode), AssignSkin::handle);
  registrar.playToClient(SkinSync.TYPE, StreamCodec.ofMember(SkinSync::encode, SkinSync::decode), SkinSync::handle);
  registrar.playToClient(OpacitySync.TYPE, StreamCodec.ofMember(OpacitySync::encode, OpacitySync::decode), OpacitySync::handle);
  registrar.playToClient(ResidentModelSync.TYPE, StreamCodec.ofMember(ResidentModelSync::encode, ResidentModelSync::decode), ResidentModelSync::handle);
  registrar.playToServer(br.com.kraftcity.logistics.LimitViews.Cycle.TYPE, StreamCodec.ofMember(br.com.kraftcity.logistics.LimitViews.Cycle::encode, br.com.kraftcity.logistics.LimitViews.Cycle::decode), br.com.kraftcity.logistics.LimitViews.Cycle::handle);
  registrar.playToClient(br.com.kraftcity.logistics.LimitViews.Snapshot.TYPE, StreamCodec.ofMember(br.com.kraftcity.logistics.LimitViews.Snapshot::encode, br.com.kraftcity.logistics.LimitViews.Snapshot::decode), br.com.kraftcity.logistics.LimitViews.Snapshot::handle);
  registrar.playToClient(RegistrationMode.TYPE, StreamCodec.ofMember(RegistrationMode::encode, RegistrationMode::decode), RegistrationMode::handle);
  registrar.playToServer(CancelRegistration.TYPE, StreamCodec.ofMember((message,buffer)->{}, buffer->new CancelRegistration()), CancelRegistration::handle);
  registrar.playToClient(WidthRejected.TYPE, StreamCodec.ofMember(WidthRejected::encode, WidthRejected::decode), WidthRejected::handle);
  br.com.kraftcity.logistics.ChestSelection.register(registrar);
 }
 public static void registrationMode(ServerPlayer player,boolean enabled){
  PacketDistributor.sendToPlayer(player, new RegistrationMode(enabled));
 }
 public record RegistrationMode(boolean enabled) implements CustomPacketPayload {
        public static final Type<RegistrationMode> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "residential/registration_mode"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

  void encode(FriendlyByteBuf buffer){buffer.writeBoolean(enabled);}
  static RegistrationMode decode(FriendlyByteBuf buffer){return new RegistrationMode(buffer.readBoolean());}
  void handle(IPayloadContext context){
   br.com.kraftcity.core.ClientCallbacks.run(()->br.com.residenciasaldeoes.client.ResidentRegistrationInput.active(enabled));

  }
 }
 public record CancelRegistration() implements CustomPacketPayload {
        public static final Type<CancelRegistration> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "residential/cancel_registration"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

  void handle(IPayloadContext context){
   var player=br.com.kraftcity.core.KraftNetworking.sender(context);
   if(player!=null)br.com.residenciasaldeoes.VillagerResidenceEvents.cancelRegistration(player);

  }
 }
 public record WidthRejected(int containerId, int width) implements CustomPacketPayload {
        public static final Type<WidthRejected> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "residential/width_rejected"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

  void encode(FriendlyByteBuf buffer) {
   buffer.writeVarInt(containerId);
   buffer.writeVarInt(width);
  }
  static WidthRejected decode(FriendlyByteBuf buffer) {
   return new WidthRejected(buffer.readVarInt(), buffer.readVarInt());
  }
  void handle(IPayloadContext context) {
   br.com.kraftcity.core.ClientCallbacks.run(() ->
       br.com.residenciasaldeoes.client.AnchorScreen.receiveWidthRejection(containerId, width));

  }
 }
 public static void action(BlockPos p,int a,int v){ClientPacketDistributor.sendToServer(new Action(p,a,v,null,""));}
 public static void reorderResident(BlockPos p,UUID resident,int destinationIndex){ClientPacketDistributor.sendToServer(new Action(p,12,destinationIndex,resident,""));}
 public static void unlinkResident(BlockPos p,UUID id){ClientPacketDistributor.sendToServer(new Action(p,4,0,id,""));}
 public static void renameResident(BlockPos p,UUID id,String name){ClientPacketDistributor.sendToServer(new Action(p,5,0,id,name));}
 public static void unlinkAll(BlockPos p){ClientPacketDistributor.sendToServer(new Action(p,6,0,null,""));}
 public static void setPreview(BlockPos p,boolean enabled){ClientPacketDistributor.sendToServer(new Action(p,7,enabled?1:0,null,""));}
 public static void requestResidents(BlockPos p){ClientPacketDistributor.sendToServer(new Action(p,8,0,null,""));}
 public static void assignSkin(BlockPos pos,UUID resident,String key,byte[] png,SkinApplicationMode mode){ClientPacketDistributor.sendToServer(new AssignSkin(pos,resident,key,png,mode));}
 public static void requestSkin(BlockPos pos,UUID resident){ClientPacketDistributor.sendToServer(new Action(pos,9,0,resident,""));}
 public static void setResidentOpacity(BlockPos pos,UUID resident,int opacity){ClientPacketDistributor.sendToServer(new Action(pos,10,opacity,resident,""));}
 public static void setResidentModel(BlockPos pos,UUID resident,ResidentModelType type){ClientPacketDistributor.sendToServer(new Action(pos,11,type==ResidentModelType.STEVE?1:0,resident,""));}
 public static void broadcastSkin(UUID id,ResidenceData.ResidentSkin skin){if(skin==null){clearSkin(id);return;}PacketDistributor.sendToAllPlayers(new SkinSync(id,skin.key(),skin.png(),skin.mode()));}
 public static void clearSkin(UUID id){PacketDistributor.sendToAllPlayers(new SkinSync(id,"",new byte[0],SkinApplicationMode.COMPLETE));}
 public static void clearResidentAppearance(UUID id){clearSkin(id);PacketDistributor.sendToAllPlayers(new OpacitySync(id,-1));PacketDistributor.sendToAllPlayers(new ResidentModelSync(id,-1));}
 public static void sendOpacity(ServerPlayer player,UUID id,int opacity){PacketDistributor.sendToPlayer(player, new OpacitySync(id,opacity));}
 public static void broadcastOpacity(ServerLevel level,ServerPlayer sender,UUID id,int opacity){net.minecraft.world.entity.Entity entity=level.getEntity(id);if(entity!=null)PacketDistributor.sendToPlayersTrackingEntityAndSelf(entity, new OpacitySync(id,opacity));else sendOpacity(sender,id,opacity);}
 public static void sendResidentModel(ServerPlayer player,UUID id,ResidentModelType type){PacketDistributor.sendToPlayer(player, new ResidentModelSync(id,type.ordinal()));}
 public static void broadcastResidentModel(ServerLevel level,ServerPlayer sender,UUID id,ResidentModelType type){net.minecraft.world.entity.Entity entity=level.getEntity(id);if(entity!=null)PacketDistributor.sendToPlayersTrackingEntityAndSelf(entity, new ResidentModelSync(id,type.ordinal()));else sendResidentModel(sender,id,type);}
 public static void sendSkin(ServerPlayer player,UUID id,ResidenceData.ResidentSkin skin){if(skin!=null)PacketDistributor.sendToPlayer(player, new SkinSync(id,skin.key(),skin.png(),skin.mode()));}
 public static void sendResidents(ServerPlayer p,BlockPos pos,List<ResidentEntry> e){PacketDistributor.sendToPlayer(p, new Residents(p.level().dimension().identifier(),pos,e,previewEnabled(p,p.level().dimension().identifier(),pos)));}
 public static void sendPreviews(ServerPlayer p,List<PreviewEntry> e){PacketDistributor.sendToPlayer(p, new Previews(e));}
 public record ResidentEntry(UUID id,String name,boolean bed,boolean work,boolean chest,boolean food,String skinKey,SkinApplicationMode skinMode,int opacity,ResidentModelType modelType,int hunger,String profession){
  public ResidentEntry(UUID id,String name,boolean bed,boolean work,boolean chest,boolean food,String skinKey,SkinApplicationMode skinMode,int opacity,ResidentModelType modelType){this(id,name,bed,work,chest,food,skinKey,skinMode,opacity,modelType,20,"");}
  public ResidentEntry(UUID id,String name,boolean bed,boolean work,boolean chest,boolean food,String skinKey,
                       SkinApplicationMode skinMode,int opacity,ResidentModelType modelType,int hunger){
   this(id,name,bed,work,chest,food,skinKey,skinMode,opacity,modelType,hunger,"");
  }
  public ResidentEntry(UUID id,String name,boolean bed,boolean work,boolean chest){this(id,name,bed,work,chest,false,"",SkinApplicationMode.COMPLETE,100,ResidentModelType.VILLAGER);}
  public ResidentEntry(UUID id,String name,boolean bed,boolean work,boolean chest,String skinKey){this(id,name,bed,work,chest,false,skinKey,SkinApplicationMode.COMPLETE,100,ResidentModelType.VILLAGER);}
  public ResidentEntry(UUID id,String name,boolean bed,boolean work,boolean chest,String skinKey,SkinApplicationMode skinMode){this(id,name,bed,work,chest,false,skinKey,skinMode,100,ResidentModelType.VILLAGER);}
  public ResidentEntry(UUID id,String name,boolean bed,boolean work,boolean chest,boolean food,String skinKey,SkinApplicationMode skinMode,int opacity){this(id,name,bed,work,chest,food,skinKey,skinMode,opacity,ResidentModelType.VILLAGER);}
 }
 public record PreviewEntry(Identifier dimension,BlockPos pos,int size,int height,boolean permanent){}
 public record Action(BlockPos pos,int action,int value,UUID resident,String text) implements CustomPacketPayload {
        public static final Type<Action> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "residential/action"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

  void encode(FriendlyByteBuf b){b.writeBlockPos(pos);b.writeVarInt(action);b.writeVarInt(value);b.writeBoolean(resident!=null);if(resident!=null)b.writeUUID(resident);b.writeUtf(text,128);}
  static Action decode(FriendlyByteBuf b){BlockPos p=b.readBlockPos();int a=b.readVarInt(),v=b.readVarInt();UUID u=b.readBoolean()?b.readUUID():null;return new Action(p,a,v,u,b.readUtf(128));}
  void handle(IPayloadContext c){ServerPlayer p=br.com.kraftcity.core.KraftNetworking.sender(c);if(p==null)return;c.enqueueWork(()->{
   if(!(p.containerMenu instanceof AnchorMenu m)||!m.getPos().equals(pos)||!m.stillValid(p))return;
   if(m.workResident()!=null||action>=9&&action<=11){
    var level=p.level();var data=ResidenceData.get(level);
    if(action==8){m.sendResidentSnapshot(p);return;}
    if(!m.canEditAppearance(p,resident))return;
    switch(action){
     case 9->sendSkin(p,resident,data.residentSkin(resident));
     case 10->{data.setResidentOpacity(resident,value);broadcastOpacity(level,p,resident,data.residentOpacity(resident));m.sendResidentSnapshot(p);}
     case 11->{var type=ResidentModelType.byId(value);data.setResidentModel(resident,type);broadcastResidentModel(level,p,resident,type);m.sendResidentSnapshot(p);}
    }
    return;
   }
   if(!(p.level().getBlockEntity(pos) instanceof ResidentialAnchorBlockEntity))return;
   ResidentialAnchorBlockEntity be=(ResidentialAnchorBlockEntity)p.level().getBlockEntity(pos);ServerLevel sl=(ServerLevel)p.level();ResidenceData d=ResidenceData.get(sl);
   switch(action){
    case 0 -> {
     if (!ResidenceData.validSize(value) || !p.mayBuild() || p.isSpectator() || !sl.mayInteract(p,pos)) return;
     if (be.setSize(value)) sendDimensions(p, be);
     else PacketDistributor.sendToPlayer(p, new WidthRejected(m.containerId, value));
    }
    case 1->br.com.residenciasaldeoes.VillagerResidenceEvents.startRegistration(p,pos);
    case 2->{br.com.residenciasaldeoes.VillagerResidenceEvents.cancelRegistration(p);var t=p.getPersistentData();boolean on=t.getBooleanOr("residenciasaldeoes_unlink", false);t.putBoolean("residenciasaldeoes_unlink",!on);t.putLong("residenciasaldeoes_anchor",pos.asLong());t.putString("residenciasaldeoes_dimension",p.level().dimension().identifier().toString());p.sendSystemMessage(Component.translatable(!on?"message.residenciasaldeoes.unlink_on":"message.residenciasaldeoes.unlink_off"),true);}
    case 4->{if(resident!=null){ResidenceData.Home h=d.owner(resident);if(h!=null&&h.dimension.equals(sl.dimension())&&h.pos.equals(pos)){d.unlink(sl,resident);p.sendSystemMessage(Component.translatable("message.residenciasaldeoes.unlinked_one"),true);}}}
    case 5->{if(resident!=null){ResidenceData.Home h=d.owner(resident);if(h!=null&&h.dimension.equals(sl.dimension())&&h.pos.equals(pos)){String n=text.trim();if(!n.isEmpty()){d.renameResident(resident,n);if(sl.getEntity(resident) instanceof Villager v){v.setCustomName(Component.literal(n));v.setCustomNameVisible(true);}}}}}
    case 6->{d.unlinkResidents(sl,sl.dimension(),pos);p.sendSystemMessage(Component.translatable("message.residenciasaldeoes.unlinked_all"),true);}
    case 7->{setPreviewMode(p,sl.dimension().identifier(),pos,br.com.kraftcity.logistics.LimitViews.Mode.read(value));br.com.residenciasaldeoes.VillagerResidenceEvents.syncPreviews(p);}
    case 8->m.sendResidentSnapshot(p);
    case 12->{if(resident!=null){ResidenceData.Home h=d.owner(resident);if(h!=null&&h.dimension.equals(sl.dimension())&&h.pos.equals(pos)&&d.reorderResident(sl.dimension(),pos,resident,value))m.sendResidentSnapshot(p);}}
    case 13->br.com.residenciasaldeoes.block.ResidenceChestBinding.begin(p,be);
    case 14->br.com.residenciasaldeoes.block.ResidenceChestBinding.unlink(p,be);
    case 15 -> {
     if ((value == 1 || value == -1) && p.mayBuild() && !p.isSpectator() && sl.mayInteract(p,pos)
         && be.setHeight(be.getHeight() + value)) sendDimensions(p, be);
    }
   }
  });}
 }
 private static void sendDimensions(ServerPlayer player, ResidentialAnchorBlockEntity anchor) {
  player.sendSystemMessage(Component.translatable("message.residenciasaldeoes.size_set",
      anchor.getSize(), anchor.getSize(), anchor.getHeight()), true);
 }
 private static String previewKey(Identifier d,BlockPos p){return "residenciasaldeoes_preview_"+d.toString().replace(':','_')+"_"+p.asLong();}
 public static boolean previewEnabled(ServerPlayer p,Identifier d,BlockPos pos){return previewMode(p,d,pos)==br.com.kraftcity.logistics.LimitViews.Mode.AREA;}
 public static br.com.kraftcity.logistics.LimitViews.Mode previewMode(ServerPlayer p,Identifier d,BlockPos pos){
  return br.com.kraftcity.logistics.LimitViews.Mode.read(p.getPersistentData().getIntOr(previewKey(d,pos), br.com.kraftcity.logistics.LimitViews.Mode.AREA.ordinal()));
 }
 public static void setPreviewMode(ServerPlayer p,Identifier d,BlockPos pos,br.com.kraftcity.logistics.LimitViews.Mode mode){
  p.getPersistentData().putInt(previewKey(d,pos),mode.ordinal());
 }
 public record Previews(List<PreviewEntry> entries) implements CustomPacketPayload {
        public static final Type<Previews> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "residential/previews"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
void encode(FriendlyByteBuf b){b.writeVarInt(entries.size());for(var e:entries){b.writeIdentifier(e.dimension());b.writeBlockPos(e.pos());b.writeVarInt(e.size());b.writeVarInt(e.height());b.writeBoolean(e.permanent());}}static Previews decode(FriendlyByteBuf b){int n=Math.min(256,b.readVarInt());List<PreviewEntry> a=new ArrayList<>(n);for(int i=0;i<n;i++)a.add(new PreviewEntry(b.readIdentifier(),b.readBlockPos(),b.readVarInt(),b.readVarInt(),b.readBoolean()));return new Previews(List.copyOf(a));}void handle(IPayloadContext c){c.enqueueWork(()->br.com.kraftcity.core.ClientCallbacks.run(()->{br.com.residenciasaldeoes.client.ResidencePreview.setEntries(entries);br.com.residenciasaldeoes.client.AnchorScreen.receivePreviewStates(entries);}));}}
 public record Residents(Identifier dimension,BlockPos pos,List<ResidentEntry> entries,boolean preview) implements CustomPacketPayload {
        public static final Type<Residents> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "residential/residents"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
void encode(FriendlyByteBuf b){b.writeIdentifier(dimension);b.writeBlockPos(pos);b.writeVarInt(entries.size());for(var e:entries){b.writeUUID(e.id());b.writeUtf(e.name(),128);b.writeBoolean(e.bed());b.writeBoolean(e.work());b.writeBoolean(e.chest());b.writeBoolean(e.food());b.writeUtf(e.skinKey(),64);b.writeBoolean(e.skinMode()==SkinApplicationMode.COMPLETE);b.writeByte(e.opacity());b.writeByte(e.modelType().ordinal());b.writeByte(e.hunger());b.writeUtf(e.profession(),64);}b.writeBoolean(preview);}static Residents decode(FriendlyByteBuf b){Identifier dimension=b.readIdentifier();BlockPos p=b.readBlockPos();int n=Math.min(64,b.readVarInt());List<ResidentEntry> e=new ArrayList<>(n);for(int i=0;i<n;i++)e.add(new ResidentEntry(b.readUUID(),b.readUtf(128),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readBoolean(),b.readUtf(64),b.readBoolean()?SkinApplicationMode.COMPLETE:SkinApplicationMode.PARTIAL,b.readUnsignedByte(),ResidentModelType.byId(b.readUnsignedByte()),b.readUnsignedByte(),b.readUtf(64)));return new Residents(dimension,p,List.copyOf(e),b.readBoolean());}void handle(IPayloadContext c){c.enqueueWork(()->br.com.kraftcity.core.ClientCallbacks.run(()->br.com.residenciasaldeoes.client.AnchorScreen.receiveResidents(dimension,pos,entries,preview)));}}
 public record AssignSkin(BlockPos pos,UUID resident,String key,byte[] png,SkinApplicationMode mode) implements CustomPacketPayload {
        public static final Type<AssignSkin> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "residential/assign_skin"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

  void encode(FriendlyByteBuf b){b.writeBlockPos(pos);b.writeUUID(resident);b.writeUtf(key,64);b.writeByteArray(png);b.writeBoolean(mode==SkinApplicationMode.COMPLETE);}
  static AssignSkin decode(FriendlyByteBuf b){BlockPos p=b.readBlockPos();UUID id=b.readUUID();String key=b.readUtf(64);byte[] png=b.readByteArray(MAX_SKIN_BYTES);return new AssignSkin(p,id,key,png,b.readBoolean()?SkinApplicationMode.COMPLETE:SkinApplicationMode.PARTIAL);}
  void handle(IPayloadContext c){ServerPlayer p=br.com.kraftcity.core.KraftNetworking.sender(c);if(p==null)return;c.enqueueWork(()->{
   if(!(p.containerMenu instanceof AnchorMenu m)||!m.getPos().equals(pos)||!m.canEditAppearance(p,resident))return;
   ResidenceData data=ResidenceData.get(p.level());
   if(key.isEmpty()&&png.length==0){data.setResidentSkin(resident,"",new byte[0],mode);clearSkin(resident);m.sendResidentSnapshot(p);return;}
   if(!br.com.residenciasaldeoes.data.SkinDirectory.validKey(key))return;
   if(png.length==0){if(!data.setResidentSkinMode(resident,key,mode))return;}
   else {if(!validSkinPayload(png))return;data.setResidentSkin(resident,key,png,mode);}
   broadcastSkin(resident,data.residentSkin(resident));m.sendResidentSnapshot(p);
  });}
 }
 public static boolean validSkinPayload(byte[] png){
  if(png!=null&&png.length>3&&png[0]=='P'&&png[1]=='K'){try{WardrobePackage.parse(png);return true;}catch(Exception invalid){return false;}}
  return validSkinPng(png);
 }
 public static boolean validSkinPng(byte[] png){
  if(png==null||png.length<24||png.length>MAX_SKIN_BYTES)return false;
  byte[] signature={(byte)137,80,78,71,13,10,26,10};for(int i=0;i<8;i++)if(png[i]!=signature[i])return false;
  int w=readInt(png,16),h=readInt(png,20);if(!(png[12]=='I'&&png[13]=='H'&&png[14]=='D'&&png[15]=='R'&&w==h&&Set.of(64,128,256,512,1024).contains(w)))return false;
  try{var image=ImageIO.read(new ByteArrayInputStream(png));return image!=null&&image.getWidth()==w&&image.getHeight()==h;}catch(Exception invalid){return false;}
 }
 private static int readInt(byte[] b,int i){return (b[i]&255)<<24|(b[i+1]&255)<<16|(b[i+2]&255)<<8|(b[i+3]&255);}
 public record OpacitySync(UUID resident,int opacity) implements CustomPacketPayload {
        public static final Type<OpacitySync> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "residential/opacity_sync"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

  void encode(FriendlyByteBuf b){b.writeUUID(resident);b.writeByte(opacity);}
  static OpacitySync decode(FriendlyByteBuf b){return new OpacitySync(b.readUUID(),b.readByte());}
  void handle(IPayloadContext c){c.enqueueWork(()->br.com.kraftcity.core.ClientCallbacks.run(()->{if(opacity<0)br.com.residenciasaldeoes.client.ResidentOpacity.clear(resident);else br.com.residenciasaldeoes.client.ResidentOpacity.set(resident,opacity);}));}
 }

 public record ResidentModelSync(UUID resident,int modelId) implements CustomPacketPayload {
        public static final Type<ResidentModelSync> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "residential/resident_model_sync"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

  void encode(FriendlyByteBuf b){b.writeUUID(resident);b.writeByte(modelId);}
  static ResidentModelSync decode(FriendlyByteBuf b){return new ResidentModelSync(b.readUUID(),b.readByte());}
  void handle(IPayloadContext c){c.enqueueWork(()->br.com.kraftcity.core.ClientCallbacks.run(()->{if(modelId<0)br.com.residenciasaldeoes.client.ResidentAppearanceModels.clear(resident);else br.com.residenciasaldeoes.client.ResidentAppearanceModels.set(resident,ResidentModelType.byId(modelId));}));}
 }

 public record SkinSync(UUID resident,String key,byte[] png,SkinApplicationMode mode) implements CustomPacketPayload {
        public static final Type<SkinSync> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes", "residential/skin_sync"));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

  void encode(FriendlyByteBuf b){b.writeUUID(resident);b.writeUtf(key,64);b.writeByteArray(png);b.writeBoolean(mode==SkinApplicationMode.COMPLETE);}
  static SkinSync decode(FriendlyByteBuf b){return new SkinSync(b.readUUID(),b.readUtf(64),b.readByteArray(MAX_SKIN_BYTES),b.readBoolean()?SkinApplicationMode.COMPLETE:SkinApplicationMode.PARTIAL);}
  void handle(IPayloadContext c){c.enqueueWork(()->br.com.kraftcity.core.ClientCallbacks.run(()->{br.com.residenciasaldeoes.client.VillagerSkinTextures.receive(resident,key,png,mode);br.com.residenciasaldeoes.client.AnchorScreen.skinReceived(resident);}));}
 }
}
