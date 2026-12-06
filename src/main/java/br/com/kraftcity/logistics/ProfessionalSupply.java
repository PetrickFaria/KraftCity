package br.com.kraftcity.logistics;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.WorkBlockEntity;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.phys.AABB;

/** Eligibility of a linked container as another worker's source of resources. */
public final class ProfessionalSupply {
    private static final int HORIZONTAL_REACH = 100;

    public static boolean withinRange(BlockPos requester, BlockPos chest) {
        return Math.abs((long) chest.getX() - requester.getX()) <= HORIZONTAL_REACH
                && Math.abs((long) chest.getZ() - requester.getZ()) <= HORIZONTAL_REACH;
    }

    public static AABB detectionBounds(BlockPos center, LevelHeightAccessor level) {
        return new AABB(center.getX() - HORIZONTAL_REACH, level.getMinBuildHeight(),
                center.getZ() - HORIZONTAL_REACH, center.getX() + HORIZONTAL_REACH + 1,
                level.getMaxBuildHeight(), center.getZ() + HORIZONTAL_REACH + 1);
    }

    public record Source(EmploymentData.Station station, BlockPos pos) {}

    public static boolean valid(ServerLevel level, Source source) {
        var post=source.station();
        return post.at(level,post.pos)&&level.hasChunkAt(post.pos)&&level.hasChunkAt(source.pos())
                &&level.getBlockEntity(post.pos) instanceof WorkBlockEntity block&&post.id.equals(block.identity())
                &&source.pos().equals(DiscardBinding.boundPosition(level,post));
    }

    public static List<Source> sources(ServerLevel level, BlockPos origin, EmploymentData.Station requester,
            Predicate<EmploymentData.Station> eligible) {
        var seen=new HashSet<BlockPos>();
        return EmploymentData.get(level).stations().stream()
                .filter(post->post.profession!=null&&post.at(level,post.pos)&&level.hasChunkAt(post.pos)&&eligible.test(post))
                .map(post->new Source(post,DiscardBinding.boundPosition(level,post)))
                .filter(source->source.pos()!=null&&!level.isOutsideBuildHeight(source.pos())
                        &&withinRange(origin,source.pos())&&valid(level,source))
                .sorted(Comparator.comparingInt((Source source)->source.station()==requester?0:1)
                        .thenComparingDouble(source->source.pos().distSqr(origin))
                        .thenComparing(Source::pos).thenComparing(source->source.station().id))
                .filter(source->seen.add(source.pos()))
                .toList();
    }

    private ProfessionalSupply() {}
}
