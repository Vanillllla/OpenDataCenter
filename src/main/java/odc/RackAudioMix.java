package odc;

/** Pure rack-wide audio model; no Minecraft or client dependency. */
final class RackAudioMix {
    static final int STEPS = 20;
    static final float MAX_VOLUME = .90f, GLASS_FACTOR = .30f;
    static final double BASE_GAIN = .55, LOAD_GAIN = .65, BASE_KNEE = 8, LOAD_KNEE = 5;

    private RackAudioMix() {}

    static double unit(double v) {
        return Double.isFinite(v) ? Math.max(0, Math.min(1, v)) : 0;
    }

    static int pack(int caseFans, int airFans, double meanLoad) {
        int c = Math.max(0, Math.min(255, caseFans));
        int a = Math.max(0, Math.min(255, airFans));
        int l = a == 0 ? 0 : (int)Math.round(unit(meanLoad) * STEPS);
        return c | (a << 8) | (l << 16);
    }

    static int caseFans(int state) { return state & 255; }
    static int airFans(int state) { return (state >>> 8) & 255; }
    static double load(int state) { return Math.min(STEPS, (state >>> 16) & 255) / (double)STEPS; }

    private static double saturate(double count, double knee) {
        return -Math.expm1(-count / knee);
    }

    static float volume(int state, boolean closedGlass) {
        int c = caseFans(state), a = airFans(state);
        double baseline = BASE_GAIN * saturate(c + .75 * a, BASE_KNEE);
        double busy = LOAD_GAIN * saturate(a, LOAD_KNEE) * load(state);
        return (float)Math.min(MAX_VOLUME, baseline + busy) * (closedGlass ? GLASS_FACTOR : 1f);
    }

    static float pitch(int state) {
        return (float)(.94 + .16 * saturate(airFans(state), LOAD_KNEE) * load(state));
    }

    static final class Accumulator {
        private int caseFans, airFans, eligibleServers;
        private double loadSum;

        /** Each powered server gets equal weight; servers without active air cooling are excluded. */
        void add(int cases, int air, double load) {
            if (cases < 0 || air < 0) throw new IllegalArgumentException("negative fan count");
            caseFans += cases;
            airFans += air;
            if (air > 0) {
                eligibleServers++;
                loadSum += unit(load);
            }
        }

        int state() {
            return pack(caseFans, airFans, eligibleServers == 0 ? 0 : loadSum / eligibleServers);
        }
    }
}
