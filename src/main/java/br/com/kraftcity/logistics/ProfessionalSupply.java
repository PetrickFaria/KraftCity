package br.com.kraftcity.logistics;

import net.minecraft.core.BlockPos;

/** Eligibility of a linked container as another worker's source of resources. */
public final class ProfessionalSupply {
    private static final int MAX_DISTANCE = 100;

    public static boolean withinRange(BlockPos requester, BlockPos chest) {
        return requester.distSqr(chest) <= (double) MAX_DISTANCE * MAX_DISTANCE;
    }

    private ProfessionalSupply() {}
}
