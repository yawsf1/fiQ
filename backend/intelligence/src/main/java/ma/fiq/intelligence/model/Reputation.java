package ma.fiq.intelligence.model;



import ma.fiq.intelligence.model.Dto.*;

/**
 * Reputation counts people, not submissions, and fades: each reporter weighs exp(-age/45 days). One report is about
 * 0.28, three about 0.63. Disputes scale the score down; a moderator can clear or confirm an indicator outright.
 */
public final class Reputation {
    private Reputation() {}

    public static double score(double weight, int disputes, IndicatorStatus status) {
        if (status == IndicatorStatus.CLEARED) return 0;
        double s = weight <= 0 ? 0 : (1 - Math.exp(-weight / 3)) * weight / (weight + disputes);
        if (status == IndicatorStatus.CONFIRMED) s = Math.max(s, 0.9);
        return Math.round(s * 100) / 100.0;
    }
}
