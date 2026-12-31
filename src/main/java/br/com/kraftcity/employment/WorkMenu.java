package br.com.kraftcity.employment;

import br.com.kraftcity.compat.BlockInteraction;
import br.com.kraftcity.commerce.BakerWork;
import br.com.kraftcity.commerce.SpecialtyWork;
import br.com.kraftcity.aquarium.AquaristWork;
import br.com.kraftcity.aquarium.AquariumAnimals;
import br.com.kraftcity.aquarium.AquariumBuckets;
import br.com.kraftcity.aquarium.AquariumStock;
import br.com.kraftcity.aquarium.AquaticSpecies;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;

public final class WorkMenu extends AbstractContainerMenu {
    public static final int PAYMENT_LIMIT=15;
    public static final int FARM_WIDTH=306, FARM_HEIGHT=235, FARM_GRID_X=73, FARM_PLAYER_Y=157;
    public static final int FARM_AUX_Y=41, FARM_STOCK_Y=69;
    public static final int BAKER_WIDTH=306, BAKER_HEIGHT=217, BAKER_GRID_X=73;
    public static final int BAKER_STOCK_Y=94, BAKER_PLAYER_Y=139, BAKER_RECIPE_Y=40;
    public static final int BAKER_WHEAT_X=111, BAKER_BREAD_X=179;
    public static final int WORKSHOP_INPUT_X=94, WORKSHOP_INPUT_STEP=44;
    public static final int AQUARIUM_WIDTH=306, AQUARIUM_HEIGHT=258, AQUARIUM_PLAYER_Y=181;
    private static final int[] AQUARIUM_COLUMNS={0,-1,1,-2,2,-1,1,-2,2,0,-2,-1,0,1,2};
    private static final int BAKER_INPUT_INDEX=BakerWork.STORAGE;
    private static final int BAKER_RECOVERY_START=BAKER_INPUT_INDEX+2;
    public static int pastryInputX(int index){return 25+53*index;}
    public static final int PASTRY_OUTPUT_X=260;
    public static int farmAuxX(int slot){return 61+slot*84;}
    public int auxX(int slot){
        if(profession==Profession.WOLF_TRAINER)return FARM_WIDTH/2-8;
        if(profession==Profession.SHEPHERD||profession==Profession.BREEDER)return 100+slot*90;
        return profession==Profession.BUTCHER?35+slot*73:farmAuxX(slot);
    }
    public final boolean farmer, fieldLayout, bakerLayout, aquaristLayout, herdLayout;
    public static final int HERD_PAGE_BUTTON = 43;
    public enum HerdPage { WORKPLACE, ANIMALS, WORKER }
    private HerdPage herdPage = HerdPage.WORKPLACE;
    public boolean settingsPage, recoveryPage;
    private final int ownSlots;
    public final BlockPos pos;
    public final UUID stationId;
    public final boolean hiring;
    public final Profession.Sector sector;
    public final Profession profession;
    private final UUID viaWorker;
    private final long workerEpoch;
    public UUID viaWorker(){return viaWorker;}
    private final Player player;
    public final Container inventory;
    public WorkNetwork.Snapshot snapshot;
    private String status="";
    private int militaryPaymentLimit;
    private DataSlot bakerProgress, bakerInputLocked;
    private DataSlot aquaristLevel;
    private final DataSlot[] aquaticAnimals = new DataSlot[AquaristWork.MAX_ANIMALS];
    private final DataSlot[] breedingQueues = new DataSlot[AquaticSpecies.values().length];
    private long lastSync=Long.MIN_VALUE;
    public WorkMenu(int id,Inventory inv,FriendlyByteBuf b){
        this(id,inv,b.readBlockPos(),b.readUUID(),b.readBoolean(),b.readEnum(Profession.Sector.class),b.readInt(),b.readBoolean()?b.readUUID():null,null);
        if(b.readBoolean()&&bakerLayout)setBakerPage(1);
    }
    public WorkMenu(int id,Inventory inv,EmploymentData.Station s,boolean hiring,UUID worker){
        this(id,inv,s.pos,s.id,hiring,s.sector,s.profession==null?-1:s.profession.ordinal(),worker,s);
    }
    private WorkMenu(int id,Inventory inv,BlockPos pos,UUID identity,boolean hiring,Profession.Sector sector,int profession,UUID worker,Container container){
        super(WorkModule.MENU.get(),id);this.pos=pos;this.stationId=identity;this.hiring=hiring;this.sector=sector;
        this.profession=profession>=0&&profession<Profession.values().length?Profession.values()[profession]:null;
        this.viaWorker=worker;
        this.workerEpoch=container instanceof EmploymentData.Station station?Employment.epoch(station):0;
        this.player=inv.player;
        int size=sector==Profession.Sector.COMMERCIAL?EmploymentData.COMMERCIAL_SLOTS:EmploymentData.SLOTS;
        this.inventory=container==null?new SimpleContainer(size){
            @Override public void setItem(int slot,ItemStack stack){
                // A packet describes existing server stock, even if current rules
                // would limit a new stack to fewer items.
                int count=stack.getCount();
                super.setItem(slot,stack);
                if(getItem(slot).getCount()!=count)getItem(slot).setCount(count);
            }
        }:container;
        herdLayout = !hiring && br.com.kraftcity.industry.HerdQuotas.applies(this.profession);
        farmer=!hiring&&this.profession==Profession.FARMER;
        aquaristLayout=!hiring&&this.profession==Profession.AQUARIST;
        bakerLayout=!hiring&&this.profession!=null&&sector==Profession.Sector.COMMERCIAL;
        fieldLayout=farmer||!hiring&&(this.profession==Profession.BEEKEEPER||this.profession==Profession.LUMBERJACK||this.profession==Profession.COLLECTOR||br.com.kraftcity.industry.IndustrialRules.husbandry(this.profession));
        if(container instanceof EmploymentData.Station station){
            if(bakerLayout)BakerWork.recoverStorage(station);
            else {
                station.recoverIndustrialStorage();
                br.com.kraftcity.industry.IndustrialWork.normalizeHusbandryInputs(station);
            }
        }
        if(aquaristLayout) {
            if (container instanceof EmploymentData.Station station && player instanceof ServerPlayer server)
                AquariumStock.prepare(server.level(), station);
            addAquariumSlots();
        } else if(!hiring){
            int stockX=fieldLayout?FARM_GRID_X:bakerLayout?BAKER_GRID_X:94;
            int stockY=fieldLayout?FARM_STOCK_Y:bakerLayout?BAKER_STOCK_Y:26;
            for(int row=0;row<(bakerLayout?1:EmploymentData.COMMON/9);row++)for(int col=0;col<9;col++)
                addSlot(pageSlot(inventory,row*9+col,stockX+col*18,stockY+row*18));
            if(bakerLayout) {
                addCommercialRecipeSlots();
                bakerProgress = addDataSlot(stationData(station -> station.profession==Profession.BAKER
                        ? BakerWork.displayedProgress(station) : station.getItem(EmploymentData.BAKER_OUTPUT).isEmpty()
                        ? station.commerce.getIntOr("elapsed", 0) : BakerWork.RECIPE_TICKS));
                bakerInputLocked = addDataSlot(stationData(station -> station.commerce.getIntOr("elapsed", 0) > 0 ? 1 : 0));
            }
            if(fieldLayout){
                boolean husbandry=br.com.kraftcity.industry.IndustrialRules.husbandry(this.profession);
                int[] inputs=husbandry?br.com.kraftcity.industry.IndustrialWork.husbandrySlots(this.profession)
                    :new int[]{EmploymentData.TOOL,EmploymentData.INPUT_A,farmer?EmploymentData.EQUIPMENT:EmploymentData.INPUT_B};
                for(int i=0;i<(this.profession==Profession.COLLECTOR?0:(this.profession==Profession.LUMBERJACK||this.profession==Profession.SHEPHERD)?2:inputs.length);i++){
                    int inputIndex=i;
                    addSlot(new Slot(inventory,inputs[i],auxX(i),FARM_AUX_Y){
                        @Override public boolean isActive(){return herdLayout ? herdPage == HerdPage.WORKER : !settingsPage;}
                        @Override public boolean mayPickup(Player player) { return !herdLayout || isActive(); }
                        @Override public boolean mayPlace(ItemStack stack){
                            if (herdLayout && !isActive()) return false;
                            if(WorkMenu.this.profession==Profession.LUMBERJACK)return inputIndex==0?br.com.kraftcity.industry.LumberjackWork.cutTicks(stack)>0:br.com.kraftcity.industry.LumberjackWork.sapling(stack);
                            if(husbandry)return br.com.kraftcity.industry.IndustrialWork.husbandryInput(WorkMenu.this.profession,inputs[inputIndex],stack);
                            if(!farmer)return br.com.kraftcity.industry.ApiaryWork.validInput(inputIndex,stack);
                            return switch(inputIndex){
                                case 0->stack.is(net.minecraft.tags.ItemTags.HOES);
                                case 1->stack.is(Items.BONE_MEAL);
                                default->stack.is(Items.WATER_BUCKET);
                            };
                        }
                    });
                }
            }else if(!bakerLayout){
                for(int i=0;i<4;i++){
                    int stored=EmploymentData.TOOL+i;
                    if(this.profession==Profession.MINER||this.profession==Profession.FISHERMAN){
                        addSlot(new Slot(inventory,stored,WORKSHOP_INPUT_X+i*WORKSHOP_INPUT_STEP,101){
                            @Override public boolean isActive(){return !settingsPage;}
                            @Override public boolean mayPlace(ItemStack stack){
                                return br.com.kraftcity.industry.WorkshopMaterials.accepts(WorkMenu.this.profession,stored,stack);
                            }
                        });
                    }else addSlot(pageSlot(inventory,stored,94+i*36,101));
                }
            }
        }
        if(!fieldLayout&&!bakerLayout&&!aquaristLayout)addSlot(new Slot(inventory,EmploymentData.PAYMENT,hiring?187:274,hiring?158:101){
            @Override public boolean isActive(){return !hiring&&!settingsPage;}
            @Override public boolean mayPickup(Player player){return !hiring;}
            @Override public boolean mayPlace(ItemStack stack){
                return !hiring&&stack.is(Items.EMERALD)&&getItem().getCount()<getMaxStackSize();
            }
            @Override public int getMaxStackSize(){if(hiring&&sector==Profession.Sector.MILITARY)return militaryPaymentLimit;
                return hiring&&sector==Profession.Sector.INDUSTRIAL?PAYMENT_LIMIT:super.getMaxStackSize();}
        });
        ownSlots=slots.size();
        int playerX=fieldLayout||aquaristLayout?FARM_GRID_X:bakerLayout?BAKER_GRID_X:94;
        int playerY=aquaristLayout?AQUARIUM_PLAYER_Y:fieldLayout?FARM_PLAYER_Y:bakerLayout?BAKER_PLAYER_Y:198+(!hiring&&sector==Profession.Sector.COMMERCIAL?16:0);
        for(int row=0;row<3;row++)for(int col=0;col<9;col++)
            addSlot(pageSlot(inv,9+row*9+col,playerX+col*18,playerY+row*18));
        for(int col=0;col<9;col++)addSlot(pageSlot(inv,col,playerX+col*18,playerY+58));
    }

