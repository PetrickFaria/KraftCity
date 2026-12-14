package br.com.residenciasaldeoes;

import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;

/** One server-thread reservation per resident, including residents waiting for food. */
final class MealReservations {
    static final class Ticket {
        final UUID resident;
        final BlockPos home;
        final long requested;
        BlockPos plate;
        BlockPos position;

        Ticket(UUID resident,BlockPos home,long requested){
            this.resident=resident;
            this.home=home;
            this.requested=requested;
        }

        void use(BlockPos plate,BlockPos position){
            this.plate=plate;
            this.position=position;
        }
    }

    private static final class Queue {
        final Map<UUID,Ticket> tickets=new HashMap<>();
        long lastRequest;
        long lastPruned=Long.MIN_VALUE;
    }
    private static final Map<ServerLevel,Queue> LEVELS=new WeakHashMap<>();

    private MealReservations() {}

    private static Queue live(ServerLevel level){
        var queue=LEVELS.get(level);
        long now=level.getGameTime();
        if(queue==null||queue.lastPruned==now)return queue;
        queue.lastPruned=now;
        var residences=ResidenceData.get(level);
        queue.tickets.values().removeIf(ticket->{
            var home=residences.owner(ticket.resident);
            return home==null||!home.dimension.equals(level.dimension())||!ticket.home.equals(home.pos)
                ||!(level.getEntity(ticket.resident) instanceof Villager resident)||!resident.isAlive()
                ||resident.isRemoved()||resident.isSleeping()||resident.isNoAi()||!ResidentialMeals.eating(resident);
        });
        return queue;
    }

    static Ticket current(ServerLevel level,Villager resident){
        var queue=live(level);
        return queue==null?null:queue.tickets.get(resident.getUUID());
    }

    static Ticket request(ServerLevel level,Villager resident,BlockPos home,CompoundTag task){
        var queue=LEVELS.computeIfAbsent(level,ignored->new Queue());
        long order=task.contains("requested")?task.getLong("requested")
                :Math.max(queue.lastRequest+1,level.getGameTime()*1024);
        queue.lastRequest=Math.max(queue.lastRequest,order);
        task.putLong("requested",order);
        var ticket=new Ticket(resident.getUUID(),home,order);
        queue.tickets.put(ticket.resident,ticket);
        return ticket;
    }

    static void release(ServerLevel level,Villager resident){
        var queue=LEVELS.get(level);
        if(queue!=null)queue.tickets.remove(resident.getUUID());
    }

    static boolean hasPriority(ServerLevel level,Ticket request){
        var queue=live(level);
        return queue==null||queue.tickets.values().stream().noneMatch(other->
                other!=request&&other.plate==null&&other.home.equals(request.home)
                &&(other.requested<request.requested||other.requested==request.requested&&other.resident.compareTo(request.resident)<0));
    }

    static Ticket diner(ServerLevel level,BlockPos plate){
        var queue=live(level);
        if(queue!=null)for(var ticket:queue.tickets.values())if(plate.equals(ticket.plate))return ticket;
        return null;
    }

    static boolean positionTaken(ServerLevel level,Villager resident,BlockPos pos){
        var queue=live(level);
        if(queue!=null)for(var ticket:queue.tickets.values()){
            if(!ticket.resident.equals(resident.getUUID())&&ticket.position!=null
                    &&ticket.position.getX()==pos.getX()&&ticket.position.getZ()==pos.getZ()
                    &&Math.abs(ticket.position.getY()-pos.getY())<=1)return true;
        }
        return false;
    }
}
