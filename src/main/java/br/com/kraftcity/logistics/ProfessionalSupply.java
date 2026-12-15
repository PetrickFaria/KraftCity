package br.com.kraftcity.logistics;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.WorkBlockEntity;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;

/** Eligibility of a linked container as another worker's source of resources. */
public final class ProfessionalSupply {
    private static final int HORIZONTAL_REACH = 100;
    private static final int VERTICAL_REACH = 25;

    public static boolean withinRange(BlockPos requester, BlockPos chest) {
        return Math.abs((long) chest.getX() - requester.getX()) <= HORIZONTAL_REACH
                && Math.abs((long) chest.getZ() - requester.getZ()) <= HORIZONTAL_REACH
                && Math.abs((long) chest.getY() - requester.getY()) <= VERTICAL_REACH;
    }

    public static AABB detectionBounds(BlockPos center) {
        return new AABB(center.getX() - HORIZONTAL_REACH, center.getY() - VERTICAL_REACH,
                center.getZ() - HORIZONTAL_REACH, center.getX() + HORIZONTAL_REACH + 1,
                center.getY() + VERTICAL_REACH + 1, center.getZ() + HORIZONTAL_REACH + 1);
    }

    public record Source(EmploymentData.Station station, BlockPos pos) {}

    public static boolean valid(ServerLevel level, Source source) {
        return level.hasChunkAt(source.pos())&&currentPost(level,source.station())
                &&source.pos().equals(DiscardBinding.boundPosition(level,source.station()));
    }

    private static boolean currentPost(ServerLevel level, EmploymentData.Station post) {
        return post.at(level,post.pos)&&level.hasChunkAt(post.pos)
                &&level.getBlockEntity(post.pos) instanceof WorkBlockEntity block&&post.id.equals(block.identity());
    }

    public static List<Source> sources(ServerLevel level, BlockPos origin, EmploymentData.Station requester,
            Predicate<EmploymentData.Station> eligible) {
        return sources(level,origin,requester,eligible,DiscardBinding::boundPosition,source->true);
    }

    public static List<Source> builderSources(ServerLevel level,EmploymentData.Station requester,
            boolean preview,Predicate<Source> permitted) {
        BiFunction<ServerLevel,EmploymentData.Station,BlockPos> target=preview
            ?DiscardBinding::peekBoundPosition:DiscardBinding::boundPosition;
        return sources(level,requester.pos,requester,post->true,target,permitted);
    }

    private static List<Source> sources(ServerLevel level,BlockPos origin,EmploymentData.Station requester,
            Predicate<EmploymentData.Station> eligible,BiFunction<ServerLevel,EmploymentData.Station,BlockPos> target,
            Predicate<Source> permitted) {
        var seen=new HashSet<BlockPos>();
        return EmploymentData.get(level).stations().stream()
                .filter(post->post.profession!=null&&post.at(level,post.pos)&&level.hasChunkAt(post.pos)&&eligible.test(post))
                .map(post->new Source(post,DiscardBinding.recordedPosition(post)))
                .filter(source->source.pos()!=null&&!level.isOutsideBuildHeight(source.pos())
                        &&withinRange(origin,source.pos())&&level.hasChunkAt(source.pos())&&currentPost(level,source.station()))
                .filter(source->source.pos().equals(target.apply(level,source.station())))
                .sorted(Comparator.comparingInt((Source source)->source.station()==requester?0:1)
                        .thenComparingDouble(source->source.pos().distSqr(origin))
                        .thenComparing(Source::pos).thenComparing(source->source.station().id))
                .filter(source->!seen.contains(source.pos())&&permitted.test(source)&&seen.add(source.pos()))
                .toList();
    }

    private ProfessionalSupply() {}
}
