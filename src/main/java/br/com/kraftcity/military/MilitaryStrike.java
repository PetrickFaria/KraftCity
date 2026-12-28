package br.com.kraftcity.military;

import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;

/** Mirrors a completed server attack attempt for renderers that do not advance the vanilla player swing. */
public final class MilitaryStrike {
    public static final byte MAIN_HAND = 104;
    public static final int DURATION = 8;

    private MilitaryStrike() {}

    static void swing(ServerLevel level, Villager soldier) {
        soldier.swing(InteractionHand.MAIN_HAND);
        level.broadcastEntityEvent(soldier, MAIN_HAND);
    }

    static void lance(Villager soldier, LivingEntity target) {
        soldier.swing(InteractionHand.MAIN_HAND);
        var origin = soldier.position().add(0,soldier.getEyeHeight()-.34,0);
        var direction = target.getBoundingBox().getCenter().subtract(origin);
        float pitch = Mth.clamp((float)Math.atan2(-direction.y,Math.max(.25,direction.horizontalDistance())), -.58F, 1.08F);
        PacketDistributor.sendToPlayersTrackingEntity(soldier,new Aim(soldier.getId(),soldier.getUUID(),pitch));
    }

    record Aim(int entity, UUID identity, float pitch) implements CustomPacketPayload {
        static final Type<Aim> TYPE = new Type<>(Identifier.fromNamespaceAndPath("residenciasaldeoes","military/strike"));

        @Override public Type<Aim> type() { return TYPE; }

        void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(entity);
            buffer.writeUUID(identity);
            buffer.writeFloat(pitch);
        }

        static Aim decode(FriendlyByteBuf buffer) {
            return new Aim(buffer.readVarInt(),buffer.readUUID(),buffer.readFloat());
        }

        void handle(IPayloadContext context) {
            if (context.player().level().getEntity(entity) instanceof Villager soldier
                    && identity.equals(soldier.getUUID()))
                ((Visual)soldier).kraftcity$startAimedStrike(pitch);
        }
    }

    public interface Visual {
        void kraftcity$startAimedStrike(float pitch);
        float kraftcity$militaryStrikePitch();
        float kraftcity$militaryStrikeAge(float partialTick);
    }
}
