package ma.fiq.submission.service.analysis;



import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import ma.fiq.common.text.Categories;
import ma.fiq.common.text.Lexicon;
import ma.fiq.common.text.TextNormalizer;
import ma.fiq.submission.model.Dto.*;
import ma.fiq.submission.service.ai.AiAssessment;
import ma.fiq.submission.service.ai.AiRouter;

/**
 * Combines three independent sources: deterministic rules, shared intelligence and (when available) a language model.
 * The model can raise or soften a result but never decides alone:
 * <ul><li>without corroboration it cannot push a result above ELEVATED;</li>
 * <li>when it disagrees with strong deterministic evidence the result is a warning, never "nothing found", because a message can be
 * written to fool a model;</li>
 * <li>CONFIRMED_CAMPAIGN only comes from a campaign a human moderator verified.</li></ul>
 */
public class RiskEngine {
    public static final double ELEVATED = 0.35;
    public static final double HIGH = 0.68;
    /** How sure fiQ must be of an alarm to raise it without asking the language model. For "nothing found" see {@link RuleEngine#READS_ORDINARY}. */
    public static final double CERTAIN = 0.92;
    /** Closer to a library entry than any ordinary message came; see docs/ai-evaluation.md. */
    public static final double SAME_SCAM = 0.81;
    public static final ScamKinds KINDS = ScamKinds.load();

    public record Intelligence(List<IndicatorResult> indicators, CampaignMatch campaign, String campaignCategory, KnownScam knownScam) {
        public static final Intelligence NONE = new Intelligence(List.of(), null, null, null);
    }

    public Analysis combine(Kind kind, String text, List<Signal> rules, Intelligence intel, Optional<AiAssessment> ai) {
        List<Signal> signals = new ArrayList<>(rules);
        double reputation = 0;
        for (IndicatorResult i : intel.indicators()) {
            if (i.status().equals("CLEARED") || i.reports() == 0) continue;
            reputation = Math.max(reputation, i.reputation());
            signals.add(new Signal("KNOWN_INDICATOR", Math.min(0.85, i.reputation()), Map.of("reports", i.independentReporters(), "type", i.type().name()), i.display()));
        }
        CampaignMatch campaign = intel.campaign();
        boolean told = campaign != null && Boolean.TRUE.equals(campaign.otherWords());
        // Telling a similar story is not evidence by itself: it only says whose reports to look at once the message is suspicious on its own.
        if (told && noisyOr(signals) < ELEVATED) campaign = null;
        boolean verified = campaign != null && !told && campaign.status().equals("VERIFIED");
        if (campaign != null && told) signals.add(new Signal("CAMPAIGN_OTHER_WORDS", 0.15, Map.of("reports", campaign.reports()), null));
        else if (campaign != null) signals.add(new Signal("CAMPAIGN_MATCH", verified ? 0.75 : 0.4, Map.of("reports", campaign.reports(), "name", campaign.name()), null));
        KnownScam known = signals.stream().anyMatch(s -> s.code().equals("SAFETY_NOTICE")) ? null : intel.knownScam();
        if (known != null && known.similarity() >= SAME_SCAM) signals.add(new Signal("KNOWN_SCAM", 0.5, Map.of("family", known.family()), null));

        double evidence = noisyOr(signals);
        double score = evidence;
        if (ai.isPresent()) {
            double model = ai.get().score();
            score = 0.5 * evidence + 0.5 * model;
            if (evidence >= HIGH) score = Math.max(score, model >= 0.3 ? HIGH : ELEVATED);
            else if (evidence >= ELEVATED && model >= 0.15) score = Math.max(score, ELEVATED);
            boolean corroborated = signals.stream().anyMatch(s -> s.weight() >= 0.2);
            if (model >= 0.8) score = Math.max(score, corroborated ? 0.72 : 0.5);
            if (!corroborated) score = Math.min(score, HIGH - 0.01);
        }
        Risk risk = score >= HIGH ? Risk.HIGH : score >= ELEVATED ? Risk.ELEVATED : quiet(kind, text, signals, ai);
        if (verified && (campaign.sharedIndicators() > 0 || score >= ELEVATED)) {
            risk = Risk.CONFIRMED_CAMPAIGN;
            score = Math.max(score, 0.95);
        }
        boolean risky = risk == Risk.ELEVATED || risk == Risk.HIGH || risk == Risk.CONFIRMED_CAMPAIGN;
        String scam = risky && prose(kind) ? name(text, known, ai) : null;
        if (scam != null) signals.replaceAll(s -> s.code().equals("READS_LIKE_SCAM") ? new Signal("RESEMBLES_SCAM", s.weight(), Map.of("family", scam), null) : s);
        String category = Categories.NONE.name();
        if (risky) {
            if (intel.campaignCategory() != null && campaign != null) category = intel.campaignCategory();
            else if (scam != null) category = KINDS.category(scam);
            else if (ai.isPresent() && !ai.get().category().equals("NONE")) category = ai.get().category();
            else category = Categories.from(Lexicon.find(TextNormalizer.normalize(text))).name();
        }
        signals.sort((a, b) -> Double.compare(Math.abs(b.weight()), Math.abs(a.weight())));
        return new Analysis(risk, Math.round(score * 100) / 100.0, category, TextNormalizer.detect(text).name(), signals, intel.indicators(), campaign,
            ai.map(AiAssessment::score).orElse(null), reputation, verified, ai.isPresent() ? "RULES_AI" : "RULES", ai.map(AiAssessment::explanation).orElse(null),
            actions(risk, category, signals), ai.map(AiAssessment::model).orElse(null), ai.isPresent() ? AiRouter.PROMPT_VERSION : null, scam);
    }

