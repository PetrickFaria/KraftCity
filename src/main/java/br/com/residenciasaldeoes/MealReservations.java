package br.com.residenciasaldeoes;

import br.com.residenciasaldeoes.data.ResidenceData;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** One server-thread reservation per resident, including residents waiting for food. */
final class MealReservations {
    private static final int MAX_TICKS_WITHOUT_PROGRESS=160;

    static final class Ticket {
        final UUID resident;
        final BlockPos home;
        final long requested;
        private final Queue queue;
        BlockPos plate;
        BlockPos position;
        private Vec3 progressPosition;
        private long lastProgress;

        Ticket(Queue queue,UUID resident,BlockPos home,long requested){
            this.queue=queue;
            this.resident=resident;
            this.home=home;
            this.requested=requested;
        }

        void use(BlockPos plate,BlockPos position){
            if(!Objects.equals(this.plate,plate)||!Objects.equals(this.position,position))progressPosition=null;
            this.plate=plate;
            if(Objects.equals(this.position,position))return;
            queue.unindex(this);
            this.position=position==null?null:position.immutable();
            if(this.position!=null&&queue.tickets.get(resident)==this)
                queue.positions.computeIfAbsent(column(this.position),key->new ArrayList<>()).add(this);
        }

        boolean makingProgress(Villager diner,long now){
            if(progressPosition==null||diner.distanceToSqr(progressPosition)>.49)recordProgress(diner,now);
            return now-lastProgress<MAX_TICKS_WITHOUT_PROGRESS;
        }

        void recordProgress(Villager diner,long now){
            progressPosition=diner.position();
            lastProgress=now;
        }
    }

    private static final class Queue {
        final Map<UUID,Ticket> tickets=new HashMap<>();
        // Pathfinding probes many cells for each reservation. Index horizontal columns
        // and keep the one-block vertical exclusion for half-height seats and stairs.
        final Long2ObjectOpenHashMap<ArrayList<Ticket>> positions=new Long2ObjectOpenHashMap<>();
        long lastRequest;
        long lastPruned=Long.MIN_VALUE;

        void unindex(Ticket ticket){
            if(ticket==null||ticket.position==null)return;
            long key=column(ticket.position);
            var entries=positions.get(key);
            if(entries!=null&&entries.remove(ticket)&&entries.isEmpty())positions.remove(key);
        }
    }
    private static final Map<ServerLevel,Queue> LEVELS=new WeakHashMap<>();

    private MealReservations() {}

    private static long column(BlockPos position){
        return ChunkPos.asLong(position.getX(),position.getZ());
    }

    private static Queue live(ServerLevel level){
        var queue=LEVELS.get(level);
        long now=level.getGameTime();
        if(queue==null||queue.lastPruned==now)return queue;
        queue.lastPruned=now;
        var residences=ResidenceData.get(level);
        queue.tickets.values().removeIf(ticket->{
            var home=residences.owner(ticket.resident);
            boolean expired=home==null||!home.dimension.equals(level.dimension())||!ticket.home.equals(home.pos)
                ||!(level.getEntity(ticket.resident) instanceof Villager resident)||!resident.isAlive()
                ||resident.isRemoved()||resident.isSleeping()||resident.isNoAi()||!ResidentialMeals.eating(resident);
            if(expired)queue.unindex(ticket);
            return expired;
        });
        return queue;
    }

    static Ticket current(ServerLevel level,Villager resident){
        var queue=live(level);
        return queue==null?null:queue.tickets.get(resident.getUUID());
    }

    static Ticket request(ServerLevel level,Villager resident,BlockPos home,CompoundTag task){
        var queue=LEVELS.computeIfAbsent(level,ignored->new Queue());
        long order=task.contains("requested")?task.getLongOr("requested", 0L)
                :Math.max(queue.lastRequest+1,level.getGameTime()*1024);
        queue.lastRequest=Math.max(queue.lastRequest,order);
        task.putLong("requested",order);
        var ticket=new Ticket(queue,resident.getUUID(),home,order);
        queue.unindex(queue.tickets.put(ticket.resident,ticket));
        return ticket;
    }

    static void release(ServerLevel level,Villager resident){
        var queue=LEVELS.get(level);
        if(queue!=null)queue.unindex(queue.tickets.remove(resident.getUUID()));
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
        if(queue==null)return false;
        var entries=queue.positions.get(column(pos));
        if(entries==null)return false;
        for(int index=0;index<entries.size();index++){
            var ticket=entries.get(index);
            if(!ticket.resident.equals(resident.getUUID())&&Math.abs(ticket.position.getY()-pos.getY())<=1)return true;
        }
        return false;
    }
}