    private void addAquariumSlots() {
        aquaristLevel = addDataSlot(stationData(station -> station.worker == null ? 0
                : br.com.kraftcity.industry.IndustrialRules.level(((ServerPlayer)player).level(), station)));
        for (int slot = 0; slot < AquaristWork.MAX_ANIMALS; slot++) {
            final int index = slot;
            aquaticAnimals[slot] = addDataSlot(stationData(station -> AquariumAnimals.display(((ServerPlayer) player).level(), station, index)));
            int row = slot < 5 ? 0 : slot < 10 ? 1 : 2;
            addSlot(new Slot(inventory, index, AQUARIUM_WIDTH / 2 - 8 + 18 * AQUARIUM_COLUMNS[slot], 63 + 18 * row) {
                @Override public boolean isActive() { return !settingsPage && (index < aquaristCapacity() || hasItem()); }
                @Override public boolean mayPlace(ItemStack stack) {
                    return isActive() && index < aquaristCapacity() && !aquariumLinked(index)
                            && aquariumAccepts(stack);
                }
                @Override public boolean mayPickup(Player player) { return isActive() && !aquariumLinked(index); }
                @Override public int getMaxStackSize() { return 1; }
            });
        }
        addSlot(new Slot(inventory, AquaristWork.KELP, 145, 43) {
            @Override public boolean isActive() { return !settingsPage; }
            @Override public boolean mayPlace(ItemStack stack) { return isActive() && AquaristWork.feedItem(stack); }
        });
        for (var species : AquaticSpecies.values()) {
            breedingQueues[species.ordinal()] = addDataSlot(stationData(station ->
                    AquaristWork.canQueue(((ServerPlayer) player).level(), station, species)
                            ? AquaristWork.pending(station, species) + 1 : 0));
        }
    }

