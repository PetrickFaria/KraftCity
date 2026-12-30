package br.com.kraftcity.employment;

import net.minecraft.world.phys.Vec3;

/** Measures an active trip independently of the path objects produced by replanning. */
public final class ResidentRouteProgress {
    private static final int SAMPLE_INTERVAL = 5;
    private static final int IDLE_LIMIT = 45;
    private static final int AREA_LIMIT = 120;
    private static final double MOVEMENT = .25 * .25;
    private static final double DEPARTURE = 2.5 * 2.5;

    private Vec3 recent;
    private Vec3 start;
    private long lastSeen;
    private long nextSample;
    private long movedAt;
    private long departedAt;

    public boolean stalled(Vec3 position, long now) {
        if (recent == null || now - lastSeen >= IDLE_LIMIT || now < lastSeen) {
            reset(position, now);
            return false;
        }
        lastSeen = now;
        if (now < nextSample) return false;
        nextSample = now + SAMPLE_INTERVAL;
        if (position.distanceToSqr(recent) >= MOVEMENT) {
            recent = position;
            movedAt = now;
        }
        if (position.distanceToSqr(start) >= DEPARTURE) {
            start = position;
            departedAt = now;
        }
        return now - movedAt >= IDLE_LIMIT || now - departedAt >= AREA_LIMIT;
    }

    public void reset(Vec3 position, long now) {
        recent = position;
        start = position;
        lastSeen = now;
        nextSample = now + SAMPLE_INTERVAL;
        movedAt = now;
        departedAt = now;
    }
}
