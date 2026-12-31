package br.com.kraftcity.employment;

import br.com.kraftcity.compat.BlockInteraction;
import br.com.kraftcity.military.MilitaryRole;
import br.com.kraftcity.workforce.WorkforceData;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class LevelPaymentMenu extends AbstractContainerMenu {
    public static final int COST = 10;
    public final Profession profession;
    private final MilitaryRole militaryRole;

    public String professionLabel() { return militaryRole == null ? profession.label : militaryRole.label; }
    private final net.minecraft.world.inventory.DataSlot current = net.minecraft.world.inventory.DataSlot.standalone();
    private final net.minecraft.world.inventory.DataSlot amount = net.minecraft.world.inventory.DataSlot.standalone();
    private final net.minecraft.world.inventory.ContainerData blocks = new net.minecraft.world.inventory.SimpleContainerData(3);

    public int current() { return current.get(); }
    public int price() { return amount.get(); }
    public final String resident;
    private final UUID stationId;
    private final UUID worker;
    private final UUID viaWorker;
    private final long epoch;
    private final Player viewer;
    private final SimpleContainer funds;
    private boolean resolved;

    public LevelPaymentMenu(int id, Inventory inventory, FriendlyByteBuf data) {
        this(id, inventory, data.readUUID(), data.readUUID(), data.readEnum(Profession.class),
                data.readVarInt(), data.readLong(), data.readUtf(256),null,
                data.isReadable() && data.readBoolean() ? data.readEnum(MilitaryRole.class) : null);
    }

    LevelPaymentMenu(int id, Inventory inventory, UUID stationId, UUID worker, Profession profession,
                             int current, long epoch, String resident, UUID viaWorker) {
        this(id, inventory, stationId, worker, profession, current, epoch, resident, viaWorker, null);
    }

    private LevelPaymentMenu(int id, Inventory inventory, UUID stationId, UUID worker, Profession profession,
                             int current, long epoch, String resident, UUID viaWorker, MilitaryRole militaryRole) {
        super(WorkModule.LEVEL_PAYMENT.get(), id);
        this.stationId=stationId;
        this.worker=worker;
        this.viaWorker=viaWorker;
        this.profession=profession;
        this.militaryRole=militaryRole;
        viewer=inventory.player;
        this.current.set(current);
        addDataSlot(this.current);
        amount.set(current==0&&viewer instanceof ServerPlayer?hiringCost():COST);
        addDataSlot(amount);
        if(current>0)addDataSlots(blocks);
        this.epoch=epoch;
        this.resident=resident;
        funds=new SimpleContainer(1);
        addSlot(new Slot(funds,0,80,54){
            @Override public boolean mayPlace(ItemStack stack){
                return !resolved&&current()<5&&stack.is(Items.EMERALD);
            }
            @Override public int getMaxStackSize(){return Math.max(0,price());}
        });
        for(int row=0;row<3;row++)for(int col=0;col<9;col++)
            addSlot(new Slot(inventory,9+row*9+col,8+col*18,115+row*18));
        for(int col=0;col<9;col++)addSlot(new Slot(inventory,col,8+col*18,173));
    }

    private int hiringCost() {
        var level = ((ServerPlayer) viewer).level();
        return militaryRole == null ? Employment.cost(level, profession, worker) : Employment.militaryCost(level, militaryRole, worker);
    }

    public int completeSlots(){
        var stack=funds.getItem(0);
        return stack.is(Items.EMERALD)&&stack.getCount()==price()?1:0;
    }

    public int deposited(){return funds.getItem(0).getCount();}

    public boolean builderLevel(){return profession==Profession.BUILDER&&current()>0;}

    public int experience(){return ((blocks.get(1)&65535)<<16)|(blocks.get(0)&65535);}
    public int builtBlocks(){return experience();}
    public int experienceFraction(){return blocks.get(2);}

    public boolean canConfirm(){
        return !resolved&&current()<5&&completeSlots()>0;
    }

    public int targetLevel(){
        return Math.min(5,current()+1);
    }

    @Override public void broadcastChanges(){
        if(current()>0&&viewer instanceof ServerPlayer player){
            var progress = militaryRole == null ? WorkforceData.get(player.level()).progress(worker,profession.id())
                    : WorkforceData.get(player.level()).progress(worker,militaryRole.historyKey());
            int xp=(int)Math.min(Integer.MAX_VALUE,progress.xp());
            blocks.set(0,(short)xp);
            blocks.set(1,(short)(xp>>>16));
            blocks.set(2,progress.fraction());
        }
        super.broadcastChanges();
    }

    @Override public ItemStack quickMoveStack(Player player,int index){
        if(index<0||index>=slots.size()||resolved)return ItemStack.EMPTY;
        var slot=slots.get(index);
        var stack=slot.getItem();
        if(stack.isEmpty())return ItemStack.EMPTY;
        var original=stack.copy();
        if(index==0){
            if(!moveItemStackTo(stack,1,slots.size(),true))return ItemStack.EMPTY;
        }else{
            slots.get(0).safeInsert(stack);
            if(stack.getCount()==original.getCount())return ItemStack.EMPTY;
        }
        if(stack.isEmpty())slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return original;
    }

    private EmploymentData.Station station(Player player){
        return player instanceof ServerPlayer p?EmploymentData.get(p.level()).station(stationId):null;
    }

    @Override public boolean stillValid(Player player){
        if(player.level().isClientSide())return true;
        return player instanceof ServerPlayer p&&valid(p,station(p));
    }

    private boolean valid(ServerPlayer p,EmploymentData.Station post){
        var level=p.level();
        if(post==null||!post.at(level,post.pos)
                ||!p.mayBuild()||p.isSpectator()||!p.isAlive()||!level.mayInteract(p,post.pos)
                ||Employment.epoch(post)!=epoch)return false;
        // An authenticated villager menu can outlive the workstation's loaded chunk.
        // If the block is loaded, its identity must still match the saved binding.
        if(level.getChunkSource().getChunkNow(post.pos.getX()>>4,post.pos.getZ()>>4)!=null){
            if(!(level.getBlockEntity(post.pos) instanceof WorkBlockEntity block)||!post.id.equals(block.identity()))return false;
        }else if(current()==0||viaWorker==null)return false;
        boolean atPost=p.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(post.pos))<64;
        var entity=level.getEntity(worker);
        if(current()==0)return atPost&&post.canHire()&&profession.sector==post.sector
                &&(post.profession==null||post.profession==profession)&&price()>0&&hiringCost()==price()
                &&entity instanceof net.minecraft.world.entity.npc.villager.Villager villager&&Employment.eligible(level,villager);
        var source=viaWorker==null?null:level.getEntity(viaWorker);
        boolean access=viaWorker!=null?source!=null&&p.distanceToSqr(source)<64&&Employment.validWorkerMenu(p,post,viaWorker,epoch)
                :(atPost||entity!=null&&p.distanceToSqr(entity)<64)&&Employment.valid(level,worker);
        return post.hasWorker(worker)&&profession==post.profession&&access&&current()<5&&level(post,p,worker)==current();
    }

    static int level(EmploymentData.Station post,ServerPlayer player){
        return level(post,player,post.worker);
    }

    static int level(EmploymentData.Station post,ServerPlayer player,UUID worker){
        if(post.profession==Profession.BUILDER)
            return Math.max(1,WorkforceData.get(player.level()).progress(worker,Profession.BUILDER.id()).level());
        return post.profession==Profession.SOLDIER?br.com.kraftcity.military.Military.level(player.level(),post.worker)
                :br.com.kraftcity.industry.IndustrialRules.level(player.level(),post);
    }

    @Override public boolean clickMenuButton(Player player,int action){
        if(!(player instanceof ServerPlayer p)||resolved||p.containerMenu!=this)return false;
        var post=station(p);
        if(action==1){
            boolean returnToPost=current()>0&&valid(p,post);
            if (!returnToPost || profession != Profession.BUILDER) p.closeContainer();
            if(returnToPost)openPost(p,post);
            return true;
        }
        if(action!=0)return false;
        if(!valid(p,post)){
            if(current()>0)showUnavailable(p);
            p.closeContainer();return false;
        }
        if(completeSlots()==0){
            feedback(p,"Insira "+price()+" esmeraldas para confirmar.");
            return false;
        }
        var hit=new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(post.pos),
                net.minecraft.core.Direction.UP,post.pos,false);
        boolean canInteract = BlockInteraction.canUseBlock(p,net.minecraft.world.InteractionHand.MAIN_HAND,post.pos,hit);
        if(!canInteract
                ||p.containerMenu!=this||!canConfirm()||!valid(p,station(p))){
            feedback(p,"O pagamento não está disponível para este posto.");
            p.closeContainer();
            return false;
        }
        int previous=current();
        if(previous==0){
            String result=Employment.hire(p,post,worker,profession,true,militaryRole);
            if(!result.equals("ok")){
                if(result.equals("mount_access"))feedback(p,"O Cavaleiro precisa de um local firme e livre para a montaria perto do posto.");
                p.closeContainer();
                return false;
            }
        }else{
            var data=WorkforceData.get(p.level());
            data.setLevel(worker,militaryRole == null ? profession.id() : militaryRole.historyKey(),previous+1);
            if(profession==Profession.SOLDIER&&p.level().getEntity(worker) instanceof net.minecraft.world.entity.LivingEntity living)
                br.com.kraftcity.military.Military.stats(p.level(),living);
        }
        funds.setItem(0,ItemStack.EMPTY);
        if(previous>0&&previous<4){
            current.set(previous+1);
            broadcastChanges();
            return true;
        }
        resolved=true;
        if (profession != Profession.BUILDER) p.closeContainer();
        if(previous>0)openPost(p,post);else WorkBlock.open(p,post);
        return true;
    }

    private void openPost(ServerPlayer player,EmploymentData.Station post){
        if(profession==Profession.BUILDER)
            br.com.kraftcity.builder.BuilderMenu.open(player,post,viaWorker,worker,false);
        else WorkBlock.open(player,post,viaWorker,false,profession.sector==Profession.Sector.COMMERCIAL);
    }

    @Override public void removed(Player player){
        if(player instanceof ServerPlayer serverPlayer){
            var remainder=getCarried();
            setCarried(ItemStack.EMPTY);
            refund(serverPlayer,remainder);
            for(int i=0;i<funds.getContainerSize();i++)refund(serverPlayer,funds.removeItemNoUpdate(i));
        }
        super.removed(player);
    }

    private static void refund(ServerPlayer player,ItemStack stack){
        if(stack.isEmpty())return;
        if(player.isAlive())player.getInventory().add(stack);
        if(!stack.isEmpty()){
            var item=player.drop(stack,false);
            if(item!=null)item.setTarget(player.getUUID());
        }
    }

    static void open(ServerPlayer player,EmploymentData.Station post,UUID worker,Profession profession,int current){
        open(player,post,worker,profession,current,null);
    }

    static void open(ServerPlayer player,EmploymentData.Station post,UUID worker,Profession profession,int current,UUID viaWorker){
        open(player, post, worker, profession, current, viaWorker,
                profession == Profession.SOLDIER && post != null ? MilitaryRole.of(post) : null);
    }

    static void openMilitary(ServerPlayer player, EmploymentData.Station post, UUID worker, MilitaryRole role) {
        open(player, post, worker, Profession.SOLDIER, 0, null, role);
    }

    private static void open(ServerPlayer player, EmploymentData.Station post, UUID worker, Profession profession,
                             int current, UUID viaWorker, MilitaryRole role) {
        if(post==null||profession==null||worker==null)return;
        if(current>=5){
            feedback(player,"O trabalhador já está no nível máximo.");
            return;
        }
        var name=br.com.residenciasaldeoes.data.ResidenceData.get(player.level()).residentName(worker);
        if(name.length()>128)name=name.substring(0,128);
        String label=name;
        long epoch=Employment.epoch(post);
        var probe=new LevelPaymentMenu(-1,player.getInventory(),post.id,worker,profession,current,epoch,label,viaWorker,role);
        if(!probe.valid(player,post)){
            if(current>0)probe.showUnavailable(player);
            return;
        }
        if (profession == Profession.BUILDER && player.containerMenu != player.inventoryMenu)
            player.doCloseContainer();
        player.openMenu(new SimpleMenuProvider((id,inventory,p)->
                new LevelPaymentMenu(id,inventory,post.id,worker,profession,current,epoch,label,viaWorker,role),Component.literal(
                current==0?"Confirmar Contratação":"Aumentar Nível")),buffer->{
            buffer.writeUUID(post.id);buffer.writeUUID(worker);buffer.writeEnum(profession);
            buffer.writeVarInt(current);buffer.writeLong(epoch);buffer.writeUtf(label,256);
            buffer.writeBoolean(role != null);
            if(role != null)buffer.writeEnum(role);
        });
    }

    private void showUnavailable(ServerPlayer player){
        feedback(player,"O nível ou o vínculo profissional mudou, ou o posto está inacessível.");
    }

    static void feedback(ServerPlayer player,String text){player.sendSystemMessage(Component.literal(text),true);}
}
