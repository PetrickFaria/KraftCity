package br.com.kraftcity.employment.client;

import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.military.MilitaryStrike;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.client.model.geom.ModelPart;

public final class WorkerPose {
    private record Activity(Profession profession,boolean working,boolean producing,boolean floating,ItemStack stowed,String militaryLabel,long expires) {}
    private static final Map<Villager,Activity> ACTIVE=new WeakHashMap<>();
    private record SwimTilt(int tick, float previous, float angle) {}
    private static final Map<Villager,SwimTilt> SWIM_TILT=new WeakHashMap<>();

    public static void receive(int id,UUID identity,boolean farmer,boolean working,ItemStack stowed){
        receive(id,identity,farmer?Profession.FARMER:null,working,stowed);
    }

    public static void receive(int id,UUID identity,Profession profession,boolean working,ItemStack stowed){
        receive(id,identity,profession,working,false,stowed);
    }

    public static void receive(int id,UUID identity,Profession profession,boolean working,boolean producing,ItemStack stowed){
        receive(id,identity,profession,working,producing,false,stowed);
    }

    public static void receive(int id,UUID identity,Profession profession,boolean working,boolean producing,boolean floating,ItemStack stowed){
        receive(id, identity, profession, working, producing, floating, stowed, "");
    }

    public static void receive(int id, UUID identity, Profession profession, boolean working, boolean producing,
                               boolean floating, ItemStack stowed, String militaryLabel) {
        var level=Minecraft.getInstance().level;
        if(level!=null&&level.getEntity(id) instanceof Villager worker&&identity.equals(worker.getUUID()))
            ACTIVE.put(worker,new Activity(profession,working,producing,floating,stowed,militaryLabel,level.getGameTime()+18));
    }

    public static boolean active(Entity entity){
        if(!(entity instanceof Villager worker)||worker.isSleeping()||worker.isPassenger()&&!mountedKnight(worker))return false;
        var state=current(worker);
        return state!=null&&state.working;
    }

    public static boolean mountedKnight(Villager worker) {
        var pose = current(worker);
        return worker.getVehicle() instanceof net.minecraft.world.entity.animal.equine.Horse
                && pose != null && pose.profession() == Profession.SOLDIER
                && pose.militaryLabel().equals(br.com.kraftcity.military.MilitaryRole.KNIGHT.label);
    }

    public static boolean usesWorkArms(Villager worker) {
        if (mountedKnight(worker) || soldier(worker) && strikeAge(worker, 0) >= 0) return true;
        return active(worker) && (profession(worker) != Profession.AQUARIST
                || worker.isInWater() && (aquaristSwimming(worker) || aquaristFloating(worker)));
    }

    private static Activity current(Villager worker){
        var state=ACTIVE.get(worker);
        return state!=null&&state.expires>=worker.level().getGameTime()?state:null;
    }

    public static String professionLabel(Villager worker, Profession profession) {
        var state = current(worker);
        return profession == Profession.SOLDIER && state != null && !state.militaryLabel().isEmpty()
                ? state.militaryLabel() : profession.label;
    }

    public static ItemStack stowed(Villager worker){
        var state=current(worker);
        return state!=null&&!state.working&&!mountedKnight(worker)?state.stowed:ItemStack.EMPTY;
    }

    public static float action(Villager worker,float age){
        var activity=ACTIVE.get(worker);
        if(activity!=null&&activity.profession==Profession.LUMBERJACK&&!chopping(worker))return 0;
        if(activity==null)return 0;
        return switch(activity.profession){
            case FARMER,BEEKEEPER,LUMBERJACK,MINER,FISHERMAN ->
                Mth.sin(Mth.PI*Math.clamp(worker.getAttackAnim(age-worker.tickCount),0,1));
            default -> 0;
        };
    }

    public static void produce(Villager worker,ModelPart right,ModelPart left,float age){
        var activity=current(worker);
        if(activity==null||!activity.producing)return;
        float phase=Mth.sin(age*.32F);
        switch(activity.profession){
            case BAKER -> {
                right.xRot=-1.02F+.24F*phase;
                left.xRot=-1.02F-.24F*phase;
            }
            case CONFECTIONER -> {
                right.xRot=-1.15F+.32F*phase;
                right.yRot=.16F*Mth.cos(age*.32F);
                left.xRot=-.78F-.16F*phase;
            }
            case GRILL_COOK -> {
                right.xRot=-.94F+.32F*phase;
                left.xRot=0;
            }
        }
    }

