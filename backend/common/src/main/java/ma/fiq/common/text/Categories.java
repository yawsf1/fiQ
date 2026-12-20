package ma.fiq.common.text;

import java.util.Map;
import ma.fiq.common.text.Lexicon.Concept;

/** Scam taxonomy shared by analysis, intelligence and the radar. */
public enum Categories {
    BANK_IMPERSONATION, DELIVERY, GOVERNMENT, JOB_OFFER, INVESTMENT, PRIZE, CHARITY, RELATIVE, ACCOUNT_TAKEOVER, OTHER, NONE;

    public static Categories from(Map<Concept, String> c) {
        if (c.containsKey(Concept.RELATIVE_EMERGENCY)) return RELATIVE;
        if (c.containsKey(Concept.DELIVERY)) return DELIVERY;
        if (c.containsKey(Concept.INVESTMENT)) return INVESTMENT;
        if (c.containsKey(Concept.JOB)) return JOB_OFFER;
        if (c.containsKey(Concept.PRIZE)) return PRIZE;
        if (c.containsKey(Concept.CHARITY)) return CHARITY;
        if (c.containsKey(Concept.GOVERNMENT)) return GOVERNMENT;
        if (c.containsKey(Concept.BANK) || c.containsKey(Concept.CREDENTIALS)) return BANK_IMPERSONATION;
        if (c.containsKey(Concept.OTP)) return ACCOUNT_TAKEOVER;
        return OTHER;
    }
}