    public int aquaristCapacity() { return AquaristWork.capacity(aquaristLevel.get()); }
    public int aquaristAnimal(int index) { return aquaticAnimals[index].get(); }
    public int aquaristQueue(AquaticSpecies species) { return breedingQueues[species.ordinal()].get() - 1; }

    /** Queue widgets depend on the synchronized slot state, even when only data slots change. */
    @Override public void setData(int index, int value) {
        super.setData(index, value);
        if (aquaristLayout && player.level().isClientSide())
            br.com.kraftcity.core.ClientCallbacks.run(() -> br.com.kraftcity.employment.client.WorkScreen.refreshAquarium(this));
    }
    private void addCommercialRecipeSlots() {
        boolean baker=profession==Profession.BAKER;
        boolean pastry=profession==Profession.CONFECTIONER;
        int inputs=baker?1:SpecialtyWork.countInputs(profession);
        for(int i=0;i<inputs;i++) {
            final int ingredient=i;
            int slot=baker?EmploymentData.BAKER_INPUT:EmploymentData.SPECIALTY_INPUT+i;
            int x=pastry?pastryInputX(i):BAKER_WHEAT_X;
            addSlot(new Slot(inventory,slot,x,BAKER_RECIPE_Y) {
                @Override public boolean isActive() { return !settingsPage && !recoveryPage; }
                @Override public boolean mayPlace(ItemStack stack) {
                    return isActive() && bakerInputLocked.get()==0 && (baker ? stack.is(Items.WHEAT)
                            : pastry && SpecialtyWork.acceptsInput(profession,ingredient,stack,null));
                }
                @Override public int getMaxStackSize() { return baker?BakerWork.WHEAT_PER_LOAF:1; }
                @Override public boolean mayPickup(Player player) { return isActive() && bakerInputLocked.get()==0; }
            });
        }
        addSlot(new Slot(inventory,EmploymentData.BAKER_OUTPUT,pastry?PASTRY_OUTPUT_X:BAKER_BREAD_X,BAKER_RECIPE_Y) {
            @Override public boolean isActive() { return !settingsPage && !recoveryPage; }
            @Override public boolean mayPlace(ItemStack stack) { return false; }
            @Override public boolean mayPickup(Player player) { return isActive(); }
        });
        for (int slot = BakerWork.STORAGE; slot < EmploymentData.SLOTS; slot++) {
            int offset = slot - BakerWork.STORAGE;
            addSlot(new Slot(inventory, slot, BAKER_GRID_X + offset % 9 * 18, 42 + offset / 9 * 18) {
                @Override public boolean isActive() { return recoveryPage; }
                @Override public boolean mayPlace(ItemStack stack) { return false; }
                @Override public boolean mayPickup(Player player) { return recoveryPage; }
            });
        }
    }

