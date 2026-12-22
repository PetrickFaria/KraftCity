package br.com.kraftcity.military;

import br.com.kraftcity.employment.EmploymentData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.BowItem;

final class MilitaryBow {
    static final int INTERVAL=60;
    private static final int LEGACY_INTERVAL=120;
    private static final String DEADLINE = "KraftCityBowReadyAt";
    private static final String SAVED_INTERVAL = "KraftCityBowInterval";

    static long readyAt(EmploymentData.Station station,Villager soldier){
        var data=soldier.getPersistentData();
        if(data.contains(DEADLINE))return updatedDeadline(data.getLongOr(DEADLINE, 0L),data.getIntOr(SAVED_INTERVAL, 0));
        if(station.military.read("bowWorker", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&!station.military.read("bowWorker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(soldier.getUUID()))return 0;
        return updatedDeadline(station.military.getLongOr("bowReadyAt", 0L),station.military.getIntOr("bowInterval", 0));
    }

    private static long updatedDeadline(long deadline,int savedInterval){
        // Retain the original time of the shot when reading a save with only the old deadline.
        return Math.max(0,deadline-(savedInterval>0?savedInterval:LEGACY_INTERVAL)+INTERVAL);
    }

    static boolean admit(ServerLevel level,Villager soldier,AbstractArrow arrow){
        var station=Military.station(soldier);
        if(!Military.military(station)||arrow.getWeaponItem() != null && arrow.getWeaponItem().getItem() instanceof net.minecraft.world.item.CrossbowItem
            ||!arrow.getPersistentData().getBooleanOr("KCSoldierBow", false)&&!(soldier.getMainHandItem().getItem() instanceof BowItem))return true;
        long tick=level.getGameTime();
        if(tick<readyAt(station,soldier))return false;
        long next=tick+INTERVAL;
        soldier.getPersistentData().putLong(DEADLINE,next);
        soldier.getPersistentData().putInt(SAVED_INTERVAL,INTERVAL);
        station.military.putLong("bowReadyAt",next);
        station.military.putInt("bowInterval",INTERVAL);
        station.military.store("bowWorker", net.minecraft.core.UUIDUtil.CODEC,soldier.getUUID());
        station.setChanged();
        arrow.getPersistentData().putLong("KCSoldierBowTick",tick);
        return true;
    }

    private MilitaryBow(){}
}
