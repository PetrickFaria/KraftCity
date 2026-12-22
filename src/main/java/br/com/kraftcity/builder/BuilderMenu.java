package br.com.kraftcity.builder;

import br.com.kraftcity.persistence.ItemMetadata;
import br.com.kraftcity.employment.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;

public final class BuilderMenu extends AbstractContainerMenu {
    public final UUID stationId,via;public final BlockPos pos;public final Container stock,contract;private final Player player;
    private final long workerEpoch;
    public UUID viaWorker(){return via;}
    public static final int PREPARATION=0, PROJECTS=1, SETTINGS=2;
    public int page=PREPARATION;
    record UnknownConsent(UUID token, UUID schema, int operation, net.minecraft.world.level.block.Block plank){}
    UnknownConsent unknownConsent;
    boolean planMaterials;
    CompoundTag sentMaterials=new CompoundTag();
    UUID requirementsJob;
    long refreshRequirements;
    Map<Item,Integer> requirements=Map.of();
    CompoundTag sentSnapshot=new CompoundTag();
    public CompoundTag snapshot=new CompoundTag();public List<CompoundTag> library=List.of();public UUID selectedSchema,selectedJob;private int lastLibrary=-1;
    public final UUID selectedWorker;
    public final boolean viewingPersonal;
    public final Container inventory;
    public int uses=1;

    public BuilderMenu(int id,Inventory inv,FriendlyByteBuf b){
        this(id,inv,b.readUUID(),b.readBlockPos(),b.readBoolean()?b.readUUID():null,
            b.readBoolean()?b.readUUID():null,b.readBoolean(),null);
        page=b.readVarInt();
    }

    public BuilderMenu(int id,Inventory inv,EmploymentData.Station s,UUID via){
        this(id,inv,s.id,s.pos,via,via==null?s.worker:via,false,s);
    }

    private BuilderMenu(int id,Inventory inv,UUID station,BlockPos pos,UUID via,UUID selected,boolean personal,
                        EmploymentData.Station s){
        super(BuilderModule.MENU.get(),id);
        this.stationId=station;
        this.pos=pos;
        this.via=via;
        selectedWorker=selected;
        viewingPersonal=personal&&selected!=null;
        player=inv.player;
        workerEpoch=s==null?0:Employment.epoch(s);
        var data=player.level() instanceof ServerLevel level?BuilderData.get(level):null;
        stock=data==null?new SimpleContainer(32):data.stock;
        contract=s==null?new SimpleContainer(32):s;
        inventory=viewingPersonal?(data==null?new SimpleContainer(BuilderData.STORAGE):data.personalStock(selected)):stock;
        for(int row=0;row<3;row++)for(int col=0;col<9;col++)
            addSlot(new Slot(inventory,row*9+col,258+18*col,38+18*row, Slot.Section.CONTAINER){
                @Override public boolean isActive(){return page==PROJECTS;}
            });
        addSlot(new Slot(stock,BuilderData.INK,258,68, Slot.Section.CONTAINER){
            @Override public boolean isActive(){return page==PREPARATION;}
            @Override public boolean mayPlace(ItemStack stack){return stack.is(Items.INK_SAC);}
        });
        addSlot(new Slot(stock,BuilderData.EMERALDS,258,41, Slot.Section.CONTAINER){
            @Override public boolean isActive(){return page==PREPARATION;}
            @Override public boolean mayPlace(ItemStack stack){return stack.is(Items.EMERALD);}
        });
        addSlot(new Slot(stock,BuilderData.BLANK,204,108, Slot.Section.CONTAINER){
            @Override public boolean isActive(){return page==PREPARATION;}
            @Override public boolean mayPlace(ItemStack stack){return stack.is(BuilderModule.BLANK.get());}
        });
        addSlot(new Slot(stock,BuilderData.OUTPUT,396,108, Slot.Section.RESULT){
            @Override public boolean isActive(){return page==PREPARATION;}
            @Override public boolean mayPlace(ItemStack stack){return false;}
        });
        addSlot(new Slot(stock,BuilderData.PLAN,204,166, Slot.Section.CONTAINER){
            @Override public boolean isActive(){return page==PREPARATION;}
            @Override public boolean mayPlace(ItemStack stack){return confirmedPaper(stack);}
        });
        addSlot(new Slot(contract,EmploymentData.PAYMENT,8,241, Slot.Section.CONTAINER){
            @Override public boolean isActive(){return page==PREPARATION;}
            @Override public boolean mayPlace(ItemStack stack){return stack.is(Items.EMERALD);}
        });
        for(int row=0;row<3;row++)for(int col=0;col<9;col++)
            playerSlot(inv,9+row*9+col,258+18*col,214+18*row);
        for(int col=0;col<9;col++)playerSlot(inv,col,258+18*col,272);
    }