    public static float rightArmPitch(Villager worker,float age,float walking,float action){
        if(br.com.kraftcity.industry.client.FishingLines.casting(worker)){
            float tug=br.com.kraftcity.industry.client.FishingLines.biting(worker)?Mth.sin(age*1.4F)*.13F:0;
            return br.com.kraftcity.industry.FishermanWork.STEADY_ARM_PITCH+tug;
        }
        if(profession(worker)!=Profession.LUMBERJACK)return walking-1.1F*action;
        if(!chopping(worker)||worker.isSleeping()||!worker.swinging)return walking;
        float phase=Math.clamp(worker.getAttackAnim(age-worker.tickCount),0,1);
        if(phase<.35F)return Mth.lerp(phase/.35F,walking,-2.7F);
        if(phase<.7F)return Mth.lerp((phase-.35F)/.35F,-2.7F,.15F);
        return Mth.lerp((phase-.7F)/.3F,.15F,walking);
    }

    private static boolean chopping(Villager worker){
        var metadata = br.com.kraftcity.persistence.ItemMetadata.copy(worker.getMainHandItem());
        return metadata != null && metadata.getBooleanOr(br.com.kraftcity.industry.LumberjackWork.CHOPPING_AXE, false);
    }

    public static boolean soldier(Villager worker){
        var state=current(worker);
        return state!=null&&state.profession==Profession.SOLDIER;
    }

    public static Profession profession(Villager worker){
        var state=current(worker);
        return state==null?null:state.profession;
    }

    public static boolean aquaristSwimming(Villager worker) {
        var state = current(worker);
        return state != null && state.profession == Profession.AQUARIST && state.working && state.producing;
    }

    public static boolean aquaristFloating(Villager worker) {
        var state = current(worker);
        return state != null && state.profession == Profession.AQUARIST && state.working && state.floating;
    }

    public static void aquaristArms(Villager worker, ModelPart right, ModelPart left, float age) {
        boolean floating = aquaristFloating(worker);
        float phase = age * .23F;
        float stroke = aquaristSwimming(worker) || floating ? .35F * Mth.sin(phase) : 0;
        float pitch = floating ? -.52F : 0;
        right.xRot = pitch + stroke;
        left.xRot = pitch - stroke;
        float spread = floating ? .18F + .08F * Mth.cos(phase) : 0;
        right.zRot = spread;
        left.zRot = -spread;
        right.yRot = left.yRot = 0;
    }

    public static float aquaristTilt(Villager worker, float partialTick) {
        if (profession(worker) != Profession.AQUARIST || worker.isSleeping() || worker.isPassenger()) return 0;
        var last = SWIM_TILT.get(worker);
        if (last == null || last.tick != worker.tickCount) {
            float target = 0;
            if (aquaristSwimming(worker) && worker.isInWater()) {
                double horizontal = Math.hypot(worker.getX() - worker.xo, worker.getZ() - worker.zo);
                double vertical = worker.getY() - worker.yo;
                float forward = (float) Math.clamp((horizontal - .012) / .11, 0, 1);
                float climb = (float) Math.clamp(vertical / .14, -1, 1);
                target = -63 * forward + climb * (12 + 11 * forward);
            }
            float previous = last == null || worker.tickCount - last.tick > 5 ? 0 : last.angle;
            last = new SwimTilt(worker.tickCount, previous, Mth.approach(previous, target, 14));
            SWIM_TILT.put(worker, last);
        }
        return Mth.lerp(partialTick, last.previous, last.angle);
    }

