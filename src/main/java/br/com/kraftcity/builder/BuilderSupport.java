package br.com.kraftcity.builder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.registries.BuiltInRegistries;

import static br.com.kraftcity.builder.BuilderWork.canPlaceGroup;
import static br.com.kraftcity.builder.BuilderWork.expected;
import static br.com.kraftcity.builder.BuilderWork.finishing;
import static br.com.kraftcity.builder.BuilderWork.primary;
import static br.com.kraftcity.builder.BuilderWork.ready;
import static br.com.kraftcity.builder.BuilderWork.target;
import static br.com.kraftcity.builder.BuilderWork.worldMatches;

/** Resolves prerequisites of the next placement using read-only views of the actual world. */
final class BuilderSupport {
    private BuilderSupport() {}

    private static final class Frame {
        final int cell;
        List<Integer> supports;
        int cursor;

        private Frame(int cell) {
            this.cell=cell;
        }
    }

    static final class Search {
        final int first;
        final ArrayDeque<Frame> path=new ArrayDeque<>();
        final HashSet<Integer> active=new HashSet<>();
        final HashSet<Integer> visited=new HashSet<>();
        private final Map<BlockPos,BlockState> observed=new LinkedHashMap<>();
        private Iterator<Map.Entry<BlockPos,BlockState>> rechecking;
        int next=-1;
        private long recheckAt;
        private String problem="";
        private int severity;

        Search(int cell) {
            first=cell;
            push(cell);
        }

        boolean expired(ServerLevel level,BuilderData.Job job,Blueprint blueprint) {
            if(next>=0)return worldMatches(level,job,blueprint,next)
                ||unloaded(level,job,blueprint,next)!=null
                ||!canPlaceGroup(level,job,blueprint,next)||!ready(level,job,blueprint,next);
            if(!path.isEmpty()||level.getGameTime()<recheckAt)return false;
            if(rechecking==null){
                rechecking=observed.entrySet().iterator();
            }
            // Recheck world changes in small batches. An unchanged impossible
            // site keeps its diagnosis without traversing the same graph again.
            for(int i=0;i<16&&rechecking.hasNext();i++){
                var entry=rechecking.next();
                if(liveState(level,entry.getKey())!=entry.getValue())return true;
            }
            if(!rechecking.hasNext()){
                rechecking=null;
                recheckAt=level.getGameTime()+80;
            }
            return false;
        }

        int advance(ServerLevel level,BuilderData.Job job,Blueprint blueprint,int budget) {
            int inspected=0;
            while(next<0&&!path.isEmpty()&&inspected<budget){
                var frame=path.peekLast();
                int cell=frame.cell;
                if(frame.supports==null){
                    inspected++;
                    var pos=target(blueprint,job,cell);
                    for(int part:BuilderWork.group(level,blueprint,job,cell)){
                        var at=target(blueprint,job,part);
                        observe(level,at);
                        for(var side:Direction.values())observe(level,at.relative(side));
                    }
                    var missingChunk=unloaded(level,job,blueprint,cell);
                    if(missingChunk!=null){
                        blocked(3,"Aguardando chunk do suporte em "+missingChunk.toShortString()+".");
                    }else if(!canPlaceGroup(level,job,blueprint,cell)){
                        blocked(2,"Conflito preservado no suporte em "+pos.toShortString()+".");
                    }else if(ready(level,job,blueprint,cell)){
                        next=cell;
                        path.clear();
                        active.clear();
                        visited.clear();
                        observed.clear();
                        break;
                    }else{
                        frame.supports=supports(level,job,blueprint,cell,pos,this);
                        if(!frame.supports.isEmpty())continue;
                        blocked(1,unsupported(level,job,blueprint,cell,pos,this));
                    }
                    pop();
                    continue;
                }
                if(frame.cursor>=frame.supports.size()){
                    pop();
                    continue;
                }
                int support=frame.supports.get(frame.cursor++);
                if(active.contains(support)){
                    var involved=path.stream().dropWhile(node->node.cell!=support).limit(6)
                        .map(node->target(blueprint,job,node.cell).toShortString())
                        .collect(Collectors.joining(" → "));
                    blocked(2,"Ciclo de suporte entre "+involved+" → "+target(blueprint,job,support).toShortString()+".");
                }else if(!visited.contains(support))push(support);
            }
            if(next<0&&path.isEmpty()&&recheckAt==0)recheckAt=level.getGameTime()+80;
            return inspected;
        }

        String status(BuilderData.Job job,Blueprint blueprint) {
            var pos=target(blueprint,job,first).toShortString();
            return path.isEmpty()?problem:"Verificando suporte do esquema em "+pos+".";
        }