    private void playerSlot(Inventory inventory,int index,int x,int y){
        addSlot(new Slot(inventory,index,x,y, index < 9 ? Slot.Section.HOTBAR : Slot.Section.INVENTORY){
            @Override public boolean isActive(){return page!=SETTINGS;}
        });
    }

    private static boolean confirmedPaper(ItemStack stack){
        return stack.is(BuilderModule.PAPER.get())&&ItemMetadata.hasData(stack)&&ItemMetadata.copy(stack).getBooleanOr("Confirmed", false);
    }

    public EmploymentData.Station station(){return player.level() instanceof ServerLevel l?EmploymentData.get(l).station(stationId):null;}
    public static void open(ServerPlayer p,EmploymentData.Station s,UUID via){
        open(p,s,via,s.hasWorker(via)?via:s.worker,false);
    }

    public static void open(ServerPlayer p,EmploymentData.Station s,UUID via,UUID selected,boolean personal){
        var active=BuilderData.get(p.level()).activeJob(s);
        open(p,s,via,selected,personal,personal||active!=null?PROJECTS:PREPARATION);
    }

    public static void open(ServerPlayer p,EmploymentData.Station s,UUID via,UUID selected,boolean personal,int page){
        var active=BuilderData.get(p.level()).activeJob(s);
        p.openMenu(new SimpleMenuProvider((id,inv,x)->{
            var menu=new BuilderMenu(id,inv,s.id,s.pos,via,selected,personal,s);
            menu.page=page;
            menu.selectedJob=active==null?null:active.id;
            return menu;
        },Component.literal("Construtores")),b->{
                b.writeUUID(s.id);
                b.writeBlockPos(s.pos);
                b.writeBoolean(via!=null);
                if(via!=null)b.writeUUID(via);
                b.writeBoolean(selected!=null);
                if(selected!=null)b.writeUUID(selected);
                b.writeBoolean(personal);
                b.writeVarInt(page);
            });
    }

    @Override public boolean stillValid(Player p){
        if(p.level().isClientSide())return true;
        if(p!=player||!(p.level() instanceof ServerLevel level))return false;
        var post=station();
        if(post==null||!post.at(level,pos)||post.sector!=Profession.Sector.BUILDER
                ||selectedWorker!=null&&!post.hasWorker(selectedWorker))return false;
        if(via!=null)return Employment.validWorkerMenu(p,post,via,workerEpoch);
        return level.hasChunkAt(pos)&&level.getBlockEntity(pos) instanceof WorkBlockEntity be&&post.id.equals(be.identity())
            &&p.distanceToSqr(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)<64;
    }
    public void sync(ServerPlayer p){var d=BuilderData.get(p.level());boolean lib=lastLibrary!=d.library.size();lastLibrary=d.library.size();BuilderNetwork.send(p,this,lib);}
    @Override public void broadcastChanges(){if(player instanceof ServerPlayer p){if(!stillValid(p)){p.closeContainer();return;}if(p.tickCount%10==0)sync(p);}super.broadcastChanges();}
    @Override public void clicked(int slot,int button,ContainerInput type,Player p){if(stillValid(p)&&(slot<0||slot<slots.size()&&getSlot(slot).isActive()))super.clicked(slot,button,type,p);}
    @Override public boolean canDragTo(Slot slot){return slot.isActive()&&super.canDragTo(slot);}
    @Override public boolean canTakeItemForPickAll(ItemStack item,Slot slot){
        return slot.isActive()&&super.canTakeItemForPickAll(item,slot);
    }

    @Override public ItemStack quickMoveStack(Player p,int index){
        if(!stillValid(p)||page==SETTINGS||index<0||index>=slots.size())return ItemStack.EMPTY;
        var source=slots.get(index);
        if(!source.isActive()||!source.hasItem())return ItemStack.EMPTY;
        var stack=source.getItem();
        var copy=stack.copy();
        int playerStart=BuilderData.PLAN+2;
        boolean moved;
        if(index<playerStart)moved=moveItemStackTo(stack,playerStart,slots.size(),true);
        else if(page==PREPARATION){
            int target=stack.is(Items.INK_SAC)?BuilderData.INK:stack.is(BuilderModule.BLANK.get())?BuilderData.BLANK:
                confirmedPaper(stack)?BuilderData.PLAN:stack.is(Items.EMERALD)?BuilderData.EMERALDS:-1;
            moved=target>=0&&moveItemStackTo(stack,target,target+1,false);
        }else moved=moveItemStackTo(stack,0,BuilderData.STORAGE,false);
        if(!moved)return ItemStack.EMPTY;
        if(stack.isEmpty())source.set(ItemStack.EMPTY);
        else source.setChanged();
        source.onTake(p,stack);
        return copy;
    }
}
