package br.com.residenciasaldeoes.menu;

import br.com.kraftcity.compat.BlockInteraction;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import br.com.residenciasaldeoes.network.ModNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.List;

public class AnchorMenu extends AbstractContainerMenu {
 public static final int WIDTH=316;
 private final java.util.UUID workStation, workResident, viaWorker;
 private final long workerEpoch;
 public java.util.UUID workResident(){return workResident;}
 private final BlockPos pos;private final Player ownerPlayer;private int syncedResidents,syncedSize=ResidenceData.MIN_SIZE,syncedHeight=ResidenceData.MIN_HEIGHT;private boolean chestLinked;private List<ModNetwork.ResidentEntry> lastResidents=List.of();private long lastResidentSync=Long.MIN_VALUE;
 public AnchorMenu(int id,Inventory i,FriendlyByteBuf b){this(id,i,b.readBlockPos(),b.readableBytes()>0?b.readUUID():null,b.readableBytes()>0?b.readUUID():null,null,0);}
 public AnchorMenu(int id,Inventory i,BlockPos p){this(id,i,p,null,null,null,0);}
 private AnchorMenu(int id,Inventory i,BlockPos p,java.util.UUID station,java.util.UUID worker,java.util.UUID viaWorker,long epoch){super(ResidenciasDosAldeoes.ANCHOR_MENU.get(),id);pos=p;ownerPlayer=i.player;workStation=station;workResident=worker;this.viaWorker=viaWorker;workerEpoch=epoch;
  if(workResident!=null)return;
  BlockEntity anchor=i.player.level().getBlockEntity(p);
  Container output=anchor instanceof br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity be?be:new SimpleContainer(ResidentialAnchorBlockEntity.OUTPUT_SLOTS);
  int outputRowLeft=(WIDTH-(ResidentialAnchorBlockEntity.OUTPUT_SLOTS*18+(ResidentialAnchorBlockEntity.OUTPUT_SLOTS-1)*3))/2;
  for(int slot=0;slot<ResidentialAnchorBlockEntity.OUTPUT_SLOTS;slot++){final int index=slot;addSlot(new Slot(output,index,outputRowLeft+slot*21,210){@Override public boolean mayPlace(ItemStack stack){return false;}});}

  addDataSlot(new DataSlot(){public int get(){BlockEntity b=i.player.level().getBlockEntity(p);return b instanceof br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity a?a.getResidentCount():0;}public void set(int v){syncedResidents=v;}});
  addDataSlot(new DataSlot(){public int get(){BlockEntity b=i.player.level().getBlockEntity(p);return b instanceof br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity a?a.getSize():3;}public void set(int v){syncedSize=v;}});
  addDataSlot(new DataSlot() {
   public int get() { return anchor instanceof ResidentialAnchorBlockEntity a ? a.getHeight() : ResidenceData.MIN_HEIGHT; }
   public void set(int value) { syncedHeight = value; }
  });
  addDataSlot(new DataSlot(){
   public int get(){return i.player.level() instanceof ServerLevel level
       &&level.getBlockEntity(p) instanceof ResidentialAnchorBlockEntity a
       &&br.com.residenciasaldeoes.block.ResidenceChestBinding.target(level,a)!=null?1:0;}
   public void set(int value){chestLinked=value!=0;}
  });
 }
 @Override public ItemStack quickMoveStack(Player player,int index){
  if(workResident!=null||index<0||index>=ResidentialAnchorBlockEntity.OUTPUT_SLOTS)return ItemStack.EMPTY;
  Slot slot=slots.get(index);if(!slot.hasItem()||!slot.mayPickup(player))return ItemStack.EMPTY;
  ItemStack before=slot.getItem().copy();ItemStack offered=before.copy();int count=offered.getCount();
  player.getInventory().add(offered);int moved=count-offered.getCount();if(moved<=0)return ItemStack.EMPTY;
  ItemStack taken=slot.remove(moved);slot.onTake(player,taken);return taken;
 }
 public boolean chestLinked(){return chestLinked;}
 public BlockPos getPos(){return pos;}public int getSize(Player p){return syncedSize;}public int getCount(Player p){return syncedResidents;}
 public int getHeight(){return syncedHeight;}
 @Override public void broadcastChanges(){super.broadcastChanges();if(!(ownerPlayer instanceof ServerPlayer p)||!(p.level() instanceof ServerLevel l))return;long now=l.getGameTime();boolean first=lastResidentSync==Long.MIN_VALUE;if(!first&&now-lastResidentSync<10)return;lastResidentSync=now;sendResidentSnapshot(p,l,now,first);}
 /** Sends the persistent resident records and their current resource indicators to this menu's player. */
 public void sendResidentSnapshot(ServerPlayer p){if(!(p.level() instanceof ServerLevel l)||p.containerMenu!=this)return;lastResidentSync=l.getGameTime();sendResidentSnapshot(p,l,lastResidentSync,true);}
 private void sendResidentSnapshot(ServerPlayer p,ServerLevel l,long now,boolean force){ResidenceData d=ResidenceData.get(l);
  if(workResident!=null){
   if(!stillValid(p))return;
   var skin=d.residentSkin(workResident);
   var entry=new ModNetwork.ResidentEntry(workResident,d.residentName(workResident),false,true,false,false,
      skin==null?"":skin.key(),skin==null?br.com.residenciasaldeoes.data.SkinApplicationMode.COMPLETE:skin.mode(),
      d.residentOpacity(workResident),d.residentModel(workResident));
   var entries=List.of(entry);
   if(force||!entries.equals(lastResidents)){lastResidents=entries;ModNetwork.sendResidents(p,pos,entries);}
   return;
  }
  ResidenceData.Home h=d.home(l,pos);int[] resources=countResources(l,h);List<java.util.UUID> ids=new java.util.ArrayList<>(d.residents(l.dimension(),pos));for(var id:ids)if(l.getEntity(id) instanceof net.minecraft.world.entity.npc.villager.Villager villager)d.updateResidentAge(villager);List<VillagerResidenceEvents.ProductionAllocation> allocation=VillagerResidenceEvents.allocateDailyProduction(ids,resources,d::residentIsBaby);java.util.ArrayList<ModNetwork.ResidentEntry> entries=new java.util.ArrayList<>(ids.size());for(int idx=0;idx<ids.size();idx++){var id=ids.get(idx);var benefits=allocation.get(idx);ResidenceData.ResidentSkin skin=d.residentSkin(id);entries.add(new ModNetwork.ResidentEntry(id,d.residentName(id),benefits.bed(),br.com.kraftcity.api.ResidentialWorkIndicator.resolve(l,id,benefits.workstation()),benefits.chest(),benefits.food(),skin==null?"":skin.key(),skin==null?br.com.residenciasaldeoes.data.SkinApplicationMode.COMPLETE:skin.mode(),d.residentOpacity(id),d.residentModel(id),d.residentHunger(id),profession(l,id)));}List<ModNetwork.ResidentEntry> es=List.copyOf(entries);if(force||!es.equals(lastResidents)||now%100==0){lastResidents=es;ModNetwork.sendResidents(p,pos,lastResidents);}}
 private static String profession(ServerLevel level,java.util.UUID resident){
  var job=br.com.kraftcity.employment.EmploymentData.get(level).assigned(resident);
  return job==null||job.profession==null?"":br.com.kraftcity.military.Military.military(job)
      ?br.com.kraftcity.military.MilitaryRole.of(job).label:job.profession.label;
 }

