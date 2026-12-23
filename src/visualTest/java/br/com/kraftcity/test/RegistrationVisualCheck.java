package br.com.kraftcity.test;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.client.AnchorScreen;
import br.com.residenciasaldeoes.data.ResidenceData;
import br.com.residenciasaldeoes.menu.AnchorMenu;
import java.util.ArrayList;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class RegistrationVisualCheck {
    private static final BlockPos HOME=new BlockPos(244,-55,-120);
    private static final String ACTIVE="residenciasaldeoes_register";
    private static final int[] TARGETS={0,0,1,2,3,4,5};
    private static final ArrayList<UUID> VILLAGERS=new ArrayList<>();
    private static volatile UUID pig;
    private static volatile boolean trackingResidents;
    private record Status(boolean active, int residents, int menuId, int width) {}
    private static volatile Status status=new Status(false, 0, -1, 0);
    private static int phase,click,cancel,ticks;
    private static int shrinkClickTick;
    private static int requestedHeight = ResidenceData.MIN_HEIGHT;
    private static int lastAdvance;
    private static int progress;

    static boolean tick(Minecraft mc){
        int currentProgress = ((phase * TARGETS.length + click) * 4 + cancel) * 32 + requestedHeight;
        if (progress != currentProgress) {
            progress = currentProgress;
            lastAdvance = ticks;
        } else if (ticks - lastAdvance > 400) {
            throw new IllegalStateException("Registration stalled at phase " + phase + ", click " + click
                + ", cancellation " + cancel + ", requested height " + requestedHeight
                + ", server " + status + ", screen " + mc.screen);
        }
        if(ticks++%3==0)server(mc,player->{
            var home=ResidenceData.get(player.level()).home(player.level(),HOME);
            int menuId = player.containerMenu instanceof AnchorMenu menu && HOME.equals(menu.getPos())
                && menu.stillValid(player) ? menu.containerId : -1;
            status = new Status(player.getPersistentData().getBooleanOr(ACTIVE, false),
                home.residents.size(), menuId, home.size);
        });
        switch(phase){
            case 0 -> {
                server(mc,player->{
                    var level=player.level();
                    player.teleportTo(level,HOME.getX()+1.5,HOME.getY()+1,HOME.getZ()+1.5, java.util.Set.of(),180,10, true);
                    level.getChunkAt(HOME);
                });
                phase=11;
            }
            case 1 -> {
                if(!(mc.screen instanceof AnchorScreen screen))break;
                var label=Component.translatable("gui.residenciasaldeoes.register").getString();
                var button=button(screen,label);
                if(button==null||!IndustryVisualCheck.captureReady("visual-resident-registration-button.png"))break;
                button.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                phase++;
            }
            case 2 -> {
                if(mc.screen!=null||!status.active())break;
                if(click<TARGETS.length){
                    int expected=click==0?0:Math.min(5,Math.max(1,click-1));
                    if(status.residents()!=expected||ticks%8!=0)break;
                    var entity=entity(mc,VILLAGERS.get(TARGETS[click]));
                    if(entity==null)break;
                    if (!mc.player.isWithinEntityInteractionRange(entity, 0))
                        throw new IllegalStateException("Registration villager is outside click reach: " + TARGETS[click]);
                    use(mc,new EntityHitResult(entity));
                    click++;
                }else if(status.residents()==5){
                    if(!IndustryVisualCheck.captureReady("visual-resident-registration-continuous.png"))break;
                    phase++;
                }
            }
            case 3 -> {
                if(!status.active()||ticks%8!=0)break;
                var target=switch(cancel){
                    case 0 -> BlockHitResult.miss(mc.player.getEyePosition().add(0,2,0),Direction.UP,HOME.above(3));
                    case 1 -> new BlockHitResult(Vec3.atCenterOf(HOME),Direction.UP,HOME,false);
                    default -> entity(mc,pig)==null?null:new EntityHitResult(entity(mc,pig));
                };
                if(target==null)break;
                use(mc,target);
                phase++;
            }
            case 4 -> {
                if(status.active())break;
                if(mc.screen!=null||status.residents()!=5)throw new IllegalStateException("Registration cancellation changed the screen or residents");
                if(++cancel==3){
                    server(mc,RegistrationVisualCheck::open);
                    phase=9;
                    break;
                }
                server(mc,RegistrationVisualCheck::open);
                phase=1;
            }
            case 5 -> {
                if (!(mc.screen instanceof AnchorScreen screen) || !HOME.equals(screen.getMenu().getPos())
                        || screen.getMenu().containerId != status.menuId() || status.width() != 11
                        || screen.getMenu().getSize(mc.player) != 11) break;
                var lower = button(screen, "↓");
                var raise = button(screen, "↑");
                if (lower == null || raise == null || lower.active || !raise.active)
                    throw new IllegalStateException("Incorrect residential controls at minimum height");
                int edge = -1;
                for (int width = 3; width <= 15; width += 2) {
                    var option = button(screen, width + "×" + width);
                    if (option == null || option.getX() < edge) throw new IllegalStateException("Residential width buttons overlap");
                    edge = option.getX() + option.getWidth();
                }
                if (raise.getX() < edge || lower.getX() < raise.getX() + raise.getWidth() || lower.getX() + lower.getWidth() > screen.width)
                    throw new IllegalStateException("Residential height controls overlap");
                button(screen, "15×15").onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                phase++;
            }
            case 6 -> {
                if (!(mc.screen instanceof AnchorScreen screen) || screen.getMenu().getSize(mc.player)!=15
                        || screen.getMenu().getHeight()!=requestedHeight) break;
                var raise = button(screen, "↑");
                if (requestedHeight < ResidenceData.MAX_HEIGHT) {
                    if (raise==null || !raise.active) throw new IllegalStateException("Residential height increment disabled below maximum");
                    raise.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                    requestedHeight++;
                    break;
                }
                if (raise==null || raise.active) break;
                if (!IndustryVisualCheck.captureReady("visual-residential-dimensions-15x15x25.png")) break;
                button(screen, "11×11").onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                phase++;
            }
            case 7 -> {
                if (!(mc.screen instanceof AnchorScreen screen) || screen.getMenu().getSize(mc.player)!=11) break;
                if (screen.getMenu().getHeight()!=25) throw new IllegalStateException("Changing width reset the height");
                button(screen, "↓").onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                phase++;
            }
            case 8 -> {
                if (!(mc.screen instanceof AnchorScreen screen) || screen.getMenu().getHeight()!=24) break;
                if (!button(screen, "↑").active || screen.getMenu().getSize(mc.player)!=11)
                    throw new IllegalStateException("Decreasing height changed width or left the arrow inactive");
                System.out.println("RESIDENTIAL_DIMENSION_CONTROLS_PASSED");
                phase=1;
            }
            case 9 -> {
                if (!(mc.screen instanceof AnchorScreen screen) || screen.getMenu().getCount(mc.player)!=5) break;
                button(screen, "5×5").onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                shrinkClickTick=ticks;
                phase++;
            }
            case 10 -> {
                if (ticks-shrinkClickTick<10 || !(mc.screen instanceof AnchorScreen screen)) break;
                if (screen.getMenu().getSize(mc.player)!=11 || screen.getMenu().getCount(mc.player)!=5)
                    throw new IllegalStateException("Shrinking an occupied home changed dimensions or its residents");
                if (!IndustryVisualCheck.captureReady("visual-residential-width-rejected.png")) break;
                System.out.println("CONTINUOUS_RESIDENT_REGISTRATION_REAL_INPUT_PASSED");
                return true;
            }
            case 11 -> {
                if(!trackingResidents){
                    if(ticks%3==0)server(mc,player->trackingResidents=player.level().isPositionEntityTicking(HOME)
                        &&player.level().areEntitiesLoaded(new net.minecraft.world.level.ChunkPos(HOME).toLong()));
                    break;
                }
                server(mc,RegistrationVisualCheck::setup);
                phase=5;
            }
            default -> throw new IllegalStateException("Invalid registration visual phase");
        }
        return false;
    }

    private static Button button(AnchorScreen screen, String label) {
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(candidate -> candidate.getMessage().getString().equals(label)).findFirst().orElse(null);
    }

    private static net.minecraft.world.entity.Entity entity(Minecraft mc,UUID id){
        for(var actor:mc.level.entitiesForRendering())if(actor.getUUID().equals(id))return actor;
        return null;
    }

    private static void use(Minecraft mc,HitResult target){
        var original=mc.hitResult;
        try{
            mc.hitResult=target;
            var method=Minecraft.class.getDeclaredMethod("startUseItem");
            method.setAccessible(true);
            method.invoke(mc);
        }catch(ReflectiveOperationException error){
            throw new IllegalStateException("Could not exercise Minecraft's right-click handling",error);
        }finally{mc.hitResult=original;}
    }

    private static void setup(ServerPlayer player){
        var level=player.level();
        for(var cell:BlockPos.betweenClosed(HOME.offset(-4,0,-4),HOME.offset(4,0,4)))
            level.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(HOME,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        ((ResidentialAnchorBlockEntity)level.getBlockEntity(HOME)).setDimensions(11, 3);
        for(int index=0;index<6;index++){
            var villager=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            villager.setAge(0);villager.setNoAi(true);villager.setInvulnerable(true);
            villager.setPos(Vec3.atBottomCenterOf(HOME.offset(1+index%3,1,-1+index/3)));
            if(!level.addFreshEntity(villager)||level.getEntity(villager.getUUID())!=villager)
                throw new IllegalStateException("Registration villager was not tracked: "+index);
            VILLAGERS.add(villager.getUUID());
        }
        var other=net.minecraft.world.entity.EntityType.PIG.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        other.setNoAi(true);other.setPos(Vec3.atBottomCenterOf(HOME.west(2).above()));
        if(!level.addFreshEntity(other)||level.getEntity(other.getUUID())!=other)
            throw new IllegalStateException("Registration cancellation animal was not tracked");
        pig=other.getUUID();
        player.getInventory().setItem(player.getInventory().getSelectedSlot(),net.minecraft.world.item.ItemStack.EMPTY);
        open(player);
    }

    private static void open(ServerPlayer player){
        var level=player.level();
        var block=level.getBlockState(HOME);
        ForgeFixtures.useBlock(block, level, HOME, player, InteractionHand.MAIN_HAND,
            new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(HOME), Direction.UP, HOME, false));
    }

    private static void server(Minecraft mc,Consumer<ServerPlayer> action){
        var server=mc.getSingleplayerServer();
        var identity=mc.player.getUUID();
        server.execute(()->action.accept(server.getPlayerList().getPlayer(identity)));
    }

    static void restore(net.minecraft.server.level.ServerLevel level){
        var home=ResidenceData.get(level).home(level,HOME);
        if(home.residents.size()!=5 || home.size!=11 || home.height()!=24)
            throw new IllegalStateException("Continuous registrations did not survive the second JVM");
        System.out.println("CONTINUOUS_RESIDENT_REGISTRATION_RESTART_PASSED");
    }
}
