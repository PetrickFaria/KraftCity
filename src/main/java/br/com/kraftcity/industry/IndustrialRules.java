package br.com.kraftcity.industry;

import br.com.kraftcity.employment.*;
import br.com.kraftcity.workforce.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;

public final class IndustrialRules {
    public static final int FARMER_XP_PER_LEVEL=25;
    public static final int MAX_LEVEL=5;

    public static int farmerXpIntoLevel(int level,long xp){
        if(level>=MAX_LEVEL)return FARMER_XP_PER_LEVEL;
        long earned=xp-(long)(Math.max(1,level)-1)*FARMER_XP_PER_LEVEL;
        return (int)Math.min(FARMER_XP_PER_LEVEL,Math.max(0,earned));
    }

    public static int farmerXpBarWidth(int level,long xp,int width){
        return farmerXpIntoLevel(level,xp)*width/FARMER_XP_PER_LEVEL;
    }
    public static int level(ServerLevel l,EmploymentData.Station s){return s.worker==null||s.profession==null?1:Math.min(5,Math.max(1,WorkforceData.get(l).progress(s.worker,s.profession.id()).level()));}
    public static int maximumSize(int level){return 3+2*Math.min(5,Math.max(1,level));}
    public static boolean centeredArea(Profession profession){return profession==Profession.LUMBERJACK||profession==Profession.COLLECTOR;}
    public static boolean husbandry(Profession profession){
        return profession==Profession.BUTCHER||profession==Profession.SHEPHERD||profession==Profession.BREEDER||profession==Profession.WOLF_TRAINER;
    }
    public static int minimumSize(Profession profession){return profession==Profession.COLLECTOR?collectorWidth(0):centeredArea(profession)?15:profession==Profession.BEEKEEPER?11:husbandry(profession)?7:5;}
    public static int maximumSize(Profession profession,int level){
        return profession==Profession.COLLECTOR?collectorWidth(Math.min(5,Math.max(1,level))-1):centeredArea(profession)?lumberjackWidth(Math.min(5,Math.max(1,level))-1):maximumSize(level)+(minimumSize(profession)-5);
    }
    public static final int BUTCHER_HEIGHT=5;
    public static net.minecraft.world.phys.AABB butcherBounds(net.minecraft.core.BlockPos post,int width){
        int r=width/2;
        return new net.minecraft.world.phys.AABB(post.offset(-r,1,-r),post.offset(r+1,1+BUTCHER_HEIGHT,r+1));
    }
    public static int butcherCapacity(int level){return 1+Math.max(1,Math.min(5,level));}
    public static final int APIARY_HEIGHT=7;
    public static net.minecraft.world.phys.AABB apiaryBounds(net.minecraft.core.BlockPos post,int width){
        int radius=width/2;
        return new net.minecraft.world.phys.AABB(post.offset(-radius,1,-radius),
            post.offset(radius+1,APIARY_HEIGHT+1,radius+1));
    }
    public static final int LUMBERJACK_BELOW=5;
    public static final int LUMBERJACK_ABOVE=15;
    public static final int LUMBERJACK_HEIGHT=LUMBERJACK_BELOW+LUMBERJACK_ABOVE+1;
    public static final int COLLECTOR_HEIGHT=15;
    private static final int[] COLLECTOR_WIDTHS={25,55,75,100,125};
    public static int collectorWidth(int option){return COLLECTOR_WIDTHS[option];}
    public static int collectorOption(int width){
        for(int option=0;option<COLLECTOR_WIDTHS.length;option++)
            if(collectorWidth(option)==width)return option;
        return -1;
    }
    private static boolean validCollectorWidth(int width,int max){
        return width<=max&&collectorOption(width)>=0;
    }
    public static int husbandryCapacity(int width){
        return Math.max(2,Math.min(6,(width-3)/2));
    }
    public static int husbandryCapacity(ServerLevel level,EmploymentData.Station station){
        int pending=station.industry.getInt("husbandry_pending_width");
        return husbandryCapacity(pending>=7?pending:size(level,station));
    }
    public static int lumberjackWidth(int option){return 15+10*option;}
    public static int lumberjackOption(int width){return (width-15)/10;}
    private static boolean validLumberjackWidth(int width,int max){return width>=15&&width<=max&&(width-15)%10==0;}
    public static void setLumberjackWidth(EmploymentData.Station s,int width){
        s.industry.putInt("lumberjack_width",width);
        s.industry.remove("size");
        s.setChanged();
    }
    public static int size(ServerLevel l,EmploymentData.Station s){
        if(s.sector==Profession.Sector.COMMERCIAL)return br.com.kraftcity.commerce.BakerWork.AREA_SIZE;
        if(s.profession==Profession.FISHERMAN)return 5;
        if(s.profession==Profession.AQUARIST)return 3;
        if(s.profession==Profession.MINER)return 7;
        int max=maximumSize(s.profession,level(l,s));
        int selected=s.industry.getInt("size");
        if(s.profession==Profession.LUMBERJACK){
            if(!s.industry.contains("lumberjack_width")){
                int option=selected>=5&&selected<=25&&selected%5==0?selected/5-1:0;
                setLumberjackWidth(s,lumberjackWidth(option));
            }
            int width=s.industry.getInt("lumberjack_width");
            return validLumberjackWidth(width,s.worker==null?lumberjackWidth(4):max)?width:lumberjackWidth(0);
        }
        if(s.profession==Profession.COLLECTOR){
            int width=collectorOption(selected)>=0?selected:selected>=55?collectorWidth(1):collectorWidth(0);
            if(s.worker!=null)width=Math.min(width,max);
            if(width!=selected){s.industry.putInt("size",width);s.setChanged();}
            return width;
        }
        if(s.profession==Profession.BEEKEEPER){
            if(!s.industry.contains("apiary_width")){
                int migrated=selected>=7&&validSize(selected,15)?selected+4:minimumSize(s.profession);
                setApiaryWidth(s,migrated);
            }
            int width=s.industry.getInt("apiary_width");
            return width>=minimumSize(s.profession)&&validSize(width,19)?width:minimumSize(s.profession);
        }
        if(husbandry(s.profession)){
            if(!s.industry.contains("butcher_width")){
                int legacyMax=s.profession==Profession.WOLF_TRAINER?15:13;
                s.industry.putInt("butcher_width",validSize(selected,legacyMax)?Math.max(7,selected):7);
                s.setChanged();
            }
            int saved=s.industry.getInt("butcher_width");
            int limit=s.worker==null?15:max;
            int width=validSize(saved,15)?Math.max(7,Math.min(limit,saved)):7;
            if(saved!=width){
                s.industry.putInt("butcher_width",width);
                s.setChanged();
            }
            return width;
        }
        if(s.profession==Profession.FARMER){
            if(validSize(selected,13))return selected;
            int legacy=s.industry.getInt("zigzag_size");
            selected=validSize(legacy,13)?legacy:max;
            s.industry.putInt("size",selected);
            s.setChanged();
            return selected;
        }
        return level(l,s)==5&&validSize(selected,max)?selected:max;
    }
    public static void setApiaryWidth(EmploymentData.Station s,int width){
        s.industry.putInt("apiary_width",width);
        s.industry.remove("size");
        s.setChanged();
    }
    private static boolean validSize(int size,int max){return size>=5&&size<=max&&size%2==1;}
    public static boolean selectSize(ServerLevel l,EmploymentData.Station s,int size){
        if(s.sector==Profession.Sector.COMMERCIAL||s.profession==Profession.AQUARIST)return false;
        int max=maximumSize(s.profession,level(l,s));
        if(s.profession==Profession.LUMBERJACK){
            if(!validLumberjackWidth(size,max))return false;
            setLumberjackWidth(s,size);return true;
        }
        if(s.profession==Profession.COLLECTOR&&!validCollectorWidth(size,max))return false;
        if(s.profession!=Profession.COLLECTOR&&(size<minimumSize(s.profession)||!validSize(size,max)||s.profession!=Profession.FARMER&&s.profession!=Profession.BEEKEEPER&&!husbandry(s.profession)&&level(l,s)<5&&size!=max))return false;
        if(s.profession==Profession.WOLF_TRAINER){
            s.industry.remove("husbandry_pending_width");
            s.industry.remove("husbandry_previous_radius");
            s.industry.putInt("butcher_width",size);
            s.setChanged();
            return true;
        }
        if(husbandry(s.profession)&&size<size(l,s)&&!ButcherWork.canReduce(l,s,butcherBounds(s.pos,size))){
            HerdQuotas.fit(s,husbandryCapacity(size));
            s.industry.putInt("husbandry_pending_width",size);
            s.setChanged();
            if(s.worker!=null)IndustrialWork.alert(l,s,"husbandry_resize",ButcherFence.builds(s.profession)
                ?"Redução pendente. Conduza os animais registrados à nova área antes de fechar o cercado."
                :"Redução pendente. Conduza os animais registrados à nova área de trabalho.");
            return false;
        }
        if(husbandry(s.profession)){
            HerdQuotas.fit(s,husbandryCapacity(size));
            int previous=size(l,s);
            if(ButcherFence.builds(s.profession)&&previous!=size&&!s.industry.contains("husbandry_previous_radius"))
                s.industry.putInt("husbandry_previous_radius",previous/2+1);
            s.industry.remove("husbandry_pending_width");
        }
        if(s.profession==Profession.BEEKEEPER)setApiaryWidth(s,size);
        else s.industry.putInt(husbandry(s.profession)?"butcher_width":"size",size);
        s.industry.remove("cursor");s.setChanged();return true;
    }
    public static int capacity(int level){return 2*Math.min(5,Math.max(1,level));}
    /** A completed action is one unit; cumulative thresholds are 25/50/75/100. */
    public static void progress(ServerLevel l,EmploymentData.Station s){
        if(s.worker==null||s.profession==null)return;if(s.profession==Profession.FARMER)size(l,s);var data=WorkforceData.get(l);var old=data.progress(s.worker,s.profession.id());
        long xp=old.xp()+1;int step=s.profession==Profession.FARMER||s.profession==Profession.SHEPHERD||s.profession==Profession.BEEKEEPER||s.profession==Profession.LUMBERJACK?FARMER_XP_PER_LEVEL:EmploymentConfig.OTHER_LEVEL_ACTIONS.get();
        int level=Math.min(5,Math.max(old.level(),1+(int)Math.min(4,xp/step)));
        data.setProgress(s.worker,s.profession.id(),level,xp);s.setChanged();
    }
    /** Quarter durability units survive saves. Per-tool fractions travel with the tool item. */
    public static void wear(ServerLevel l,EmploymentData.Station s,ItemStack tool){
        if(!tool.isDamageableItem())return;
        int units=7-level(l,s); // Lv1..5 -> 6,5,4,3,2 quarter units.
        int amount=tool.getOrCreateTag().getInt("KraftCityWearQuarters")+units;
        tool.getOrCreateTag().putInt("KraftCityWearQuarters",amount%4);
        tool.hurtAndBreak(amount/4,(net.minecraft.world.entity.LivingEntity)l.getEntity(s.worker),v->v.broadcastBreakEvent(net.minecraft.world.InteractionHand.MAIN_HAND));
        s.setChanged();
    }
    /** '50% slower' means duration*1.5, '50% faster' means duration*0.5. */
    private IndustrialRules(){}
}
