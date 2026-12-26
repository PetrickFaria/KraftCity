package br.com.kraftcity.employment;

import br.com.kraftcity.test.GameTest;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;

public final class AssignmentCacheGameTests {
    private static void check(boolean value, String reason) {
        if (!value) throw new IllegalStateException(reason);
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=80, environment="residenciasaldeoes:batch/assignment_cache")
    public static void cached_assignments_follow_builder_promotions_rehire_and_save(GameTestHelper helper) {
        var level = helper.getLevel();
        var data = EmploymentData.get(level);
        var first = data.create(Profession.Sector.BUILDER, level, helper.absolutePos(new BlockPos(0, 1, 0)));
        var second = data.create(Profession.Sector.BUILDER, level, helper.absolutePos(new BlockPos(1, 1, 0)));
        UUID lead = UUID.randomUUID();
        UUID assistant = UUID.randomUUID();
        check(data.assigned(lead) == null, "Unassigned worker appeared employed");
        first.hireWorker(lead);
        first.hireWorker(assistant);
        check(data.assigned(lead) == first && data.assigned(assistant) == first, "Crew was not indexed");
        first.releaseWorker(lead);
        check(data.assigned(lead) == null && data.assigned(assistant) == first && first.worker.equals(assistant),
            "Leader removal left a cached assignment or lost the promoted builder");
        second.hireWorker(lead);
        check(data.assigned(lead) == second, "Rehire stayed cached at the old post");
        second.setActive(false);
        check(data.assigned(lead) == null, "Inactive station remained assigned");
        second.setActive(true);
        check(data.assigned(lead) == second, "Restored post was missed");

        var reopened = EmploymentData.load(data.save(new net.minecraft.nbt.CompoundTag()));
        check(reopened.assigned(lead) == reopened.station(second.id)
                && reopened.assigned(assistant) == reopened.station(first.id),
            "Reopened world lost the worker-to-post lookup");
        data.remove(second.id);
        data.remove(first.id);
        check(data.assigned(lead) == null && data.assigned(assistant) == null, "Deleted posts were found in the cache");
        helper.succeed();
    }
}
