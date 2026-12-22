package br.com.kraftcity.employment;

import br.com.kraftcity.industry.IndustrialWork;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class WorkBlockEntity extends BlockEntity {
    private UUID identity;
    public WorkBlockEntity(BlockPos pos,BlockState state){super(WorkModule.ENTITY.get(),pos,state);}
    public UUID identity(){return identity;}
    public void bind(UUID id){identity=id;setChanged();}
    @Override public void onLoad(){
        super.onLoad();
        if(level instanceof ServerLevel server&&identity!=null){
            var s=EmploymentData.get(server).station(identity);
            if(s==null||!s.dimension.equals(server.dimension())||!s.pos.equals(worldPosition))return;
            // A surviving saved block wins over duplicate portable tokens after an interrupted save.
            if(!s.active){s.active=true;s.setChanged();}
            IndustrialWork.stationLoaded(server,s);
        }
    }
    public EmploymentData.Station station(){
        if(!(level instanceof ServerLevel server))return null;
        var data=EmploymentData.get(server);
        if(identity==null||data.station(identity)==null){
            var existing=Employment.recoverIdentity(server,this);
            if(existing!=null)return existing;
            if(identity!=null)return null;
            var block=(WorkBlock)getBlockState().getBlock();var s=data.create(block.sector,server,worldPosition);
            s.profession=block.profession;s.setChanged();bind(s.id);
        }
        var s=data.station(identity);return s!=null&&s.at(server,worldPosition)?s:null;
    }
    @Override protected void saveAdditional(CompoundTag tag){super.saveAdditional(tag);if(identity!=null)tag.store("station", net.minecraft.core.UUIDUtil.CODEC,identity);}
    @Override public void load(CompoundTag tag){super.load(tag);identity=tag.read("station", net.minecraft.core.UUIDUtil.CODEC).isPresent()?tag.read("station", net.minecraft.core.UUIDUtil.CODEC).orElseThrow():null;}
}