 public static int[] countResources(ServerLevel level, ResidenceData.Home home) {
  int beds = 0, work = 0, chests = 0, food = 0;
  for (var pos : home.cells()) {
   if (!level.hasChunkAt(pos)) continue;
   var state = level.getBlockState(pos);
   var block = state.getBlock();
   if (block == Blocks.CAKE || br.com.residenciasaldeoes.block.IronPlateBlock.food(state)
       != br.com.residenciasaldeoes.block.IronPlateBlock.Food.EMPTY) food++;
   if (block instanceof BedBlock && state.getValue(BedBlock.PART) == net.minecraft.world.level.block.state.properties.BedPart.HEAD) {
    var foot = pos.relative(state.getValue(BedBlock.FACING).getOpposite());
    if (home.contains(foot) && level.hasChunkAt(foot) && level.getBlockState(foot).getBlock() instanceof BedBlock) beds++;
   }
   if (block instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.RIGHT) chests++;
   if (block == Blocks.COMPOSTER || block == Blocks.BARREL || block == Blocks.SMOKER || block == Blocks.BLAST_FURNACE
       || block == Blocks.FLETCHING_TABLE || block == Blocks.CARTOGRAPHY_TABLE || block == Blocks.BREWING_STAND
       || block == Blocks.CAULDRON || block == Blocks.LECTERN || block == Blocks.STONECUTTER || block == Blocks.LOOM
       || block == Blocks.GRINDSTONE || block == Blocks.SMITHING_TABLE || block == Blocks.CRAFTING_TABLE) work++;
  }
  return new int[]{beds, work, chests, food};
 }

