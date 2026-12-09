package odc.api;

/** Model lifetime in Minecraft hours (1,000 simulation ticks per hour). */
public final class ReliabilityProfile {
    public static final ReliabilityProfile DISABLED = new ReliabilityProfile(false, 0, 0);
    public final boolean enabled;
    public final long averageLifetimeHours;
    public final double lifetimeDeviationPercent;

    public ReliabilityProfile(boolean enabled, long hours, double deviation) {
        if (hours < (enabled ? 1 : 0) || hours > Long.MAX_VALUE / 1000
                || !Double.isFinite(deviation) || deviation < 0 || deviation > 100)
            throw new IllegalArgumentException("Invalid reliability profile");
        this.enabled = enabled;
        this.averageLifetimeHours = hours;
        this.lifetimeDeviationPercent = deviation;
    }

    /** Supply one uniform draw when an instance first operates. */
    public long sample(double uniform, double multiplier) {
        if (!enabled || !(uniform >= 0 && uniform <= 1) || !Double.isFinite(multiplier) || multiplier <= 0)
            throw new IllegalArgumentException("Invalid lifetime sample");
        return Math.max(1L, Math.round(averageLifetimeHours * 1000.0 * multiplier
            * (1 + lifetimeDeviationPercent / 100 * (2 * uniform - 1))));
    }
}
