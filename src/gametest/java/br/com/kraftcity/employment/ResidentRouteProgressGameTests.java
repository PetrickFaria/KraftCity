package br.com.kraftcity.employment;

import br.com.kraftcity.test.GameTest;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

public final class ResidentRouteProgressGameTests {
    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_route_progress")
    public static void resident_route_progress_detects_a_stall_without_counting_interruptions(GameTestHelper helper) {
        var progress = new ResidentRouteProgress();
        check(helper, !progress.stalled(Vec3.ZERO, 0), "A new route was marked as stalled");
        for (int tick = 4; tick < 48; tick += 4)
            check(helper, !progress.stalled(Vec3.ZERO, tick), "A short wait was marked as stalled");
        check(helper, progress.stalled(Vec3.ZERO, 48), "A persistent obstruction did not trigger recovery");
        check(helper, !progress.stalled(Vec3.ZERO, 180), "An interruption was charged to the resumed route");
        for (int tick = 184; tick <= 400; tick += 4)
            check(helper, !progress.stalled(new Vec3((tick - 180) * .15, 0, 0), tick), "Normal travel triggered recovery");
        helper.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_route_progress")
    public static void resident_route_progress_detects_repeated_short_loops(GameTestHelper helper) {
        var progress = new ResidentRouteProgress();
        for (int tick = 0; tick < 120; tick += 4) {
            var position = new Vec3(tick % 20 / 10.0, 0, 0);
            check(helper, !progress.stalled(position, tick), "A short detour was marked as a repeated loop");
        }
        check(helper, progress.stalled(Vec3.ZERO, 120), "The resident's repeated loop was treated as route progress");
        helper.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_route_progress")
    public static void resident_route_monitoring_distributes_entities_over_ticks(GameTestHelper helper) {
        int[] totals = new int[4];
        for (int id = 0; id < 500; id++) {
            int checks = 0;
            for (int tick = 120; tick < 124; tick++) {
                if (ResidentRouteProgress.monitoringTick(id, tick)) {
                    checks++;
                    totals[tick - 120]++;
                }
            }
            check(helper, checks == 1, "A resident must have one monitoring tick in each interval");
        }
        for (int total : totals) check(helper, total == 125, "Monitoring was clustered on one server tick");
        helper.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/resident_route_progress")
    public static void resident_route_monitor_backs_off_until_progress_resumes(GameTestHelper helper) {
        var progress = new ResidentRouteProgress();
        var attempts = new ArrayList<Integer>();
        for (int tick = 0; tick <= 336; tick += 4) {
            if (progress.stalled(Vec3.ZERO, tick)) attempts.add(tick);
        }
        check(helper, attempts.equals(List.of(48, 96, 176, 336)), "Repeated failure did not back off: " + attempts);
        int retry = -1;
        for (int tick = 340; tick <= 420; tick += 4) {
            var position = new Vec3(Math.min(tick - 336, 32) * .25, 0, 0);
            if (progress.stalled(position, tick)) {
                retry = tick;
                break;
            }
        }
        check(helper, retry > 368, "A later obstruction inherited the cooldown of a recovered route");
        helper.succeed();
    }

    private static void check(GameTestHelper helper, boolean result, String message) {
        helper.assertTrue(result, Component.literal(message));
    }
}