    private DataSlot stationData(java.util.function.ToIntFunction<EmploymentData.Station> read) {
        if (!(inventory instanceof EmploymentData.Station station)) return DataSlot.standalone();
        return new DataSlot() {
            @Override public int get() { return read.applyAsInt(station); }
            @Override public void set(int value) { }
        };
    }

    public int bakerProgress() { return bakerProgress.get(); }

    public boolean hasBakeryOverflow() {
        if (!bakerLayout) return false;
        for (int slot = BakerWork.STORAGE; slot < EmploymentData.SLOTS; slot++) {
            if (!inventory.getItem(slot).isEmpty()) return true;
        }
        return false;
    }

    public void setBakerPage(int page) {
        settingsPage = page == 1;
        recoveryPage = page == 2;
    }

    public HerdPage herdPage() { return herdPage; }

    public boolean setHerdPage(HerdPage page) {
        if (!herdLayout || !getCarried().isEmpty()) return false;
        herdPage = page;
        return true;
    }

    @Override public boolean clickMenuButton(Player player, int id) {
        if (herdLayout) {
            int page = id - HERD_PAGE_BUTTON;
            var pages = HerdPage.values();
            return page >= 0 && page < pages.length && stillValid(player) && setHerdPage(pages[page]);
        }
        if (!bakerLayout || id < 40 || id > 42 || !stillValid(player) || !getCarried().isEmpty()) return false;
        setBakerPage(id-40);
        return true;
    }