 public static void openWorkAppearance(ServerPlayer player,br.com.kraftcity.employment.EmploymentData.Station station){
  openWorkAppearance(player,station,null);
 }

 public static void openWorkAppearance(ServerPlayer player,br.com.kraftcity.employment.EmploymentData.Station station,java.util.UUID viaWorker){
  openWorkAppearance(player,station,viaWorker,station.worker);
 }

 public static void openWorkAppearance(ServerPlayer player,br.com.kraftcity.employment.EmploymentData.Station station,
     java.util.UUID viaWorker,java.util.UUID worker){
  if(!station.hasWorker(worker))return;
  long epoch=br.com.kraftcity.employment.Employment.epoch(station);
  var probe=new AnchorMenu(-1,player.getInventory(),station.pos,station.id,worker,viaWorker,epoch);
  if(!probe.canEditAppearance(player,worker))return;
  if (station.profession == br.com.kraftcity.employment.Profession.BUILDER && player.containerMenu != player.inventoryMenu)
      player.doCloseContainer();
  player.openMenu(new net.minecraft.world.SimpleMenuProvider(
      (id,inventory,p)->new AnchorMenu(id,inventory,station.pos,station.id,worker,viaWorker,epoch),
      net.minecraft.network.chat.Component.literal("Aparência do Trabalhador")),
      buffer->{buffer.writeBlockPos(station.pos);buffer.writeUUID(station.id);buffer.writeUUID(worker);});
 }

 public boolean canEditAppearance(ServerPlayer player,java.util.UUID resident){
  if(resident==null||!stillValid(player)||!player.mayBuild()||player.isSpectator()||!player.level().mayInteract(player,pos))return false;
  var home=ResidenceData.get(player.level()).owner(resident);
  if(home==null||!home.dimension.equals(player.level().dimension())
     ||(workResident==null?!home.pos.equals(pos):!workResident.equals(resident)))return false;
  if(!player.level().hasChunkAt(pos))return false;
  boolean canInteract = BlockInteraction.canUseBlock(player,net.minecraft.world.InteractionHand.MAIN_HAND,pos,
      new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos),net.minecraft.core.Direction.UP,pos,false));
  return canInteract;
 }

 @Override public boolean clickMenuButton(Player player,int action){
  if(action!=0||workResident==null||!(player instanceof ServerPlayer server)||!stillValid(player))return false;
  br.com.kraftcity.employment.WorkBlock.open(server,
      br.com.kraftcity.employment.EmploymentData.get(server.level()).station(workStation),viaWorker);
  return true;
 }

 @Override public boolean stillValid(Player p){
  if(workResident!=null){
   if(p.level().isClientSide())return true;
   if(p!=ownerPlayer||!(p instanceof ServerPlayer player))return false;
   var station=br.com.kraftcity.employment.EmploymentData.get(player.level()).station(workStation);
   if(viaWorker!=null)return station!=null&&station.hasWorker(workResident)&&br.com.kraftcity.employment.Employment.validWorkerMenu(p,station,viaWorker,workerEpoch);
   if(p.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(pos))>=64||!p.level().hasChunkAt(pos))return false;
   return station!=null&&station.active&&station.hasWorker(workResident)&&station.at(player.level(),pos)
        &&p.level().getBlockEntity(pos) instanceof br.com.kraftcity.employment.WorkBlockEntity post&&workStation.equals(post.identity());
  }
  return p.distanceToSqr(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)<64&&p.level().getBlockEntity(pos) instanceof br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;}
}
