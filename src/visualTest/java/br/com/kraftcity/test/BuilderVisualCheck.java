package br.com.kraftcity.test;

import net.minecraft.core.registries.BuiltInRegistries;

import br.com.kraftcity.builder.*;
import br.com.kraftcity.builder.client.*;
import br.com.kraftcity.employment.*;
import br.com.kraftcity.employment.client.WorkScreen;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.*;
import java.io.File;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.phys.*;

/** Actual client packets, native capture, shared containers and four physical workers; reopened in a new JVM. */
@net.neoforged.fml.common.EventBusSubscriber(modid="residenciasaldeoes",value=net.neoforged.api.distmarker.Dist.CLIENT)
public final class BuilderVisualCheck {
    private static final BlockPos SOURCE=new BlockPos(218,-57,120),BASE=new BlockPos(236,-57,108),DEST=new BlockPos(240,-57,120);
    private static final BlockPos RECIPE_TABLE=BASE.south(1).west();
    private static final BlockPos PAST_SITE=new BlockPos(291,-57,130);
    private static final List<Item> RECIPE_CENTERS=List.of(br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.CYAN).asItem(),Items.CHEST,Items.CRAFTING_TABLE,
        Items.WOODEN_SWORD,Items.WARPED_SIGN);
    private static final List<String> MAIN_RECIPES=List.of("ancora_residencial","industrial","commercial","military","builder");
    private static volatile UUID resident,schema,job,completedHistory,cancelledHistory;
    private static volatile boolean previewGroundChanged;
    private static volatile boolean activationBlocked;
    private static final Map<BlockPos,net.minecraft.world.level.block.state.BlockState> PREVIEW_GROUND=new LinkedHashMap<>();
    private static volatile boolean reserveStocked;
    private static volatile boolean replacementGroundReady;
    private static volatile boolean missingObserved;
    private static int chestNotices, missingAt=-1;
    private static volatile boolean captured,partial,setupReady,setupInFlight;
    private static boolean cooperativeObserved;
    private static volatile RuntimeException setupFailure;
    private static boolean setupStarted;
    private static final Map<UUID,BlockPos> ACTIVE_STANDS=new HashMap<>();
    private static boolean finished,flightCaptured;private static int flightSeen=-1;private static int phase,age,total;private static int paperSlot, hireScreenWait;
    private static final Map<UUID,Vec3> CAPTURE_ACTORS=new LinkedHashMap<>();
    private static volatile UUID aimCow;
    private static int engineerWindowWidth, engineerWindowHeight, engineerScale;
    private static int paymentStage;
    private static int expectedPaperUses=1;
    private static boolean capturedPaperUses;
    private static int hirePaymentWait;
    private static boolean recipeSceneStarted,capturedRecipeBook;
    private static String recipeBookState="waiting for the crafting screen";
    private static volatile String serverRecipeState="waiting for the server inventory";
    private static volatile boolean recipeFixtureClosed;
    private static volatile boolean thirdRowTransferVerified;
    private static boolean activationCloseRequested;
    private static volatile boolean activationMenuOpened;
    private static boolean completedProgressFrame;
    private static List<ItemStack> previousRecipeSlots;
    @net.neoforged.bus.api.SubscribeEvent
    public static void onChat(net.neoforged.neoforge.client.event.ClientChatReceivedEvent.System event){
        if(event.getMessage().getSiblings().stream().anyMatch(part->part.getContents()
                instanceof net.minecraft.network.chat.contents.TranslatableContents contents
                &&contents.getKey().equals("message.kraftcity.builder_missing"))
                &&event.getMessage().getString().toLowerCase(Locale.ROOT).contains("baú"))chestNotices++;
    }
    public static boolean done(){return finished;}
    private static void check(boolean b,String m){if(!b)throw new IllegalStateException("Builder visual: "+m);}
    private static ServerPlayer player(Minecraft mc){return mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());}
    private static EmploymentData.Station station(ServerLevel l,int i){return ((WorkBlockEntity)l.getBlockEntity(BASE.east(i*10))).station();}
    private static void capture(Minecraft mc,String name){Screenshot.grab(new File("../build"),"visual-builder-"+name+".png",mc.getMainRenderTarget(), 1, m->{});}
    private static void click(Minecraft mc,String text){var b=mc.screen.children().stream().filter(x->x instanceof Button).map(x->(Button)x).filter(x->x.getMessage().getString().contains(text)).min(Comparator.comparingInt(x->x.getMessage().getString().equals(text)?0:1)).orElseThrow(()->new IllegalStateException("Builder button missing "+text));check(b.active,"Disabled "+text);b.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);}
    private static double[] transitionCursor;

    private static void markCursor(Minecraft mc) {
        var window = mc.getWindow();
        org.lwjgl.glfw.GLFW.glfwSetCursorPos(window.handle(), window.getScreenWidth() * .23, window.getScreenHeight() * .31);
        transitionCursor = cursor(mc);
    }

    private static double[] cursor(Minecraft mc) {
        double[] x = new double[1], y = new double[1];
        org.lwjgl.glfw.GLFW.glfwGetCursorPos(mc.getWindow().handle(), x, y);
        return new double[]{x[0], y[0]};
    }

    private static void retainedCursor(Minecraft mc, String transition) {
        var current = cursor(mc);
        check(transitionCursor != null && Math.abs(current[0] - transitionCursor[0]) < 1
            && Math.abs(current[1] - transitionCursor[1]) < 1,
            "Cursor moved during " + transition + ": " + java.util.Arrays.toString(current));
        transitionCursor = null;
        System.out.println("BUILDER_CURSOR_RETAINED " + transition);
    }

    private static void server(Minecraft mc,java.util.function.Consumer<ServerPlayer> action){mc.getSingleplayerServer().execute(()->action.accept(player(mc)));}
    private static void use(Minecraft mc,BlockPos pos){mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false));}
    private static void next(){phase++;age=0;}
    private static void setup(ServerPlayer p){var l=p.level();br.com.kraftcity.test.ForgeFixtures.setDayTime(l, 1000);l.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.SPAWN_MOBS,false,l.getServer());l.setWeatherParameters(10000,0,false,false);p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);p.teleportTo(l,238.5,-57,112.5, java.util.Set.of(),0,15, true);p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION,6000,0,false,false));
        for(int x=205;x<=320;x++)for(int z=80;z<=145;z++){l.setBlock(new BlockPos(x,-58,z),Blocks.STONE.defaultBlockState(),3);for(int y=-57;y<=-52;y++)l.setBlock(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState(),3);}
        for(int i=0;i<6;i++){var post=BASE.east(i*10);var home=post.offset(-2,0,-4);ResidenceData.get(l).unlinkAll(l,l.dimension(),home);l.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)l.getBlockEntity(home)).setDimensions(11, 11);l.setBlock(home.south(),ResidenciasDosAldeoes.EMERALD_CHEST.get().defaultBlockState().setValue(ChestBlock.FACING,Direction.SOUTH),3);
            var bed=post.offset(-2,0,-2);var bs=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.EAST);l.setBlock(bed,bs.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.FOOT),3);l.setBlock(bed.east(),bs.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD),3);
            var v=net.minecraft.world.entity.EntityType.VILLAGER.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);v.setAge(0);v.setNoAi(true);v.setPos(post.getX()+.5,post.getY(),post.getZ()+1.5);l.addFreshEntity(v);check(ResidenceData.get(l).link(l,home,v).equals("ok"),"home "+i);ResidenceData.get(l).renameResident(v.getUUID(),"Construtor "+i);l.setBlock(post,WorkModule.BUILDER.get().defaultBlockState(),3);var s=station(l,i);s.setItem(31,new ItemStack(Items.EMERALD,30));if(i==0)resident=v.getUUID();else{p.teleportTo(l,post.getX()+.5,post.getY(),post.getZ()+2.5, java.util.Set.of(),180,15, true);String result=Employment.hire(p,s,v.getUUID(),Profession.BUILDER);check(result.equals("ok"),"hire "+i+" result="+result+" tracked="+(l.getEntity(v.getUUID())==v));WorkforceData.get(l).setProgress(v.getUUID(),Profession.BUILDER.id(),1,0);}}
        for(var at:BlockPos.betweenClosed(SOURCE,SOURCE.offset(2,0,2)))l.setBlock(at,Blocks.STONE.defaultBlockState(),3);l.setBlock(SOURCE.above(),Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.EAST),3);l.setBlock(SOURCE.offset(1,1,0),Blocks.OAK_PLANKS.defaultBlockState(),3);l.setBlock(SOURCE.offset(2,1,0),Blocks.GLASS.defaultBlockState(),3);l.setBlock(SOURCE.offset(1,1,1),Blocks.CHEST.defaultBlockState(),3);((ChestBlockEntity)l.getBlockEntity(SOURCE.offset(1,1,1))).setItem(0,new ItemStack(Items.DIAMOND,7));l.setBlock(SOURCE.offset(2,1,2),Blocks.GLASS.defaultBlockState(),3);

        var d=BuilderData.get(l);d.stock.clearContent();d.library.clear();setupInspectionSchema(d);d.jobs.clear();d.papers.clear();d.ink=d.charge=d.printTicks=d.printPaid=0;d.printing=null;d.stock.setItem(0,new ItemStack(Items.STONE,64));d.stock.setItem(1,new ItemStack(Items.OAK_STAIRS));d.stock.setItem(2,new ItemStack(Items.OAK_PLANKS));d.stock.setItem(3,new ItemStack(Items.GLASS,2));d.stock.setItem(27,new ItemStack(Items.INK_SAC,15));d.stock.setItem(28,new ItemStack(Items.EMERALD,15));d.stock.setItem(29,new ItemStack(BuilderModule.BLANK.get(),3));d.refill();p.teleportTo(l,BASE.getX()+.5,BASE.getY(),BASE.getZ()+2.5, java.util.Set.of(),180,15, true);clearHostiles(l);WorkBlock.open(p,station(l,0));setupReady=true;
    }
    private static void openRecipeBookFixture(ServerPlayer p){
        var level=p.level();
        p.teleportTo(level,BASE.getX()+.5,BASE.getY(),BASE.getZ()+2.5, java.util.Set.of(),180,15, true);
        previousRecipeSlots=new ArrayList<>();
        for(int slot=18;slot<=23;slot++)previousRecipeSlots.add(p.getInventory().getItem(slot).copy());
        for(int slot=0;slot<RECIPE_CENTERS.size();slot++)
            p.getInventory().setItem(18+slot,new ItemStack(RECIPE_CENTERS.get(slot)));
        p.getInventory().setItem(23,new ItemStack(Items.SPRUCE_PLANKS,8));
        p.inventoryMenu.broadcastChanges();
        var minecraft=p.level().getServer();
        serverRecipeState=MAIN_RECIPES.stream().map(name->{
            var id=Identifier.fromNamespaceAndPath("residenciasaldeoes",name);
            var key=ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE,id);
            var advancement=minecraft.getAdvancements().get(Identifier.fromNamespaceAndPath(
                id.getNamespace(),"recipes/decorations/"+name));
            return name+" registered="+minecraft.getRecipeManager().byKey(key).isPresent()
                +" known="+p.getRecipeBook().contains(key)+" rewards="+(advancement==null?"missing":advancement.value().rewards().recipes());
        }).toList().toString();
        level.setBlockAndUpdate(RECIPE_TABLE,Blocks.CRAFTING_TABLE.defaultBlockState());
        ForgeFixtures.useBlock(level.getBlockState(RECIPE_TABLE), level, RECIPE_TABLE, p, InteractionHand.MAIN_HAND,
            new BlockHitResult(Vec3.atCenterOf(RECIPE_TABLE),Direction.UP,RECIPE_TABLE,false));
    }

    private static net.minecraft.client.gui.screens.recipebook.RecipeBookComponent<?> recipeBook(CraftingScreen screen) {
        return screen.children().stream()
            .filter(net.minecraft.client.gui.screens.recipebook.RecipeBookComponent.class::isInstance)
            .map(net.minecraft.client.gui.screens.recipebook.RecipeBookComponent.class::cast)
            .findFirst().orElseThrow();
    }

    private static boolean checkRecipeBook(Minecraft mc){
        if(!(mc.screen instanceof CraftingScreen screen))return false;
        var renderedResults = mc.player.getRecipeBook().getCollections().stream()
            .flatMap(collection -> collection.getRecipes().stream())
            .map(recipe -> recipe.display().result().resolveForFirstStack(net.minecraft.util.context.ContextMap.EMPTY).getItem())
            .collect(java.util.stream.Collectors.toSet());
        var missing=MAIN_RECIPES.stream()
            .filter(name->!renderedResults.contains(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(
                Identifier.fromNamespaceAndPath("residenciasaldeoes",name))))
            .toList();
        recipeBookState="missing="+missing+", book visible="+recipeBook(screen).isVisible();
        if(!missing.isEmpty())return false;
        if(!recipeBook(screen).isVisible()){
            screen.children().stream().filter(ImageButton.class::isInstance).map(ImageButton.class::cast)
                .findFirst().orElseThrow().onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
            return false;
        }
        return true;
    }

    private static void closeRecipeBookFixture(Minecraft mc){
        capturedRecipeBook=true;
        mc.player.closeContainer();
        server(mc,p->{
            for(int slot=18;slot<=23;slot++)p.getInventory().setItem(slot,previousRecipeSlots.get(slot-18));
            p.level().removeBlock(RECIPE_TABLE,false);
            recipeFixtureClosed=true;
        });
        System.out.println("FIVE_MAIN_RECIPES_REAL_CLIENT_BOOK_PASSED");
    }

    private static void finishInitialSession(Minecraft mc){
        check(flightCaptured,"no visible block flight");
        if(!recipeSceneStarted){
            recipeSceneStarted=true;
            server(mc,BuilderVisualCheck::openRecipeBookFixture);
        }else if(!capturedRecipeBook){
            if(checkRecipeBook(mc)&&IndustryVisualCheck.captureReady("visual-builder-recipe-book.png"))closeRecipeBookFixture(mc);
        }else if(recipeFixtureClosed){
            System.out.println("BUILDER_PARTIAL_PROJECT_SAVED");
            finished=true;
            next();
        }
    }

    private static void setupProgressHistory(ServerPlayer p,BuilderData data){
        var level=p.level();
        var blueprint=new Blueprint(UUID.randomUUID(),"Histórico de Obras",new BlockPos(2,1,1),List.of(
            new Blueprint.Cell(BlockPos.ZERO,Blocks.STONE.defaultBlockState()),
            new Blueprint.Cell(BlockPos.ZERO.east(),Blocks.STONE.defaultBlockState())),"");
        data.library.put(blueprint.id,blueprint);
        var completed=startHistoricalJob(p,data,blueprint,PAST_SITE);
        level.setBlockAndUpdate(PAST_SITE,Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(PAST_SITE.east(),Blocks.STONE.defaultBlockState());
        completed.done.set(0,2);

        var cancelledAt=PAST_SITE.east(6);
        var cancelled=startHistoricalJob(p,data,blueprint,cancelledAt);
        level.setBlockAndUpdate(cancelledAt,Blocks.STONE.defaultBlockState());
        cancelled.done.set(0);
        var menu=new BuilderMenu(-10,p.getInventory(),station(level,0),null);
        menu.selectedJob=cancelled.id;
        BuilderNetwork.menuCommand(p,menu,6,"");
        check(cancelled.cancelled,"Cancel command did not close the archived site");
        var anchor=station(level,0);
        anchor.industry.store("visual_builder_completed", net.minecraft.core.UUIDUtil.CODEC,completed.id);
        anchor.industry.store("visual_builder_cancelled", net.minecraft.core.UUIDUtil.CODEC,cancelled.id);
        anchor.setChanged();
        data.setDirty();
    }

    private static BuilderData.Job startHistoricalJob(ServerPlayer p,BuilderData data,Blueprint blueprint,BlockPos pos){
        var paper=new BuilderData.Paper(UUID.randomUUID(),blueprint.id,p.getUUID());
        paper.origin=pos;
        paper.dimension=p.level().dimension();
        paper.issued=true;
        paper.confirmed=true;
        data.papers.put(paper.id,paper);
        check(data.start(paper.id,false).equals("Obra iniciada."),"Historical progress fixture did not start");
        return data.jobs.get(paper.job);
    }

    private static void setupInspectionSchema(BuilderData data){
        var cells=new ArrayList<Blueprint.Cell>();
        for(int x=0;x<5;x++)for(int z=0;z<2;z++)
            cells.add(new Blueprint.Cell(new BlockPos(x,0,z),Blocks.STONE.defaultBlockState()));
        var lower=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.SOUTH);
        cells.add(new Blueprint.Cell(new BlockPos(1,1,0),lower));
        cells.add(new Blueprint.Cell(new BlockPos(1,2,0),lower.setValue(DoorBlock.HALF,
            net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER)));
        cells.add(new Blueprint.Cell(new BlockPos(2,1,0),Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.EAST)));
        cells.add(new Blueprint.Cell(new BlockPos(3,1,0),Blocks.GLASS.defaultBlockState()));
        cells.add(new Blueprint.Cell(new BlockPos(4,1,0),Blocks.OAK_FENCE.defaultBlockState()));
        var source=new Blueprint(UUID.randomUUID(),"Casa de Inspeção",new BlockPos(5,3,2),cells,"");
        var nativeNbt=source.save();
        nativeNbt.remove("id");
        var imported=Blueprint.read(nativeNbt,source.name,"");
        data.library.put(imported.id,imported);
    }

    private static void inspectionPreview(Minecraft mc){
        if(age==8&&!preparation(mc)){age=7;return;}
        if(age==15)click(mc,"Casa de Inspeção");
        if(age==24){markCursor(mc);click(mc,"Projetar");}
        if(age==32){
            if(!(mc.screen instanceof BlueprintEditorScreen)||BuilderClient.previewCells()!=15){age=31;return;}
            retainedCursor(mc, "library-to-editor");
            for(int i=0;i<5;i++)click(mc,"Z+");
            click(mc,"Alt.+");
        }
        if(age==42){
            var origin=BuilderClient.previewOrigin();
            server(mc,p->{
                var l=p.level();
                PREVIEW_GROUND.put(origin,l.getBlockState(origin));
                PREVIEW_GROUND.put(origin.east(),l.getBlockState(origin.east()));
                l.setBlock(origin,Blocks.STONE.defaultBlockState(),3);
                l.setBlock(origin.east(),Blocks.GOLD_BLOCK.defaultBlockState(),3);
                p.getAbilities().flying=true;
                p.onUpdateAbilities();
                p.teleportTo(l,origin.getX()+4.5,origin.getY()+3,origin.getZ()+8.5, java.util.Set.of(),156,33, true);
                previewGroundChanged=true;
            });
        }
        if(age==52){
            if(!previewGroundChanged){age=51;return;}
            click(mc,"Revalidar");
        }
        if(age==62){
            var report=BuilderClient.planningReport();
            if(report.isEmpty()||!BuilderClient.hasProjectionMesh()){age=61;return;}
            var counts=report.getIntArray("counts").orElseGet(() -> new int[0]);
            check(counts[BuilderPlanning.Status.SATISFIED.ordinal()]==1&&counts[BuilderPlanning.Status.CONFLICT.ordinal()]==1,
                "inspection markers for existing stone and conflicting gold");
            check(!net.neoforged.fml.ModList.get().isLoaded("create"),"inspections should run on Forge without Create");
            capture(mc,"planning-conflicts");
            click(mc,"Materiais");
        }
        if(age==72){
            check(mc.screen instanceof BlueprintEditorScreen,"planning materials screen");
            capture(mc,"planning-materials");
            click(mc,"Voltar");
        }
        if(age==88)mc.getWindow().setWindowed(1600,1000);
        if(age==95)mc.getWindow().setWindowed(1600,900);
        if(age==80||age==89||age==98){
            if(age==89&&mc.getWindow().getHeight()<960){age=88;return;}
            if(age==98&&mc.getWindow().getHeight()!=900){age=97;return;}
            int scale=age==80?2:age==89?4:0;
            mc.options.guiScale().set(scale);
            mc.resizeDisplay();
        }
        if(age==85||age==94||age==103){
            int expected=age==85?2:age==94?4:0;
            check(mc.options.guiScale().get()==expected,"GUI scale setting unavailable");
            for(var child:mc.screen.children())if(child instanceof Button button)
                check(button.getX()>=0&&button.getY()>=0&&button.getX()+button.getWidth()<=mc.screen.width
                    &&button.getY()+button.getHeight()<=mc.screen.height,"projection controls outside GUI at scale "+expected);
            capture(mc,"planning-scale-"+expected);
        }
        if(age==108){
            mc.options.guiScale().set(3);
            mc.resizeDisplay();
            click(mc,"Observar");
        }
        if(age==113){
            check(mc.screen==null&&BuilderClient.hasProjectionMesh(),"observe mode obscures the world");
            capture(mc,"planning-world");
            net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM
                .getOrCreate(com.mojang.blaze3d.platform.InputConstants.KEY_O));
        }
        if(age==118){
            check(mc.screen instanceof BlueprintEditorScreen,"planning key did not reopen the editor");
            click(mc,"Cancelar");
        }
        if(age==128){
            check(BuilderClient.previewCells()==0&&!(mc.screen instanceof BlueprintEditorScreen),"cancel did not clear world projection");
            server(mc,p->{
                var l=p.level();
                var data=BuilderData.get(l);
                check(data.papers.isEmpty()&&data.jobs.isEmpty()&&data.ink==1000
                    &&data.stock.getItem(0).getCount()==64,"Preview consumed ink, stock or issued a project");
                PREVIEW_GROUND.forEach((at,state)->l.setBlock(at,state,3));
                p.getAbilities().flying=false;
                p.onUpdateAbilities();
                p.teleportTo(l,BASE.getX()+.5,BASE.getY(),BASE.getZ()+2.5, java.util.Set.of(),180,15, true);
                WorkBlock.open(p,station(l,0));
            });
            System.out.println("BUILDER_PLANNING_PREVIEW_CONFLICTS_SCALES_CANCEL_PASSED");
            next();
        }
    }

    private static void prepare(Minecraft mc){
        if(!setupStarted){
            setupStarted=true;
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            mc.getToastManager().clear();
            server(mc,p->p.teleportTo(p.level(),BASE.getX()+25.5,BASE.getY(),BASE.getZ()+2.5, java.util.Set.of(),180,15, true));
            return;
        }
        if(setupInFlight)return;
        setupInFlight=true;
        server(mc,p->{
            try{
                var level=p.level();
                for(int i=0;i<6;i++)
                    if(!level.isPositionEntityTicking(BASE.east(i*10).south()))return;
                setup(p);
            }catch(RuntimeException error){
                setupFailure=error;
            }finally{
                setupInFlight=false;
            }
        });
    }

    public static void tick(Minecraft mc,int unused){
        total++;
        if(setupFailure!=null)throw setupFailure;
        check(total<2400,"fixture timed out phase "+phase+" at "+age+" with "+mc.screen
            +(recipeSceneStarted?" ("+recipeBookState+"; server="+serverRecipeState+")":""));
        if(phase==0&&!setupReady){prepare(mc);return;}
        age++;
        if(phase==0&&age==67&&!paymentFlow(mc)){age=66;return;}
        if(phase==0&&age==48&&!PaymentVisualCheck.ready(mc,9)){
            check(++hirePaymentWait<200,"Hiring payment did not synchronize: "+mc.screen);
            if(hirePaymentWait%20==0&&mc.screen instanceof WorkScreen)click(mc,"Contratar");
            age=47;
            return;
        }
        if(phase==0&&(age==54&&!PaymentVisualCheck.synchronizedFunds(mc,5,1)
                ||age==65&&!(mc.player.containerMenu instanceof BuilderMenu m&&m.snapshot.getBooleanOr("employed", false))
                ||age==66&&!GuiRefinementCheck.builderWindow(mc))){age--;return;}switch(phase){
        case 0->{if(age==20){
            if(!(mc.screen instanceof BuilderScreen screen)||screen.getMenu().snapshot.isEmpty()){age=19;return;}
            check(screen.getMenu().page==BuilderMenu.PREPARATION,"A vacant post must open on preparation");
            GuiRefinementCheck.recruitment((BuilderScreen)mc.screen);
            capture(mc,"builder-vacancy");
            click(mc,"Contratar residente");
            server(mc,p->clearHostiles(p.level()));
        }if(age==30){check(mc.screen instanceof WorkScreen,"hiring screen");String id=resident.toString().substring(0,6);for(int i=0;i<100&&mc.screen.children().stream().noneMatch(x->x instanceof Button b&&b.getMessage().getString().contains(id));i++)click(mc,">");click(mc,id);click(mc,"Construtor");}if(age==35)capture(mc,"hiring");if(age==40){server(mc,p->p.getInventory().setItem(9,new ItemStack(Items.EMERALD,5)));click(mc,"Contratar");}if(age==48)PaymentVisualCheck.fund(mc,9);if(age==54)PaymentVisualCheck.confirm(mc,5,1);if(age==65){
            if(!(mc.screen instanceof BuilderScreen)&&hireScreenWait++<100){age=64;return;}
            check(mc.screen instanceof BuilderScreen,"professional screen");GuiRefinementCheck.builder(mc,(BuilderScreen)mc.screen);server(mc,p->{var l=p.level();var s=station(l,0);check(s.worker.equals(resident)&&s.getItem(31).getCount()==30,"legacy post balance was changed by payment");WorkforceData.get(l).setProgress(resident,Profession.BUILDER.id(),1,0);var d=BuilderData.get(l);check(d.ink==1000&&d.charge==1000&&d.stock.getItem(27).getCount()==11&&d.stock.getItem(28).getCount()==13,"15 ink / 15 emerald example");});capture(mc,"global");}if(age==68){
            if(!projects(mc)){age=67;return;}
            var menu=(BuilderMenu)mc.player.containerMenu;
            if(menu.snapshot.getIntOr("page",-1)!=BuilderMenu.PROJECTS
                    ||!menu.getSlot(26).isActive()||!menu.getSlot(26).getItem().is(Items.DIAMOND)){age=67;return;}
            capture(mc,"third-row");
            mc.gameMode.handleInventoryMouseClick(menu.containerId,26,0,net.minecraft.world.inventory.ClickType.QUICK_MOVE,mc.player);
        }if(age==72){
            var menu=(BuilderMenu)mc.player.containerMenu;
            if(!thirdRowTransferVerified)server(mc,p->thirdRowTransferVerified=p.getInventory().countItem(Items.DIAMOND)==1
                &&BuilderData.get(p.level()).stock.getItem(26).isEmpty());
            if(!thirdRowTransferVerified||!menu.getSlot(26).getItem().isEmpty()||mc.player.getInventory().countItem(Items.DIAMOND)!=1){
                age=71;return;
            }
            System.out.println("BUILDER_THIRD_ROW_REAL_CLIENT_SHIFT_CLICK_PASSED");
        }if(age==75){
            mc.player.closeContainer();
            server(mc,p->p.teleportTo(p.level(),BASE.getX()+50.5,-57,BASE.getZ()+2.5, java.util.Set.of(),180,15, true));
        }if(age==85){
            var far=BASE.east(50);
            if(mc.player.distanceToSqr(Vec3.atCenterOf(far))>25||!(mc.level.getBlockEntity(far) instanceof WorkBlockEntity)){
                age=84;return;
            }
            server(mc,p->WorkBlock.open(p,station(p.level(),5)));
        }if(age==100){if(!projects(mc)){age=99;return;}if(!(mc.player.containerMenu instanceof BuilderMenu m)||!m.pos.equals(BASE.east(50))||m.snapshot.isEmpty()||m.stock.getItem(0).isEmpty()){age=99;return;}check(m.stock.getItem(0).getCount()==64&&m.snapshot.getIntOr("ink", 0)==1000&&m.snapshot.getIntOr("charge", 0)==1000,"50 blocks global sharing");capture(mc,"global-fifty");mc.player.closeContainer();server(mc,p->{p.teleportTo(p.level(),220.5,-57,124.5, java.util.Set.of(),180,25, true);p.getInventory().setItem(0,new ItemStack(BuilderModule.ENGINEER.get()));p.getInventory().setSelectedSlot(0);});}engineerFlow(mc);if(captured){server(mc,p->{p.teleportTo(p.level(),BASE.getX()+.5,-57,BASE.getZ()+2.5, java.util.Set.of(),180,15, true);WorkBlock.open(p,station(p.level(),0));});System.out.println("BUILDER_CAPTURE_AND_GLOBAL_STOCK_PASSED");next();}}
        case 1->inspectionPreview(mc);
        case 2->{if(age==10&&!preparation(mc)){age=9;return;}if(age==25)click(mc,"Casa Cooperativa");if(age==26&&!paperUsesFlow(mc)){age=25;return;}if(age==35)click(mc,"Materiais");if(age==45){capture(mc,"materials");click(mc,"Voltar");}if(age==55)click(mc,"Gravar");if(age==95)capture(mc,"print");if(age==175){
            check(mc.player.containerMenu instanceof BuilderMenu,"print menu closed early");
            var menu=(BuilderMenu)mc.player.containerMenu;
            // Printing uses integrated server ticks, while this fixture counts client ticks.
            // Wait within the existing fixture deadline for the synchronized output.
            if(!menu.stock.getItem(30).is(BuilderModule.PAPER.get())){age=174;return;}
            check(!menu.stock.getItem(30).hasFoil(),"printed paper");
            mc.gameMode.handleInventoryMouseClick(menu.containerId,30,0,net.minecraft.world.inventory.ClickType.QUICK_MOVE,mc.player);
        }paperPlacement(mc);if(age==270&&!preparation(mc)){age=269;return;}if(age==280){var m=mc.player.containerMenu;int index=60+paperSlot;check(m.getSlot(index).getItem().is(BuilderModule.PAPER.get()),"hotbar menu index");mc.gameMode.handleInventoryMouseClick(m.containerId,index,0,net.minecraft.world.inventory.ClickType.QUICK_MOVE,mc.player);}if(age==293)server(mc,p->p.level().setBlock(DEST.east(),Blocks.GOLD_BLOCK.defaultBlockState(),3));
        if(age==300){check(mc.player.containerMenu instanceof BuilderMenu m&&m.snapshot.getBooleanOr("planValid", false),"confirmed plan sync");click(mc,"Construir");}
        if(age==311)server(mc,p->{
            var l=p.level();var d=BuilderData.get(l);
            check(d.jobs.isEmpty()&&l.getBlockState(DEST.east()).is(Blocks.GOLD_BLOCK)&&d.charge==1000,"changed terrain started or consumed the project");
            l.setBlock(DEST.east(),Blocks.DIRT.defaultBlockState(),3);
            activationBlocked=true;
        });
        if(age==320){if(!activationBlocked){age=319;return;}click(mc,"Construir");}
        if(age==329){
            if(!activationCloseRequested){
                mc.player.closeContainer();
                activationCloseRequested=true;
            }
            if(!activationMenuOpened){
                // Wait until the vanilla close packet has reached the server.
                server(mc,p->{
                    if(p.containerMenu==p.inventoryMenu){
                        WorkBlock.open(p,station(p.level(),0));
                        activationMenuOpened=true;
                    }
                });
                age=328;
                return;
            }
        }
        if(age==335){
            if(!(mc.screen instanceof BuilderScreen screen)||screen.getMenu().snapshot.isEmpty()){age=334;return;}
            check(screen.getMenu().page==BuilderMenu.PROJECTS,"Active work must reopen on the management page");
            mc.player.closeContainer();server(mc,p->{var l=p.level();var d=BuilderData.get(l);var j=d.jobs.values().stream().filter(x->d.papers.get(x.paper).schema.equals(schema)).findFirst().orElseThrow();job=j.id;
            var paper=d.papers.get(j.paper);
            check(paper.plan!=null&&paper.rotation==1&&paper.mirror==1&&paper.origin.equals(DEST.east()),"Confirmed transform/receipt");
            check(BuilderPlanning.approved(paper.plan).get(DEST.east())==Blocks.DIRT.defaultBlockState(),"the accepted block was not recorded");
            setupProgressHistory(p,d);
            System.out.println("BUILDER_PLANNING_ACTIVATION_RECHECK_PASSED");
            for(int i=0;i<6;i++)((Villager)l.getEntity(station(l,i).worker)).setNoAi(false);p.getAbilities().flying=true;p.onUpdateAbilities();p.teleportTo(l,242.5,-53,129.5, java.util.Set.of(),180,32, true);});System.out.println("BUILDER_PRINT_AND_POSITION_PASSED");next();}}
        case 3->{observeFlight(mc,total);if(age%5==0&&!partial)server(mc,p->{var l=p.level();var d=BuilderData.get(l);var j=d.jobs.get(job);check(j!=null&&j.workers.size()<=6&&j.workers.values().stream().filter(x->x>=0).count()<=4,"worker capacity");verifyStationaryWorkers(l,j);if(age%100==0)System.out.println("BUILDER_DEBUG done="+j.done.cardinality()+" roles="+j.workers+" tasks="+j.tasks.size()+" "+j.status);cooperativeObserved|=j.tasks.values().stream().filter(task->task.lastActive>=l.getGameTime()-12).count()==4;
            if(cooperativeObserved&&j.workers.values().stream().filter(x->x>=0).count()==4
                    &&j.done.cardinality()>=4&&j.done.cardinality()<12&&!j.tasks.isEmpty()){j.paused=true;j.status="Pausa solicitada para teste de reinicialização.";var s=station(l,0);s.industry.store("visual_builder_job", net.minecraft.core.UUIDUtil.CODEC,j.id);var reserve=j.workers.entrySet().stream().filter(e->e.getValue()<0).findFirst().orElseThrow().getKey();var barrelPos=EmploymentData.get(l).assigned(reserve).pos.south(3);l.setBlock(barrelPos,Blocks.BARREL.defaultBlockState(),3);((BarrelBlockEntity)l.getBlockEntity(barrelPos)).setItem(1,new ItemStack(Items.DIRT,64));s.industry.putLong("visual_builder_barrel",barrelPos.asLong());s.industry.putInt("visual_builder_done",j.done.cardinality());s.industry.putInt("visual_builder_charge",d.charge);s.industry.putLong("visual_builder_xp",xp(l));var stands=new CompoundTag();j.workers.keySet().forEach(id->{var at=j.standingPosition(id);if(at!=null)stands.putLong(id.toString(),at.asLong());});check(stands.size()==4,"four positions persisted");s.industry.put("visual_builder_stands",stands);s.setChanged();d.setDirty();partial=true;System.out.println("BUILDER_FOUR_WORKERS_AND_FLIGHT_PASSED");System.out.println("BUILDER_STATIONARY_FOUR_DISTINCT_STANDS_PASSED");}});if(age%15==0&&!partial)capture(mc,"cooperative");if(partial)finishInitialSession(mc);}
        default->{}
    }}

    private static boolean projects(Minecraft mc){
        if(!(mc.screen instanceof BuilderScreen screen)||screen.getMenu().snapshot.isEmpty())return false;
        if(screen.getMenu().page==BuilderMenu.PREPARATION)click(mc,"›");
        if(screen.getMenu().page==BuilderMenu.SETTINGS)click(mc,"‹");
        return screen.getMenu().page==BuilderMenu.PROJECTS;
    }

    private static boolean preparation(Minecraft mc){
        if(!(mc.screen instanceof BuilderScreen screen)||screen.getMenu().snapshot.isEmpty())return false;
        if(screen.getMenu().page!=BuilderMenu.PREPARATION)click(mc,"‹");
        return screen.getMenu().page==BuilderMenu.PREPARATION;
    }

    private static boolean paperUsesFlow(Minecraft mc){
        if(!(mc.screen instanceof BuilderScreen screen)||screen.getMenu().selectedSchema==null
                ||screen.getMenu().snapshot.getIntOr("uses", 0)!=expectedPaperUses)return false;
        if(!capturedPaperUses&&expectedPaperUses==BuilderData.Paper.MAX_USES){
            if(!IndustryVisualCheck.captureReady("visual-builder-nine-uses.png"))return false;
            capturedPaperUses=true;
        }
        if(capturedPaperUses&&expectedPaperUses==1){
            System.out.println("BUILDER_REAL_CLIENT_QUANTITY_ONE_TO_NINE_AND_BACK_PASSED");
            return true;
        }
        GuiRefinementCheck.click(screen,capturedPaperUses?"−":"+");
        expectedPaperUses+=capturedPaperUses?-1:1;
        return false;
    }

    private static boolean paymentFlow(Minecraft mc){
        if(paymentStage==0){
            if(!(mc.screen instanceof BuilderScreen screen))return false;
            if(screen.getMenu().page!=BuilderMenu.SETTINGS){
                click(mc,"›");
                return false;
            }
            markCursor(mc);
            GuiRefinementCheck.click(mc.screen,"Aumentar Nível");
            paymentStage++;
            return false;
        }
        if(paymentStage==4){
            if(!(mc.screen instanceof BuilderScreen))return false;
            retainedCursor(mc, "payment-to-builder");
            server(mc,p->{
                WorkforceData.get(p.level()).setProgress(resident,Profession.BUILDER.id(),1,0);
                BuilderData.get(p.level()).stock.setItem(26,new ItemStack(Items.DIAMOND));
            });
            System.out.println("BUILDER_PAYMENT_OPENS_BELOW_GOAL_AND_CONFIRMS_ONE_LEVEL_PASSED");
            return true;
        }
        if(!(mc.player.containerMenu instanceof LevelPaymentMenu menu)||!menu.builderLevel())return false;
        if(paymentStage==1){
            if (transitionCursor != null) retainedCursor(mc, "builder-to-payment");
            check(menu.current()==1&&menu.builtBlocks()==0&&!menu.canConfirm(),"Builder checkout below goal");
            if(!IndustryVisualCheck.captureReady("visual-builder-payment-below-goal.png"))return false;
            server(mc,p->{
                p.getInventory().setItem(9,new ItemStack(Items.EMERALD,10));
            });
            paymentStage++;
        }else if(paymentStage==2){
            if(menu.builtBlocks()!=0)return false;
            if(menu.deposited()==0){
                if(PaymentVisualCheck.ready(mc,9))PaymentVisualCheck.fund(mc,9);
                return false;
            }
            if(!menu.canConfirm()||!IndustryVisualCheck.captureReady("visual-builder-payment-ready.png"))return false;
            GuiRefinementCheck.click(mc.screen,"Confirmar");
            paymentStage++;
        }else{
            if(menu.current()!=2)return false;
            check(menu.builtBlocks()==0&&menu.deposited()==0&&!menu.canConfirm(),"Builder checkout double payment or skipped level");
            if(!IndustryVisualCheck.captureReady("visual-builder-payment-next-goal.png"))return false;
            markCursor(mc);
            GuiRefinementCheck.click(mc.screen,"Cancelar");
            paymentStage++;
        }
        return false;
    }

    private static void paperPlacement(Minecraft mc){
        if(age==190){
            mc.player.closeContainer();
            paperSlot=-1;
            for(int i=0;i<9;i++)if(mc.player.getInventory().getItem(i).is(BuilderModule.PAPER.get()))paperSlot=i;
            check(paperSlot>=0,"paper in hotbar");
            mc.player.getInventory().setSelectedSlot(paperSlot);
            aimAtPaperGround(mc,0);
        }
        if(age==198){
            if(BuilderClient.previewCells()!=14||!BuilderClient.hasProjectionMesh()
                    ||!BuilderClient.previewOrigin().equals(DEST)){age=197;return;}
            check(mc.screen==null&&!BuilderClient.paperFixed(),"the unplaced paper opened or fixed itself");
            if(!IndustryVisualCheck.captureReady("visual-builder-paper-following.png")){age=197;return;}
            aimAtPaperGround(mc,2);
        }
        if(age==208){
            if(!BuilderClient.previewOrigin().equals(DEST.east(2))){age=207;return;}
            aimAtPaperGround(mc,0);
        }
        if(age==216){
            if(!BuilderClient.previewOrigin().equals(DEST)){age=215;return;}
            use(mc,DEST.offset(1,-1,1));
        }
        if(age==222){
            if(!BuilderClient.paperFixed()){age=221;return;}
            check(mc.screen==null&&BuilderClient.previewOrigin().equals(DEST),"the first click did not fix the centered hologram");
            server(mc,p->{
                var data=BuilderData.get(p.level());
                var paper=data.papers.get(br.com.kraftcity.persistence.ItemMetadata.copy(p.getMainHandItem()).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
                check(paper.positioned&&!paper.confirmed&&paper.origin.equals(DEST)&&data.jobs.isEmpty()
                    &&p.level().getBlockState(DEST).isAir(),"preview placed blocks or authorized construction");
                p.teleportTo(p.level(),238.5,-55,125.5, java.util.Set.of(),200,25, true);
            });
        }
        if(age==230){
            check(BuilderClient.previewOrigin().equals(DEST),"a fixed hologram followed the camera");
            if(!IndustryVisualCheck.captureReady("visual-builder-paper-fixed.png")){age=229;return;}
            net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM
                .getOrCreate(com.mojang.blaze3d.platform.InputConstants.KEY_O));
        }
        if(age==235){
            if(!(mc.screen instanceof BlueprintEditorScreen)||BuilderClient.planningReport().isEmpty()){age=234;return;}
            click(mc,"X+");
            click(mc,"Alt.+");
            click(mc,"Alt.−");
            click(mc,"Girar");
            click(mc,"Espelhar");
        }
        if(age==245){
            if(!IndustryVisualCheck.captureReady("visual-builder-hologram.png")){age=244;return;}
            server(mc,p->{
                p.level().setBlock(DEST.east(),Blocks.DIRT.defaultBlockState(),3);
                replacementGroundReady=true;
            });
        }
        if(age==250){
            if(!replacementGroundReady||BuilderClient.planningReport().isEmpty()){age=249;return;}
            click(mc,"Confirmar posição");
        }
        if(age==252){
            if(!(mc.screen instanceof net.minecraft.client.gui.screens.ConfirmScreen)
                    ||!IndustryVisualCheck.captureReady("visual-builder-replacement-warning.png")){age=251;return;}
            click(mc,"Cancelar");
        }
        if(age==255){
            if(BuilderClient.planningReport().isEmpty()){age=254;return;}
            check(mc.screen instanceof BlueprintEditorScreen&&BuilderClient.previewOrigin().equals(DEST.east())
                &&!mc.player.getMainHandItem().hasFoil()&&mc.level.getBlockState(DEST.east()).is(Blocks.DIRT),
                "cancel changed the selected origin, paper or block");
            click(mc,"Confirmar posição");
        }
        if(age==257){
            if(!(mc.screen instanceof net.minecraft.client.gui.screens.ConfirmScreen)){age=256;return;}
            click(mc,"Sim, confirmar");
        }
        if(age==260){
            if(!mc.player.getMainHandItem().hasFoil()){age=259;return;}
            server(mc,p->{
                check(BuilderData.get(p.level()).jobs.isEmpty()&&p.level().getBlockState(DEST.east()).is(Blocks.DIRT),
                    "confirming changed the world before Construir");
                p.teleportTo(p.level(),BASE.getX()+.5,-57,BASE.getZ()+2.5, java.util.Set.of(),180,15, true);
                WorkBlock.open(p,station(p.level(),0));
            });
            System.out.println("BUILDER_PAPER_FOLLOW_AND_FIX_PASSED");
            System.out.println("BUILDER_REPLACEMENT_DIALOG_PASSED");
        }
    }

    private static void aimAtPaperGround(Minecraft mc,int east){
        server(mc,p->{
            p.getAbilities().flying=true;
            p.onUpdateAbilities();
            p.teleportTo(p.level(),DEST.getX()+1.5+east,DEST.getY()+2,DEST.getZ()+1.5, java.util.Set.of(),0,90, true);
        });
    }

    private static void engineerFlow(Minecraft mc){
        if(age==110)server(mc,p->{
            var level=p.level();
            var kinds=List.of(net.minecraft.world.entity.EntityType.COW,net.minecraft.world.entity.EntityType.PIG,net.minecraft.world.entity.EntityType.CHICKEN,net.minecraft.world.entity.EntityType.SHEEP,net.minecraft.world.entity.EntityType.WOLF,net.minecraft.world.entity.EntityType.VILLAGER);
            var positions=List.of(new Vec3(220.5,-57,123.65),new Vec3(218.5,-56,121.5),
                new Vec3(219.5,-55.9,121.5),new Vec3(220.5,-56,121.5),
                new Vec3(219.5,-56,122.5),new Vec3(218.5,-55.4,120.5));
            for(int i=0;i<kinds.size();i++){
                var mob=kinds.get(i).create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                var at=positions.get(i);
                mob.setPos(at);
                mob.setNoAi(true);
                mob.setNoGravity(true);
                mob.setInvulnerable(true);
                mob.setSilent(true);
                level.addFreshEntity(mob);
                CAPTURE_ACTORS.put(mob.getUUID(),at);
                if(i==0)aimCow=mob.getUUID();
            }
            var item=new net.minecraft.world.entity.item.ItemEntity(level,218.5,-55.7,121.5,new ItemStack(Items.APPLE));
            item.setDeltaMovement(Vec3.ZERO);
            item.setNoGravity(true);
            item.setNeverPickUp();
            level.addFreshEntity(item);
            CAPTURE_ACTORS.put(item.getUUID(),item.position());
            p.teleportTo(level,220.5,-57,124.6, java.util.Set.of(),180,18, true);
        });
        if(age==120){
            mc.player.getInventory().setSelectedSlot(0);
            if(!(mc.hitResult instanceof EntityHitResult hit)||!hit.getEntity().getUUID().equals(aimCow)){
                age=119;
                return;
            }
            var event = new net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered(
                1, mc.options.keyUse, InteractionHand.MAIN_HAND);
            check(net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event).isCanceled(),"Engineer click interacted with the animal");
        }
        if(age==127){
            if(EngineerPaperClient.firstCorner()==null){age=126;return;}
            check(mc.screen==null&&SOURCE.offset(2,1,2).equals(EngineerPaperClient.firstCorner())
                &&EngineerPaperClient.selectionBounds()==null,"the ray through the cow selected "
                    +EngineerPaperClient.firstCorner()+" instead of the glass block");
            var initial=EngineerPaperClient.displayedBounds(mc,1);
            check(initial!=null,"The selection box is missing after the first corner");
            mc.player.setYRot(145);
            mc.player.setXRot(-6);
            server(mc,p->{
                var cow=p.level().getEntity(aimCow);
                var at=new Vec3(218.5,-56,122.5);
                cow.setPos(at);
                CAPTURE_ACTORS.put(aimCow,at);
            });
        }
        if(age==129){
            var first=EngineerPaperClient.firstCorner();
            var moved=EngineerPaperClient.displayedBounds(mc,1);
            if(moved==null||moved.size().equals(new BlockPos(1,1,1))){age=128;return;}
            check(EngineerPaperClient.selectionBounds()==null&&moved.box().contains(Vec3.atCenterOf(first)),
                "Moving the camera did not keep the first corner fixed");
            capture(mc,"engineer-first-corner");
            System.out.println("BUILDER_ENGINEER_FIRST_CORNER_TRACKS_CAMERA_PASSED");
        }
        if(age==130){
            if(!IndustryVisualCheck.captureReady("visual-builder-engineer-first-corner.png")){age=129;return;}
            mc.player.setYRot(180);
            mc.player.setXRot(18);
            use(mc,SOURCE);
        }
        if(age==138){
            check(mc.screen==null,"the second corner opened a screen");
            capture(mc,"engineer-box");
            int sequence=0;
            for(var face:Direction.values())engineerScroll(++sequence,face,1);
        }
        if(age==145){
            var adjusted=EngineerPaperClient.selectionBounds();
            if(adjusted==null||!adjusted.size().equals(new BlockPos(5,4,5))){age=144;return;}
            capture(mc,"engineer-face");
            use(mc,SOURCE);
        }
        if(age==155){
            if(!(mc.screen instanceof EngineerSaveScreen)){age=154;return;}
            if(!IndustryVisualCheck.captureReady("visual-builder-engineer-three-buttons.png")){age=154;return;}
            click(mc,"Voltar");
        }
        if(age==158){
            check(mc.screen==null&&EngineerPaperClient.selectionBounds().min().equals(SOURCE.offset(-1,-1,-1)),
                "Voltar changed the adjusted corners");
            engineerScroll(7,Direction.EAST,1);
        }
        if(age==162){
            if(!EngineerPaperClient.selectionBounds().size().equals(new BlockPos(6,4,5))){age=161;return;}
            use(mc,SOURCE);
        }
        if(age==166){
            if(!(mc.screen instanceof EngineerSaveScreen)){age=165;return;}
            mc.screen.keyPressed(VisualTestInput.ESCAPE);
            check(mc.screen==null&&EngineerPaperClient.selectionBounds().size().equals(new BlockPos(6,4,5)),
                "Escape changed the selection");
            use(mc,SOURCE);
        }
        if(age==172){
            if(!(mc.screen instanceof EngineerSaveScreen)){age=171;return;}
            click(mc,"Cancelar");
        }
        if(age==175){
            if(EngineerPaperClient.firstCorner()!=null||EngineerPaperClient.selectionBounds()!=null){age=174;return;}
            check(mc.screen==null,"Cancelar did not close");
            if(!IndustryVisualCheck.captureReady("visual-builder-engineer-selection-cleared.png")){age=174;return;}
            use(mc,SOURCE.offset(2,1,2));
        }
        if(age==177){
            if(!SOURCE.offset(2,1,2).equals(EngineerPaperClient.firstCorner())){age=176;return;}
            check(EngineerPaperClient.selectionBounds()==null,"new click did not start a new selection");
            use(mc,SOURCE);
        }
        if(age==179)use(mc,SOURCE);
        if(age==181){
            if(!(mc.screen instanceof EngineerSaveScreen)){age=180;return;}
            engineerName(mc,"../inválido");
            click(mc,"Salvar");
        }
        if(age==191){
            check(mc.screen instanceof EngineerSaveScreen,"invalid name closed the editor");
            engineerName(mc,"Casa Cooperativa");
            engineerWindowWidth=mc.getWindow().getScreenWidth();
            engineerWindowHeight=mc.getWindow().getScreenHeight();
            engineerScale=mc.options.guiScale().get();
            mc.options.guiScale().set(2);
            mc.resizeDisplay();
        }
        if(age==195||age==207){
            int scale=age==195?2:4;
            check(mc.screen instanceof EngineerSaveScreen&&mc.getWindow().getGuiScale()==scale,
                "naming screen expected scale "+scale+", actual "+mc.getWindow().getGuiScale());
            for(var child:mc.screen.children())if(child instanceof net.minecraft.client.gui.components.AbstractWidget widget)
                check(widget.getX()>=0&&widget.getY()>=0&&widget.getX()+widget.getWidth()<=mc.screen.width
                    &&widget.getY()+widget.getHeight()<=mc.screen.height,"naming controls outside GUI at scale "+scale);
            if(!IndustryVisualCheck.captureReady("visual-builder-engineer-naming-scale-"+scale+".png")){
                age--;
                return;
            }
            if(scale==2)mc.getWindow().setWindowed(1600,1000);
        }
        if(age==201){
            if(mc.getWindow().getHeight()<960){age=200;return;}
            mc.options.guiScale().set(4);
            mc.resizeDisplay();
        }
        if(age==212){
            mc.getWindow().setWindowed(engineerWindowWidth,engineerWindowHeight);
            mc.options.guiScale().set(engineerScale);
            mc.resizeDisplay();
        }
        if(age==218){
            var frame = mc.getMainRenderTarget();
            if(frame.width!=engineerWindowWidth||frame.height!=engineerWindowHeight
                    ||!IndustryVisualCheck.captureReady("visual-builder-capture.png")){
                age=217;
                return;
            }
            click(mc,"Salvar");
        }
        if(age>218&&age%10==0)server(mc,p->{
            var data=BuilderData.get(p.level());
            var blueprint=data.library.values().stream().filter(b->b.name.equals("Casa Cooperativa")).findFirst().orElse(null);
            if(blueprint==null)return;
            check(blueprint.cells.size()==14&&blueprint.size.equals(new BlockPos(3,2,3))
                &&!blueprint.save().toString().contains("diamond"),"capture size, orientation or privacy");
            try {
                var directory=BlueprintLibrary.root();
                var exported=directory.resolve("kc-"+blueprint.id+".nbt");
                var tag=net.minecraft.nbt.NbtIo.readCompressed(exported, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
                check(tag.getList("entities").isPresent()
                        &&tag.getListOrEmpty("entities").isEmpty(),"export captured entities");
                check(BlueprintLibrary.readFile(directory,exported).cells.size()==14,"export could not be reimported");
            } catch(java.io.IOException error){throw new IllegalStateException("Builder visual export",error);}
            check(data.library.values().stream().filter(b->b.name.equals(blueprint.name)).count()==1,
                "capture duplicated the project");
            check(EngineerPaperClient.firstCorner()==null&&EngineerPaperClient.selectionBounds()==null,
                "successful capture left a draft");
            CAPTURE_ACTORS.forEach((id,at)->{
                var actor=p.level().getEntity(id);
                check(actor!=null&&actor.isAlive()&&actor.position().distanceToSqr(at)<16,
                    "capture removed or relocated an actor "+id+" from "+at+" to "+(actor==null?null:actor.position()));
            });
            System.out.println("BUILDER_ENGINEER_BACK_CANCEL_ESCAPE_AND_ENTITY_FREE_NBT_PASSED");
            schema=blueprint.id;
            captured=true;
            System.out.println("BUILDER_ENGINEER_WORLD_SELECTION_AND_SAVE_PASSED");
        });
    }

    private static void engineerScroll(int sequence,Direction face,int steps){
        net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new BuilderNetwork.Command(-1,new UUID(0,0),BuilderNetwork.ENGINEER_SCROLL,
            sequence+","+face.ordinal()+","+steps));
    }

    private static void engineerName(Minecraft mc,String value){
        for(var widget:mc.screen.children())if(widget instanceof EditBox edit)edit.setValue(value);
    }

    private static void verifyStationaryWorkers(ServerLevel level,BuilderData.Job job){
        var reserved=new HashSet<BlockPos>();
        var data=BuilderData.get(level);
        var blueprint=data.library.get(data.papers.get(job.paper).schema);
        var extent=blueprint.transformedSize(job.rotation);
        var sides=List.of(Direction.SOUTH,Direction.EAST,Direction.WEST,Direction.NORTH);
        for(var id:job.workers.keySet()){
            var stand=job.standingPosition(id);
            if(stand!=null)check(reserved.add(stand),"Workers shared a fixed position");
        }
        for(var task:job.tasks.values()){
            if(task.presentAt<level.getGameTime()-1 || !(level.getEntity(task.worker) instanceof Villager worker))continue;
            var stand=job.standingPosition(task.worker);
            check(stand!=null&&stand.equals(worker.blockPosition())&&worker.getNavigation().isDone(),"Builder was walking during a placement");
            var side=sides.get(job.workers.get(task.worker));
            var offset=stand.subtract(job.origin);
            boolean correctSide=switch(side){
                case SOUTH->offset.getZ()==extent.getZ()+1;
                case EAST->offset.getX()==extent.getX()+1;
                case WEST->offset.getX()==-2;
                case NORTH->offset.getZ()==-2;
                default->false;
            };
            check(correctSide&&worker.getDirection()==side.getOpposite(),"Builder did not face the work from "+side);
            var previous=ACTIVE_STANDS.putIfAbsent(task.worker,stand);
            check(previous==null||previous.equals(stand),"Builder changed its stand between placements");
        }
    }

    private static void observeFlight(Minecraft mc,int tick){
        if(flightCaptured)return;
        if(BuilderClient.flyingBlocks()==0){flightSeen=-1;return;}
        if(flightSeen<0)flightSeen=tick;
        if(tick-flightSeen<6)return;
        for(var entity:mc.level.entitiesForRendering()){
            if(!(entity instanceof Villager worker)||!BuilderClient.working(worker))continue;
            var right=new net.minecraft.client.model.geom.ModelPart(List.of(),Map.of());
            var left=new net.minecraft.client.model.geom.ModelPart(List.of(),Map.of());
            br.com.kraftcity.builder.client.BuilderArmsLayer.poseArms(worker,right,left,0,0,worker.tickCount,true);
            check(right.xRot<-.05F&&left.xRot<-.05F,"The firing worker did not raise its arms");
            capture(mc,"flight");
            flightCaptured=true;
            System.out.println("BUILDER_STATIONARY_ARM_AND_FLIGHT_PASSED");
            return;
        }
    }
    private static long xp(ServerLevel level){
        long parts=0;
        for(int i=0;i<6;i++){
            var progress=WorkforceData.get(level).progress(station(level,i).worker,Profession.BUILDER.id());
            parts+=progress.xp()*12+progress.fraction();
        }
        if(parts%12!=0)throw new AssertionError("Team XP was not a whole number of placements: "+parts+"/12");
        return parts/12;
    }
    private static void clearHostiles(ServerLevel l){l.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,new AABB(200,-64,75,330,-40,155),e->e instanceof net.minecraft.world.entity.monster.Enemy).forEach(net.minecraft.world.entity.Entity::discard);}
    public static void verifyRestore(ServerLevel l){clearHostiles(l);var d=BuilderData.get(l);var s=station(l,0);job=s.industry.read("visual_builder_job", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();var j=d.jobs.get(job);check(j!=null&&d.papers.get(j.paper).plan!=null
        &&d.papers.get(j.paper).plan.getCompoundOrEmpty("remaining").getIntOr("minecraft:stone", 0)==9
        &&BuilderPlanning.approved(d.papers.get(j.paper).plan).get(DEST.east())==Blocks.DIRT.defaultBlockState()
        &&j.origin.equals(DEST.east())&&j.rotation==1&&j.mirror==1,"planning receipt and transformed origin reloaded");
        var stands=s.industry.getCompoundOrEmpty("visual_builder_stands");
        check(stands.size()==4,"save had no fixed stands");
        stands.keySet().forEach(key->{var worker=UUID.fromString(key);var at=j.standingPosition(worker);check(at!=null&&at.asLong()==stands.getLongOr(key, 0L),"Fixed stand changed on JVM restart");});
        completedHistory=s.industry.read("visual_builder_completed", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
        cancelledHistory=s.industry.read("visual_builder_cancelled", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
        var completed=d.jobs.get(completedHistory);
        var cancelled=d.jobs.get(cancelledHistory);
        check(completed.verified&&completed.done.cardinality()==2&&completed.tasks.isEmpty()
            &&l.getBlockState(PAST_SITE).is(Blocks.STONE)&&l.getBlockState(PAST_SITE.east()).is(Blocks.STONE)
            &&cancelled.cancelled&&cancelled.done.cardinality()==1&&cancelled.tasks.isEmpty()
            &&l.getBlockState(PAST_SITE.east(6)).is(Blocks.STONE)&&l.isEmptyBlock(PAST_SITE.east(7)),
            "Archived project or its completed blocks were lost on reopening");
        System.out.println("BUILDER_STATIONARY_STANDS_RESTORED");
        check(j.paused&&j.done.cardinality()==s.industry.getIntOr("visual_builder_done", 0)&&d.charge==s.industry.getIntOr("visual_builder_charge", 0)&&xp(l)==s.industry.getLongOr("visual_builder_xp", 0L),"partial receipt/timer/global/XP reloaded");check(d.ink==986&&d.stock.getItem(27).getCount()==11&&d.stock.getItem(28).getCount()==13&&d.stock.getItem(29).getCount()==2,"persistent print resources");System.out.println("BUILDER_WORLD_RESTART_PASSED");}
    private static int missingLabels(Minecraft mc){
        int count=0;
        for(var entity:mc.level.entitiesForRendering())if(entity instanceof Villager){
            var label=BuilderClient.missing(entity);
            if(label!=null&&label.getString().equals("Precisa de Baú"))count++;
        }
        return count;
    }
    private static boolean clientHasWorldProgress(UUID id){
        try{
            var field=BuilderClient.class.getDeclaredField("jobs");
            field.setAccessible(true);
            return ((List<?>)field.get(null)).stream().anyMatch(row->row instanceof CompoundTag t&&t.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(id));
        }catch(ReflectiveOperationException error){
            throw new IllegalStateException("Builder world snapshot unavailable",error);
        }
    }

    private static final br.com.kraftcity.test.VisualFrameProbe FRAME = new br.com.kraftcity.test.VisualFrameProbe();

    private static boolean renderedProgressMatches(Minecraft mc,boolean expected){
        return FRAME.check(mc, frame -> {
            for(int y=0;y<frame.getHeight();y++)for(int x=0;x<frame.getWidth();x++)
                if((br.com.kraftcity.client.GeneratedTextures.pixelAbgr(frame, x,y)&0xFFFFFF)==0x68DC53)return expected;
            return !expected;
        });
    }

    public static void restoredTick(Minecraft mc,int tick){
        if(tick>170&&tick<1000)observeFlight(mc,tick);
        if(tick==130)server(mc,p->{
            p.teleportTo(p.level(),BASE.getX()+.5,-57,BASE.getZ()+2.5, java.util.Set.of(),180,15, true);
            WorkBlock.open(p,station(p.level(),0));
        });
        if(tick==150)check(mc.screen instanceof BuilderScreen screen&&screen.getMenu().page==BuilderMenu.PROJECTS
            &&job.equals(screen.getMenu().selectedJob),"Paused work must reopen on the management page");
        if(tick==160){
            mc.player.closeContainer();
            server(mc,p->{
                var l=p.level();
                var data=BuilderData.get(l);
                var restored=data.jobs.get(job);
                var blueprint=data.library.get(data.papers.get(restored.paper).schema);
                var label=blueprint.labelCenter(restored.origin,restored.rotation,restored.mirror);
                br.com.kraftcity.test.ForgeFixtures.setDayTime(l, 1000);
                p.getAbilities().flying=true;
                p.onUpdateAbilities();
                p.teleportTo(l,label.x,restored.origin.getY()+2.75,label.z+8, java.util.Set.of(),180,16, true);
            });
        }
        if(tick==180){
            check(clientHasWorldProgress(job)&&!clientHasWorldProgress(completedHistory)&&!clientHasWorldProgress(cancelledHistory),
                "The reopened snapshot hid a paused job or displayed an archived job");
            server(mc,p->{var d=BuilderData.get(p.level());d.jobs.get(job).paused=false;d.setDirty();});
            System.out.println("BUILDER_PAUSED_VISIBLE_AND_ARCHIVED_HIDDEN_AFTER_REOPEN_PASSED");
        }
        if(tick>160&&!missingObserved&&missingLabels(mc)>0&&chestNotices>0){
            if(missingAt<0)missingAt=tick;
            if(tick>=missingAt+20){
                check(chestNotices==1&&missingLabels(mc)==4,"global shortage must show once in chat and on all four active builders");
                if(renderedProgressMatches(mc,true)){
                    capture(mc,"missing");
                    missingObserved=true;
                    System.out.println("BUILDER_SOUTH_PROGRESS_RENDERED_AFTER_REOPEN");
                }
            }
        }
        if(tick>=1100&&!completedProgressFrame){
            check(missingObserved&&chestNotices==1&&missingLabels(mc)==0,"shortage notification did not clear on restock");
            check(!clientHasWorldProgress(job),"Verified project still has world progress");
            if(renderedProgressMatches(mc,false)){
                capture(mc,"complete-world");
                completedProgressFrame=true;
                System.out.println("BUILDER_VERIFIED_PROGRESS_REMOVED_FROM_WORLD_PASSED");
                System.out.println("BUILDER_MISSING_MATERIAL_CLIENT_PASSED");
            }
            check(tick<1150||completedProgressFrame,"Verified project still renders world progress");
        }
        if(tick>160&&tick%10==0&&!reserveStocked)server(mc,p->{
        if(reserveStocked)return;
        var l=p.level();
        var j=BuilderData.get(l).jobs.get(job);
        verifyStationaryWorkers(l,j);
        if(!missingObserved)return;
        check(j.done.cardinality()==12&&j.placed==12&&BuilderData.get(l).charge==988,
            "The sequence passed the unavailable chest to place the next block: "+j.status);
        var fixture = station(l,0);
        var savedBarrel = BlockPos.of(fixture.industry.getLongOr("visual_builder_barrel", 0L));
        var before = (BarrelBlockEntity) l.getBlockEntity(savedBarrel);
        check(before != null && before.getItem(1).is(Items.DIRT) && before.getItem(1).getCount() == 64,
            "Reserve stock did not survive reopening");
        check(j.workers.values().stream().filter(role -> role >= 0).count() == 4,
            "four active building slots at resupply");
        var employment = EmploymentData.get(l);
        var reserveBarrels = j.workers.entrySet().stream().filter(entry -> entry.getValue() < 0)
            .map(entry -> employment.assigned(entry.getKey())).filter(Objects::nonNull)
            .map(post -> post.pos.south(3)).toList();
        check(!reserveBarrels.isEmpty(), "No excess worker at resupply");
        var at = reserveBarrels.contains(savedBarrel) ? savedBarrel : reserveBarrels.getFirst();
        if (!at.equals(savedBarrel)) {
            check(l.isEmptyBlock(at), "The new reserve worker's fixture space is blocked");
            l.setBlockAndUpdate(at, Blocks.BARREL.defaultBlockState());
            var moved = (BarrelBlockEntity) l.getBlockEntity(at);
            moved.setItem(1, before.removeItem(1, 64));
            fixture.industry.putLong("visual_builder_barrel", at.asLong());
            fixture.setChanged();
        }
        var barrel = (BarrelBlockEntity) l.getBlockEntity(at);
        barrel.setItem(0,new ItemStack(Items.CHEST));
        reserveStocked=true;
        System.out.println("BUILDER_SEQUENTIAL_RESERVE_RESUPPLY_PASSED");
    });if(tick==1100)server(mc,p->{var l=p.level();var d=BuilderData.get(l);var j=d.jobs.get(job);var b=d.library.get(d.papers.get(j.paper).schema);check(j.done.cardinality()==14&&j.placed==14&&d.charge==986&&xp(l)==14,"resumed placement/XP charged exactly once: done="+j.done.cardinality()+" placed="+j.placed+" charge="+d.charge+" XP="+xp(l)+" "+j.status);for(int i=0;i<b.cells.size();i++){var at=BuilderWork.target(b,j,i);check(BuilderWork.matches(l.getBlockState(at),BuilderWork.expected(b,j,i)),"rotated/mirrored world cell "+i);if(l.getBlockEntity(at) instanceof ChestBlockEntity chest)check(chest.isEmpty(),"private chest copied");}check(((ChestBlockEntity)l.getBlockEntity(SOURCE.offset(1,1,1))).getItem(0).getCount()==7,"capture modified source");var barrel=(BarrelBlockEntity)l.getBlockEntity(BlockPos.of(station(l,0).industry.getLongOr("visual_builder_barrel", 0L)));check(reserveStocked&&barrel.getItem(0).isEmpty()&&barrel.getItem(1).getCount()==64,"physical needed-only collection");check(d.stock.getItem(0).getCount()==55,"material debit");
        var reproduced=new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(j.origin),net.minecraft.world.phys.Vec3.atLowerCornerOf(j.origin.offset(b.transformedSize(j.rotation))));
        var returned=d.stock.getItem(BuilderData.OUTPUT);
        check(returned.is(BuilderModule.BLANK.get())&&returned.getCount()==1&&d.stock.getItem(BuilderData.PLAN).isEmpty(),
            "Reopened project did not recycle its original paper exactly once");
        System.out.println("BUILDER_PAPER_RECYCLED_IN_REOPENED_CLIENT_PASSED");
        check(l.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class,reproduced,e->true).isEmpty()
            &&l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,reproduced,e->e.getItem().is(Items.APPLE)).isEmpty(),
            "saved structure recreated a creature or the captured item");
        System.out.println("BUILDER_RESUMED_ONCE_PASSED");});if(tick==1110)server(mc,p->{p.teleportTo(p.level(),BASE.getX()+.5,-57,BASE.getZ()+2.5, java.util.Set.of(),180,15, true);WorkBlock.open(p,station(p.level(),0));});if(tick==1125){check(mc.screen instanceof BuilderScreen screen&&screen.getMenu().page==BuilderMenu.PREPARATION,"A completed job must reopen on preparation");check(projects(mc),"Management remains available after completion");var m=(BuilderMenu)mc.player.containerMenu;net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new BuilderNetwork.Command(m.containerId,m.stationId,4,job.toString()));}if(tick==1145){check(mc.screen instanceof BuilderScreen&&mc.player.containerMenu instanceof BuilderMenu m&&m.selectedJob==null,"completed job stayed selected");var history=(BuilderMenu)mc.player.containerMenu;
        var listed=history.snapshot.getListOrEmpty("jobs").stream().map(CompoundTag.class::cast).toList();
        check(listed.stream().noneMatch(row->row.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(job)
                ||row.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(completedHistory)),"Completed jobs leaked to the active interface");
        check(listed.stream().anyMatch(row->row.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(cancelledHistory)&&row.getBooleanOr("cancelled", false)),
            "Cancelled project can no longer be resumed from the separate list");
        System.out.println("BUILDER_COMPLETED_JOBS_HIDDEN_FROM_ACTIVE_LIST");
        capture(mc,"progress-restored");System.out.println("BUILDER_PROGRESS_SCREEN_PASSED");}}
}
