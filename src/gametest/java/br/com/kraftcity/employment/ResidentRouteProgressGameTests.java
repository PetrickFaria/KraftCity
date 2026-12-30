package br.com.kraftcity.employment;

import br.com.kraftcity.test.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

public final class ResidentRouteProgressGameTests {
    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_route_progress")
    public static void resident_route_progress_detects_a_stall_without_counting_interruptions(GameTestHelper helper) {
        var progress = new ResidentRouteProgress();
        check(helper, !progress.stalled(Vec3.ZERO, 0), "A new route was marked as stalled");
        for (int tick = 5; tick < 45; tick += 5)
            check(helper, !progress.stalled(Vec3.ZERO, tick), "A short wait was marked as stalled");
        check(helper, progress.stalled(Vec3.ZERO, 45), "A persistent obstruction did not trigger recovery");
        check(helper, !progress.stalled(Vec3.ZERO, 180), "An interruption was charged to the resumed route");
        for (int tick = 185; tick <= 400; tick += 5)
            check(helper, !progress.stalled(new Vec3((tick - 180) * .15, 0, 0), tick), "Normal travel triggered recovery");
        helper.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_route_progress")
    public static void resident_route_progress_detects_repeated_short_loops(GameTestHelper helper) {
        var progress = new ResidentRouteProgress();
        for (int tick = 0; tick < 120; tick += 5) {
            var position = new Vec3(tick % 20 / 10.0, 0, 0);
            check(helper, !progress.stalled(position, tick), "A short detour was marked as a repeated loop");
        }
        check(helper, progress.stalled(Vec3.ZERO, 120), "The resident's repeated loop was treated as route progress");
        helper.succeed();
    }

    private static void check(GameTestHelper helper, boolean result, String message) {
        helper.assertTrue(result, Component.literal(message));
    }
}
