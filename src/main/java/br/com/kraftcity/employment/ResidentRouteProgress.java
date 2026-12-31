package br.com.kraftcity.employment;

import net.minecraft.world.phys.Vec3;

/** Observes physical progress only while a route is active. */
public final class ResidentRouteProgress {
    private static final int CHECK_INTERVAL = 4;
    private static final int NORMAL_INTERVAL = 16;
    private static final int IDLE_LIMIT = 45;
    private static final int AREA_LIMIT = 120;
    private static final double MOVEMENT = .25 * .25;
    private static final double DEPARTURE = 2.5 * 2.5;

    private Vec3 recent;
    private Vec3 start;
    private Vec3 recoveryOrigin;
    private long lastSeen;
    private long nextSample;
    private long movedAt;
    private long departedAt;
    private long retryAt;
    private int retryCount;

    public static boolean monitoringTick(int entityId, long now) {
        return (now & (CHECK_INTERVAL - 1)) == (entityId & (CHECK_INTERVAL - 1));
    }

    /** Delay between expensive retries on the same obstruction, bounded at eight seconds. */
    public static int retryDelay(int previousAttempts) {
        return 40 << Math.min(previousAttempts, 2);
    }

    /** Called on the entity's monitoring tick by the owner of the active route. */
    public boolean stalled(Vec3 position, long now) {
        if (recent == null || now - lastSeen >= IDLE_LIMIT || now < lastSeen) {
            recoveryOrigin = null;
            retryCount = 0;
            retryAt = now;
            resetSample(position, now);
        }
        lastSeen = now;
        if (now < nextSample) return false;

        boolean moved = position.distanceToSqr(recent) >= MOVEMENT;
        if (moved) {
            recent = position;
            movedAt = now;
        }
        if (position.distanceToSqr(start) >= DEPARTURE) {
            start = position;
            departedAt = now;
        }
        if (recoveryOrigin != null && position.distanceToSqr(recoveryOrigin) >= DEPARTURE) {
            recoveryOrigin = null;
            retryCount = 0;
            retryAt = now;
        }

        boolean suspect = !moved || now - departedAt >= AREA_LIMIT / 2;
        nextSample = now + (suspect && now >= retryAt ? CHECK_INTERVAL : NORMAL_INTERVAL);
        if (now < retryAt || now - movedAt < IDLE_LIMIT && now - departedAt < AREA_LIMIT) return false;

        if (recoveryOrigin == null) recoveryOrigin = position;
        retryAt = now + retryDelay(retryCount);
        retryCount = Math.min(retryCount + 1, 2);
        resetSample(position, now);
        return true;
    }

    private void resetSample(Vec3 position, long now) {
        recent = position;
        start = position;
        nextSample = now + NORMAL_INTERVAL;
        movedAt = now;
        departedAt = now;
    }
}