    public static void militaryArms(Villager worker, ModelPart right, ModelPart left, float age) {
        boolean mounted = mountedKnight(worker);
        var main = worker.getMainHandItem();
        var offhand = worker.getOffhandItem();
        boolean spear = main.is(net.minecraft.tags.ItemTags.SPEARS);
        boolean sword = main.is(net.minecraft.tags.ItemTags.SWORDS)
                || main.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SWORD_SWEEP);
        if (mounted) {
            var horse = (net.minecraft.world.entity.animal.equine.Horse) worker.getVehicle();
            float rear = horse.getStandAnim(Mth.clamp(age - worker.tickCount, 0, 1));
            boolean shield = offhand.has(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS);
            boolean guarding = shield && worker.isUsingItem() && worker.getUsedItemHand() == InteractionHand.OFF_HAND;
            right.xRot = spear ? -1.43F : -.73F - .34F * rear;
            right.yRot = spear ? -.05F : .10F;
            right.zRot = .06F;
            left.xRot = guarding ? -1.32F - .12F * rear : shield ? -.98F - .12F * rear : -.73F - .34F * rear;
            left.yRot = guarding ? .48F : shield ? .25F : -.10F;
            left.zRot = -.06F;
        }
        float swing = strikeAge(worker, age - worker.tickCount);
        if (!soldier(worker) || swing < 0 || !(spear || sword || !mounted)) return;
        float progress = swing / MilitaryStrike.DURATION;
        float ready = mounted ? right.xRot : sword ? -.30F : 0;
        if (spear) {
            float pitch = ((MilitaryStrike.Visual)worker).kraftcity$militaryStrikePitch();
            right.xRot = strike(progress, ready, -.90F, mounted ? -1.60F + pitch : -1.82F);
            right.yRot = -.12F * Mth.sin(progress * Mth.PI);
        } else {
            right.xRot = strike(progress, ready, sword ? -2.43F : -.85F, sword ? -.42F : -1.52F);
            right.yRot = strike(progress, 0, -.28F, .22F);
        }
    }

    public static void ridingLegs(ModelPart right, ModelPart left, float rear) {
        right.xRot -= .30F * rear;
        left.xRot -= .30F * rear;
        right.zRot += .15F * rear;
        left.zRot -= .15F * rear;
    }

    public static float mountedSpearWrist(Villager worker, float armPitch, float age) {
        float idle = 65 * Mth.DEG_TO_RAD;
        float strike = strikeAge(worker, age-worker.tickCount);
        if (strike<0) return idle;
        float progress = strike/MilitaryStrike.DURATION;
        float extension = Mth.clamp(Math.min((progress-.24F)/.20F,(.86F-progress)/.22F),0,1);
        float pitch = ((MilitaryStrike.Visual)worker).kraftcity$militaryStrikePitch();
        // The native third-person spear points along its local Y axis after its item transform.
        // Account for the arm pitch and the hand's quarter turn before aiming the shaft.
        return Mth.lerp(extension,idle,pitch-armPitch);
    }

    public static float strikeAge(Villager worker, float partialTick) {
        return ((MilitaryStrike.Visual) worker).kraftcity$militaryStrikeAge(Mth.clamp(partialTick, 0, 1));
    }

    private static float strike(float progress, float idle, float windup, float impact) {
        if (progress < .33F) return Mth.lerp(progress / .33F, idle, windup);
        if (progress < .58F) return Mth.lerp((progress - .33F) / .25F, windup, impact);
        return Mth.lerp((progress - .58F) / .42F, impact, idle);
    }

    public static void aim(Villager worker,ModelPart right,ModelPart left){
        if(!soldier(worker)||mountedKnight(worker))return;
        var held=worker.getMainHandItem();
        if(worker.swinging && (held.is(net.minecraft.tags.ItemTags.SWORDS) || held.is(net.minecraft.tags.ItemTags.SPEARS)
                || held.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SWORD_SWEEP) || held.isEmpty()))return;
        right.yRot=left.yRot=0;
        if(worker.isUsingItem()&&worker.getUsedItemHand()==InteractionHand.OFF_HAND){
            left.xRot=-1.15F;
            left.yRot=.4F;
            return;
        }
        var item=worker.getMainHandItem();
        boolean bow=item.getItem() instanceof BowItem;
        boolean crossbow=item.getItem() instanceof CrossbowItem;
        float yaw=Math.clamp(Mth.wrapDegrees(worker.getYHeadRot()-worker.yBodyRot),-50,50)*Mth.DEG_TO_RAD;
        float pitch=worker.getXRot()*Mth.DEG_TO_RAD;
        if(crossbow&&(worker.isUsingItem()||CrossbowItem.isCharged(item))){
            int duration=CrossbowItem.getChargeDuration(item, worker);
            if(worker.isUsingItem()&&worker.getTicksUsingItem()<duration-4){
                net.minecraft.client.model.AnimationUtils.animateCrossbowCharge(right,left,duration,worker.getTicksUsingItem(),true);
            }else{
                var head=new ModelPart(java.util.List.of(),java.util.Map.of());
                head.xRot=pitch;head.yRot=yaw;
                net.minecraft.client.model.AnimationUtils.animateCrossbowHold(right,left,head,true);
            }
        }else if(bow&&worker.isUsingItem()){
            float draw=Math.clamp(worker.getTicksUsingItem()/20F,0,1);
            right.xRot=-Mth.HALF_PI+pitch;
            left.xRot=right.xRot;
            right.yRot=yaw-.15F-.25F*(1-draw);
            left.yRot=yaw+.45F;
        }
    }

    public static float walking(float stride,float amount){
        return Mth.cos(stride*.6662F)*Math.clamp(amount,0,1);
    }

    private WorkerPose(){}
}