    private Slot pageSlot(Container container,int index,int x,int y){
        return new Slot(container,index,x,y){
            @Override public boolean isActive(){
                if (herdLayout) return herdPage != HerdPage.ANIMALS
                        && (container != inventory || herdPage == HerdPage.WORKPLACE);
                return !settingsPage&&(!bakerLayout||!recoveryPage||container!=inventory);
            }
            @Override public boolean mayPlace(ItemStack stack){return !(bakerLayout||herdLayout)||isActive();}
            @Override public boolean mayPickup(Player player){return !(bakerLayout||herdLayout)||isActive();}
        };
    }
    public EmploymentData.Station station(){return player.level() instanceof ServerLevel l?EmploymentData.get(l).station(stationId):null;}
    @Override public boolean stillValid(Player p){
        if(p.level().isClientSide())return true;
        if(p!=player||!(p.level() instanceof ServerLevel l))return false;
        var s=station();
        if(s==null||hiring&&!s.canHire()||!s.at(l,pos)||s!=inventory||s.profession!=profession)return false;
        if(viaWorker!=null)return Employment.validWorkerMenu(p,s,viaWorker,workerEpoch);
        if(!l.hasChunkAt(pos)||!(l.getBlockEntity(pos) instanceof WorkBlockEntity be)||!stationId.equals(be.identity()))return false;
        return p.distanceToSqr(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)<64;
    }
    public void setMilitaryPaymentLimit(int limit){
        if(hiring&&sector==Profession.Sector.MILITARY)militaryPaymentLimit=Math.max(0,limit);
    }
    public void selectMilitaryCandidate(ServerPlayer p,UUID worker){
        if(!hiring||sector!=Profession.Sector.MILITARY||!stillValid(p))return;
        boolean eligible=Employment.candidates(p.level()).stream().anyMatch(v->v.getUUID().equals(worker));
        int price=eligible?Employment.cost(p.level(),Profession.SOLDIER,worker):0;
        setMilitaryPaymentLimit(price);
        var station=station();
        var payment=station.getItem(EmploymentData.PAYMENT);
        int excess=payment.getCount()-price;
        if(eligible&&payment.is(Items.EMERALD)&&excess>0&&roomFor(p.getInventory(),payment,excess)){
            var refund=station.removeItem(EmploymentData.PAYMENT,excess);
            p.getInventory().add(refund);
            if(!refund.isEmpty()){
                var retained=station.getItem(EmploymentData.PAYMENT);
                if(retained.isEmpty())station.setItem(EmploymentData.PAYMENT,refund);
                else retained.grow(refund.getCount());
            }
            station.setChanged();
        }
    }
    public void openPayment(ServerPlayer player,UUID worker,int selected){
        if(!hiring||!stillValid(player))return;
        var station=station();
        var role = station.sector == Profession.Sector.MILITARY
                ? br.com.kraftcity.military.MilitaryRole.fromSelection(selected) : null;
        Profession job;
        if (station.sector == Profession.Sector.MILITARY) {
            if (role == null) return;
            job = Profession.SOLDIER;
        } else {
            if (selected < 0 || selected >= Profession.values().length) return;
            job = Profession.values()[selected];
            if (job.sector != station.sector) return;
        }
        int price = role == null ? Employment.cost(player.level(), job, worker) : Employment.militaryCost(player.level(), role, worker);
        if (price != 0) {
            if (role == null) LevelPaymentMenu.open(player, station, worker, job, 0);
            else LevelPaymentMenu.openMilitary(player, station, worker, role);
            return;
        }
        if (!getCarried().isEmpty() || !player.isAlive() || !player.mayBuild() || player.isSpectator()
                || !player.level().mayInteract(player,pos)) return;
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos),
                net.minecraft.core.Direction.UP,pos,false);
        if (!BlockInteraction.canUseBlock(player,net.minecraft.world.InteractionHand.MAIN_HAND,pos,hit)
                || player.containerMenu != this || !stillValid(player)) return;
        var result = role == null ? Employment.hire(player,station,worker,job) : Employment.hireMilitary(player,station,worker,role);
        if (result.equals("ok")) {
            player.closeContainer();
            WorkBlock.open(player,station);
        } else {
            status = result.equals("mount_access") ? "Local da montaria inacessível." : "Morador ou posto indisponível.";
            sync(player);
        }
    }

    public void hire(ServerPlayer p,UUID worker,int selected){
        if(!hiring||!stillValid(p)||selected<0||selected>=Profession.values().length)return;
        var job=Profession.values()[selected];
        var station=station();
        var payment=station.getItem(EmploymentData.PAYMENT);
        int price=Employment.cost(p.level(),job,worker);
        if((job==Profession.FARMER||job==Profession.BEEKEEPER||job==Profession.LUMBERJACK||job==Profession.COLLECTOR||job==Profession.SOLDIER)&&price>=0&&payment.is(Items.EMERALD)&&payment.getCount()>price
            &&!roomFor(p.getInventory(),payment,payment.getCount()-price)){
            status="Libere espaço para receber o troco.";
            sync(p);
            return;
        }
        String result=Employment.hire(p,station,worker,job);
        if(result.equals("ok")&&(job==Profession.FARMER||job==Profession.BEEKEEPER||job==Profession.LUMBERJACK||job==Profession.COLLECTOR||job==Profession.SOLDIER))returnBalance(p,station);
        status=switch(result){case "ok"->"Contratação concluída.";case "pending"->"Preço comercial pendente.";
            case "payment"->"Esmeraldas insuficientes.";case "ineligible"->"Morador indisponível.";default->"Seleção inválida.";};
        if(result.equals("ok")){var s=station();if(s.sector!=Profession.Sector.BUILDER)p.closeContainer();WorkBlock.open(p,s);}else sync(p);
    }
    private static boolean roomFor(Inventory inventory,ItemStack stack,int count){
        for(int index=0;index<36;index++){
            var existing=inventory.getItem(index);
            if(existing.isEmpty())count-=stack.getMaxStackSize();
            else if(ItemStack.isSameItemSameComponents(existing,stack))
                count-=Math.max(0,stack.getMaxStackSize()-existing.getCount());
            if(count<=0)return true;
        }
        return false;
    }
    private static void returnBalance(ServerPlayer player,EmploymentData.Station station){
        var balance=station.getItem(EmploymentData.PAYMENT).copy();
        if(!balance.is(Items.EMERALD)||!roomFor(player.getInventory(),balance,balance.getCount()))return;
        player.getInventory().add(balance);
        station.setItem(EmploymentData.PAYMENT,balance);
    }
    public void recoverBalance(ServerPlayer p){
        if(!fieldLayout||!stillValid(p)||!p.mayBuild()||p.isSpectator()||!p.level().mayInteract(p,pos))return;
        var station=station();
        var hit=new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos),net.minecraft.core.Direction.UP,pos,false);
        boolean canInteract = BlockInteraction.canUseBlock(p,InteractionHand.MAIN_HAND,pos,hit);
        if(!canInteract||!stillValid(p))return;
        returnBalance(p,station);
        sync(p);
    }

    public void sync(ServerPlayer p){WorkNetwork.send(p,this,status);}
    public void openHiring(ServerPlayer p){if(stillValid(p)&&station().canHire()){var s=station();p.closeContainer();WorkBlock.open(p,s,null,true);}}
    @Override public void broadcastChanges(){
        if(player instanceof ServerPlayer p){var s=station();if(!stillValid(p)||s==null||(hiring&&!s.canHire())||(!hiring&&s.profession==null)){p.closeContainer();return;}
            long now=p.level().getGameTime();if(lastSync==Long.MIN_VALUE||now-lastSync>=10){lastSync=now;if(farmer)br.com.kraftcity.industry.IndustrialWork.restoreFarmerInput(s);sync(p);}}
        super.broadcastChanges();
    }
    @Override public void clicked(int slot,int button,ClickType type,Player p){if(!stillValid(p))return;
        if((bakerLayout||aquaristLayout||herdLayout) && slot >= 0 && slot < slots.size() && !slots.get(slot).isActive()) return;
        if (aquaristLayout && !settingsPage && p instanceof ServerPlayer server) {
            if (slot >= 0 && slot < AquaristWork.MAX_ANIMALS && aquariumLinked(slot)) {
                if (type == ClickType.QUICK_MOVE) quickMoveStack(p, slot);
                else if (type == ClickType.PICKUP && (button == 0 || button == 1)) exchangeAnimal(server, slot, -1);
                else if (type == ClickType.SWAP && (button >= 0 && button < 9 || button == 40))
                    exchangeAnimal(server, slot, button);
                return;
            }
            super.clicked(slot,button,type,p);
            if (canEditAquarium(server)) AquariumStock.stock(server.level(), station());
            return;
        }
        super.clicked(slot,button,type,p);
    }

    private boolean aquariumLinked(int slot) {
        var post = station();
        return post != null ? AquariumStock.linked(post, slot) : AquariumBuckets.isBound(getSlot(slot).getItem());
    }

    private boolean canEditAquarium(ServerPlayer player) {
        return player.mayBuild() && !player.isSpectator() && player.level().mayInteract(player, pos);
    }

    private boolean aquariumAccepts(ItemStack stack) {
        if (!(player instanceof ServerPlayer server)) return AquariumBuckets.supports(stack);
        if (AquariumBuckets.canInsert(server.level(),stack)) return true;
        if (!stack.isEmpty() && stack.getItem() instanceof net.minecraft.world.item.BucketItem)
            server.sendSystemMessage(net.minecraft.network.chat.Component.literal("Esse balde de animal ainda não é compatível."),true);
        return false;
    }

    private void exchangeAnimal(ServerPlayer player, int slot, int hotbar) {
        if (!canEditAquarium(player)) return;
        var playerInventory = player.getInventory();
        var replacement = hotbar < 0 ? getCarried() : playerInventory.getItem(hotbar);
        if (!replacement.isEmpty() && (slot >= aquaristCapacity() || replacement.getCount() != 1
                || !aquariumAccepts(replacement))) return;
        var post = station();
        if (AquariumStock.collect(player.level(), post, slot, bucket -> {
            if (hotbar < 0) setCarried(bucket);
            else playerInventory.setItem(hotbar, bucket);
            return true;
        })) {
            if (!replacement.isEmpty()) {
                post.setItem(slot, replacement);
                AquariumStock.stock(player.level(), post);
            }
        }
    }
    @Override public ItemStack quickMoveStack(Player p,int index){
        if(!stillValid(p)||index<0||index>=slots.size())return ItemStack.EMPTY;
        if (aquaristLayout && index < AquaristWork.MAX_ANIMALS && aquariumLinked(index)) {
            if (settingsPage || !(p instanceof ServerPlayer server) || !canEditAquarium(server)) return ItemStack.EMPTY;
            var inventory = server.getInventory();
            int destination = inventory.getFreeSlot();
            if (destination < 0) return ItemStack.EMPTY;
            var before = getSlot(index).getItem().copy();
            return AquariumStock.collect(server.level(), station(), index, bucket -> {
                if (!inventory.getItem(destination).isEmpty()) return false;
                inventory.setItem(destination, bucket);
                return true;
            }) ? before : ItemStack.EMPTY;
        }
        Slot slot=slots.get(index);if(!slot.hasItem()||(bakerLayout||aquaristLayout||herdLayout)&&(!slot.isActive()||!slot.mayPickup(p)))return ItemStack.EMPTY;
        ItemStack item=slot.getItem(),before=item.copy();int own=ownSlots;
        if(index<own){if(!moveItemStackTo(item,own,slots.size(),true))return ItemStack.EMPTY;}
        else if(bakerLayout){
            if(settingsPage||recoveryPage)return ItemStack.EMPTY;
            if(profession==Profession.BAKER&&item.is(Items.WHEAT)) slots.get(BAKER_INPUT_INDEX).safeInsert(item);
            if(!item.isEmpty()) moveItemStackTo(item,0,BakerWork.STORAGE,false);
            if(item.getCount()==before.getCount())return ItemStack.EMPTY;
        }
        else if(aquaristLayout){
            if(settingsPage)return ItemStack.EMPTY;
            if(AquaristWork.feedItem(item))slots.get(AquaristWork.KELP).safeInsert(item);
            else if(aquariumAccepts(item))moveItemStackTo(item,0,aquaristCapacity(),false);
            if(item.getCount()==before.getCount())return ItemStack.EMPTY;
        }
        else if (herdLayout) {
            boolean moved = herdPage == HerdPage.WORKER
                    ? moveItemStackTo(item, EmploymentData.COMMON, own, false)
                    : moveItemStackTo(item, 0, EmploymentData.COMMON, false);
            if (!moved) return ItemStack.EMPTY;
        }
        else if(!fieldLayout&&item.is(Items.EMERALD)){
            slots.get(own-1).safeInsert(item);
            if(item.getCount()==before.getCount())return ItemStack.EMPTY;
        }
        else if(!hiring){
            boolean workshop=profession==Profession.MINER||profession==Profession.FISHERMAN;
            if(workshop||fieldLayout&&br.com.kraftcity.industry.IndustrialRules.husbandry(profession)){
                boolean moved=moveItemStackTo(item,EmploymentData.COMMON,workshop?own-1:own,false);
                if(!item.isEmpty())moved=moveItemStackTo(item,0,EmploymentData.COMMON,false)||moved;
                if(!moved)return ItemStack.EMPTY;
            }else if(!moveItemStackTo(item,0,fieldLayout?own:own-1,false))return ItemStack.EMPTY;
        }
        else return ItemStack.EMPTY;
        if(item.isEmpty())slot.set(ItemStack.EMPTY);else slot.setChanged();slot.onTake(p,item);return before;
    }
}
