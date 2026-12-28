package br.com.kraftcity.military;

/** Tracked rearing and a synchronized impact for a knight's unarmed mount. */
public final class HorseStrike {
    public static final byte START = 103;
    public static final int IMPACT = 7;
    public static final int DURATION = 15;

    private HorseStrike() {}

    public interface Visual {
        float kraftcity$strikeAge(float partialTick);
    }

    public interface RenderState {
        void kraftcity$setStrikeAge(float age);
        float kraftcity$strikeAge();
    }
}