        private void push(int cell) {
            path.addLast(new Frame(cell));
            active.add(cell);
            visited.add(cell);
        }

        private void pop() {
            active.remove(path.removeLast().cell);
        }

        private void blocked(int priority,String reason) {
            if(priority<=severity)return;
            severity=priority;
            problem=reason;
        }

        private void observe(ServerLevel level,BlockPos pos) {
            if(!observed.containsKey(pos))observed.put(pos.immutable(),liveState(level,pos));
        }
    }

    private static BlockState liveState(ServerLevel level,BlockPos pos) {
        return level.hasChunkAt(pos)?level.getBlockState(pos):null;
    }

    private static String unsupported(ServerLevel level,BuilderData.Job job,Blueprint blueprint,int cell,BlockPos pos,Search search) {
        var state=expected(blueprint,job,cell);
        var reads=new HashSet<BlockPos>();
        var view=new BuilderPlanning.ProjectedTerrain(level,(at,actual)->{
            search.observe(level,at);
            if(!at.equals(pos))reads.add(at.immutable());
            return actual;
        });
        if(state.getBlock() instanceof FallingBlock)reads.add(pos.below());
        else {
            try {
                state.canSurvive(view,pos);
            }catch(RuntimeException unsupportedProjection){
                reads.clear();
            }
        }
        String location="";
        if(reads.size()==1){
            var support=reads.iterator().next();
            var local=blueprint.untransform(support.subtract(job.origin),job.rotation,job.mirror);
            var planned=blueprint.indices.get(local);
            var actual=liveState(level,support);
            String detail=planned==null?"fora do esquema"
                :worldMatches(level,job,blueprint,planned)?"previsto e instalado"
                :!finishing(blueprint,cell)&&finishing(blueprint,planned)?"previsto como acabamento"
                :"previsto e ainda não instalado";
            location=" em "+support.toShortString()+" ("+detail;
            if(actual!=null)location+=", encontrado "+BuiltInRegistries.BLOCK.getKey(actual.getBlock());
            location+=")";
        }
        return "Suporte inválido em "+pos.toShortString()+": "+BuiltInRegistries.BLOCK.getKey(state.getBlock())
            +" precisa de apoio válido"+location+" no mundo ou no esquema.";
    }

    private static BlockPos unloaded(ServerLevel level,BuilderData.Job job,Blueprint blueprint,int index) {
        for(int part:BuilderWork.group(level,blueprint,job,index)){
            var pos=target(blueprint,job,part);
            if(!level.hasChunkAt(pos))return pos;
            for(var direction:Direction.values()){
                var neighbor=pos.relative(direction);
                if(!level.hasChunkAt(neighbor))return neighbor;
            }
        }
        return null;
    }

    private static List<Integer> supports(ServerLevel level,BuilderData.Job job,Blueprint blueprint,int cell,BlockPos pos,Search search) {
        var result=new ArrayList<Integer>();
        for(var side:Direction.values())
            addSupport(level,job,blueprint,cell,pos.relative(side),result);
        var state=expected(blueprint,job,cell);
        if(state.getBlock() instanceof LeavesBlock&&state.getValue(LeavesBlock.PERSISTENT)){
            for(var at:BlockPos.betweenClosed(pos.offset(-1,-1,-1),pos.offset(1,1,1))){
                if(at.distManhattan(pos)>1){
                    search.observe(level,at);
                    addSupport(level,job,blueprint,cell,at,result);
                }
            }
        }
        return result;
    }

    private static void addSupport(ServerLevel level,BuilderData.Job job,Blueprint blueprint,int cell,
                                   BlockPos pos,List<Integer> supports) {
        var local=blueprint.untransform(pos.subtract(job.origin),job.rotation,job.mirror);
        var index=blueprint.indices.get(local);
        if(index==null||index==cell||worldMatches(level,job,blueprint,index))return;
        var planned=expected(blueprint,job,index);
        var view=new BuilderPlanning.ProjectedTerrain(level,(at,actual)->at.equals(pos)?planned:actual);
        try {
            if(!ready(view,job,blueprint,cell))return;
        }catch(RuntimeException unsupportedProjection){
            // Some modded blocks require a writable Level for survival checks.
            return;
        }
        int first=primary(blueprint,index);
        int candidate=worldMatches(level,job,blueprint,first)?index:first;
        if(finishing(blueprint,cell)!=finishing(blueprint,candidate)
                &&!(finishing(blueprint,cell)&&job.done.get(candidate)))return;
        if(!supports.contains(candidate))supports.add(candidate);
    }
}
