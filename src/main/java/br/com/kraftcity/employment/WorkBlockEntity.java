package br.com.kraftcity.employment;

import br.com.kraftcity.industry.IndustrialWork;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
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
            if(!s.active){s.setActive(true);s.setChanged();}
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
    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.storeNullable("station", UUIDUtil.CODEC, identity);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        identity = input.read("station", UUIDUtil.CODEC).orElse(null);
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server
                && !(Employment.CONVERTING.get() && server.getBlockState(pos).getBlock() instanceof WorkBlock)) {
            var station = station();
            if (station != null) {
                var sector = station.sector;
                if (sector == Profession.Sector.INDUSTRIAL || sector == Profession.Sector.COMMERCIAL) {
                    Employment.dropWorkstation(server, station);
                } else {
                    Employment.makePortable(server, station);
                }
            }
        }
        super.preRemoveSideEffects(pos, state);
    }
}
