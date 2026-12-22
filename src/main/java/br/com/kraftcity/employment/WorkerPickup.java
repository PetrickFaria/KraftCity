package br.com.kraftcity.employment;

import br.com.kraftcity.compat.BlockInteraction;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.TreeSet;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="residenciasaldeoes")
public final class WorkerPickup {
    private static final String KEY="KraftCityPickupItems";
    private static final double REACH=5;

    private WorkerPickup(){}

    public static boolean allows(Villager worker,ItemStack stack){
        var id=net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem());
        return !stack.isEmpty()&&id!=null&&worker.getPersistentData().getCompoundOrEmpty(KEY).getBooleanOr(id.toString(), false);
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event){
        event.getDispatcher().register(Commands.literal("kraftcity").then(Commands.literal("coleta")
            .executes(context->help(context.getSource()))
            .then(Commands.literal("ajuda").executes(context->help(context.getSource())))
            .then(Commands.literal("adicionar").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS)).executes(context->run(context.getSource(),"adicionar")))
            .then(Commands.literal("remover").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS)).executes(context->run(context.getSource(),"remover")))
            .then(Commands.literal("listar").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS)).executes(context->run(context.getSource(),"listar")))
            .then(Commands.literal("limpar").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("confirmar").executes(context->run(context.getSource(),"limpar"))))));
    }

    private static int help(CommandSourceStack source){
        source.sendSuccess(() -> Component.literal("Operador: mire num trabalhador contratado a até 5 blocos. "
            +"Use /kraftcity coleta adicionar ou remover com o item na mão principal. "
            +"Use listar para consultar e limpar confirmar para apagar os cadastros personalizados."),false);
        return 1;
    }

    private static int run(CommandSourceStack source,String action) throws CommandSyntaxException {
        var player=source.getPlayerOrException();
        var level=player.level();
        var eye=player.getEyePosition();
        var ray=eye.add(player.getLookAngle().scale(REACH));
        var block=level.clip(new ClipContext(eye,ray,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player));
        var end=block.getLocation();
        var hit=ProjectileUtil.getEntityHitResult(player,eye,end,player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1),
            entity->!entity.isSpectator()&&entity.isPickable(), REACH * REACH);
        if(hit==null||!(hit.getEntity() instanceof Villager worker)||!worker.isAlive())
            return fail(source,"Mire em um trabalhador contratado a até 5 blocos.");
        var post=EmploymentData.get(level).assigned(worker.getUUID());
        if(post==null||!post.active||post.profession==null||post.sector==Profession.Sector.BUILDER||!post.at(level,post.pos)||!level.hasChunkAt(post.pos)
                ||!(level.getBlockEntity(post.pos) instanceof WorkBlockEntity entity)||!post.id.equals(entity.identity())
                ||!player.mayBuild()||player.isSpectator()||!level.mayInteract(player,post.pos)
                ||!level.mayInteract(player,worker.blockPosition()))
            return fail(source,"O trabalhador precisa de um posto ativo e autorizado.");
        boolean canInteract = BlockInteraction.canUseBlock(player,InteractionHand.MAIN_HAND,post.pos,
            new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(post.pos),net.minecraft.core.Direction.UP,post.pos,false));
        if(!canInteract)
            return fail(source,"A proteção do posto bloqueou a operação.");

        var data=worker.getPersistentData();
        var items=data.getCompoundOrEmpty(KEY);
        if(action.equals("listar")){
            source.sendSuccess(() -> Component.literal(items.isEmpty()?"Nenhum item personalizado.":String.join(", ",new TreeSet<>(items.keySet()))),false);
            return 1;
        }
        if(action.equals("limpar")){
            data.remove(KEY);
            source.sendSuccess(() -> Component.literal("Permissões personalizadas removidas."),false);
            return 1;
        }
        var stack=player.getMainHandItem();
        if(stack.isEmpty())return fail(source,"Segure o item na mão principal.");
        var id=net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem()).toString();
        if(action.equals("adicionar")){
            if(items.size()>=128&&!items.contains(id))return fail(source,"Limite de 128 itens personalizados atingido.");
            items.putBoolean(id,true);
        }else items.remove(id);
        data.put(KEY,items);
        source.sendSuccess(() -> Component.literal((action.equals("adicionar")?"Cadastrado: ":"Removido: ")+id
            +" · "+worker.getName().getString()),false);
        return 1;
    }

    private static int fail(CommandSourceStack source,String message){
        source.sendFailure(Component.literal(message));
        return 0;
    }
}