    /** Which scam this is: a near copy first, then what fiQ recognises in any wording, then the model's choice among fiQ's guesses. */
    private static String name(String text, KnownScam known, Optional<AiAssessment> ai) {
        if (known != null && known.similarity() >= SAME_SCAM) return known.family();
        return KINDS.of(text).map(ScamKinds.Guess::family).or(() -> ai.map(AiAssessment::scam)).orElse(known == null ? null : known.family());
    }

    public static boolean prose(Kind kind) {
        return kind != Kind.URL && kind != Kind.PHONE && kind != Kind.RIB;
    }

    /** Nothing suspicious found is only reassuring when there was enough to look at. */
    private static Risk quiet(Kind kind, String text, List<Signal> signals, Optional<AiAssessment> ai) {
        if (signals.stream().anyMatch(s -> s.code().equals("SAFETY_NOTICE") || s.code().equals("OFFICIAL_DOMAIN"))) return Risk.LOW;
        if (EnumSet.of(Kind.URL, Kind.PHONE, Kind.RIB).contains(kind)) return Risk.UNKNOWN;
        if (ai.isPresent() && ai.get().score() < 0.25) return Risk.LOW;
        double wording = RuleEngine.WORDING.score(text);
        if (RuleEngine.unknownLink(text) || (ai.isEmpty() && wording > RuleEngine.READS_ORDINARY && (wording > 0.5 || RuleEngine.sensitive(text)))) return Risk.UNKNOWN;
        return text.strip().split("\\s+").length < 4 ? Risk.UNKNOWN : Risk.LOW;
    }

    /** True when fiQ can answer by itself: it is more than 90% sure, or people already settled the question. */
    public static boolean settled(Analysis a, String text) {
        if (a.risk() == Risk.CONFIRMED_CAMPAIGN) return true;
        if (a.risk() == Risk.HIGH) return a.score() >= CERTAIN;
        return a.risk() == Risk.LOW && a.signals().stream().noneMatch(s -> s.weight() > 0) && RuleEngine.WORDING.score(text) <= RuleEngine.READS_ORDINARY;
    }

    public static double noisyOr(List<Signal> signals) {
        double keep = 1;
        double discount = 1;
        for (Signal s : signals) {
            if (s.weight() > 0) keep *= 1 - s.weight();
            else discount *= 1 + s.weight();
        }
        return (1 - keep) * discount;
    }

    private static List<String> actions(Risk risk, String category, List<Signal> signals) {
        if (risk == Risk.LOW) return List.of("STAY_CAUTIOUS");
        if (risk == Risk.UNKNOWN) return List.of("VERIFY_SENDER", "STAY_CAUTIOUS");
        Set<String> codes = new LinkedHashSet<>(signals.stream().map(Signal::code).toList());
        Set<String> out = new LinkedHashSet<>();
        if (codes.contains("ASKS_OTP") || codes.contains("ASKS_CREDENTIALS") || category.equals("ACCOUNT_TAKEOVER")) out.add("NEVER_SHARE_CODE");
        if (signals.stream().anyMatch(s -> s.excerpt() != null && s.excerpt().contains("[.]"))) out.add("DO_NOT_OPEN_LINK");
        if (category.equals("RELATIVE")) out.add("CALL_OLD_NUMBER");
        if (codes.contains("ASKS_MONEY") || codes.contains("DELIVERY_FEE") || codes.contains("JOB_FEE") || codes.contains("RETURN_PROMISE") || codes.contains("BLACKMAIL") || codes.contains("ADVANCE_FEE") || codes.contains("UNSEEN_RENTAL") || codes.contains("PAYS_ON_UNKNOWN_SITE") || codes.contains("UNPAID_BILL") || codes.contains("INVESTMENT_PROMISE") || codes.contains("GIFT_CARD_CODES") || codes.contains("PAY_FIRST") || codes.contains("OVERPAYMENT") || codes.contains("CURSE_FEE") || codes.contains("USES_YOUR_ACCOUNT")) out.add("DO_NOT_PAY");
        if (codes.contains("UNPAID_BILL") || codes.contains("NEW_BANK_DETAILS") || codes.contains("ASKS_APPROVAL") || category.equals("BANK_IMPERSONATION") || category.equals("GOVERNMENT") || category.equals("DELIVERY")) out.add("USE_OFFICIAL_CHANNEL");
        out.add("BLOCK_SENDER");
        return out.stream().limit(4).toList();
    }
}
