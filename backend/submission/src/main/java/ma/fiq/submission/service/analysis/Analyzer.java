package ma.fiq.submission.service.analysis;



import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import ma.fiq.common.client.ServiceClient;
import ma.fiq.common.text.Indicators;
import ma.fiq.common.text.Indicators.Indicator;
import ma.fiq.submission.model.Dto.*;
import ma.fiq.submission.service.ai.AiAssessment;
import ma.fiq.submission.service.ai.AiRouter;

/** The full pipeline for one piece of text. Every external step is optional; the rules always run. */
public class Analyzer {
    private final RuleEngine rules;
    private final RiskEngine risks;
    private final AiRouter ai;
    private final SafeUrlInspector links;
    private final DangerousLinks dangerous;
    private final ServiceClient intelligence;
    private final String pepper;

    public Analyzer(RuleEngine rules, RiskEngine risks, AiRouter ai, SafeUrlInspector links, DangerousLinks dangerous, ServiceClient intelligence, String pepper) {
        this.rules = rules;
        this.risks = risks;
        this.ai = ai;
        this.links = links;
        this.dangerous = dangerous;
        this.intelligence = intelligence;
        this.pepper = pepper;
    }

    public record AssessIndicator(String type, String value, String display) {}
    public record AssessRequest(String text, List<AssessIndicator> indicators, String scam) {}

    private static final int GUESSES = 4;
    private static final int LOOKUPS = 3; // bounds the wait when a message is full of links

    public List<Indicator> indicators(String text) {
        return Indicators.extract(text, pepper);
    }

    /** @param follow opens links to see where they lead; off for anonymous checks, so nobody can aim fiQ at a site without an account. */
    public Analysis analyze(Kind kind, String text, String locale, boolean follow) {
        List<Indicator> found = new ArrayList<>(indicators(text));
        List<Signal> signals = new ArrayList<>(rules.evaluate(text, found));
        Set<String> addresses = new LinkedHashSet<>();
        found.stream().filter(i -> i.type() == Indicators.Type.URL).limit(LOOKUPS).forEach(i -> addresses.add(i.value()));
        if (follow && links != null) {
            for (Indicator i : List.copyOf(found)) {
                if (i.type() != Indicators.Type.URL) continue;
                var trail = links.follow(i.value());
                if (trail.blocked()) signals.add(new Signal("PRIVATE_ADDRESS", 0.3, i.display()));
                if (trail.hosts().size() > 1) {
                    String last = Indicators.registrable(trail.hosts().getLast());
                    if (!last.equals(Indicators.registrable(trail.hosts().getFirst()))) {
                        addresses.add(trail.hosts().getLast());
                        signals.add(new Signal("HIDDEN_DESTINATION", 0.25, Map.of("domain", Indicators.defang(last)), i.display()));
                        Indicators.normalize(Indicators.Type.DOMAIN, last, pepper).filter(d -> !found.contains(d)).ifPresent(found::add);
                    }
                }
                break; // one link is enough to characterise a message and bounds outgoing traffic
            }
        }
        for (String a : addresses) {
            Optional<String> threat = dangerous.threat(a);
            if (threat.isPresent()) {
                signals.add(new Signal("LISTED_BY_GOOGLE", 0.7, Map.of("source", "Google Safe Browsing", "threat", threat.get()), Indicators.defang(a)));
                break;
            }
        }
        boolean prose = RiskEngine.prose(kind);
        String scam = prose ? RiskEngine.KINDS.of(text).map(ScamKinds.Guess::family).orElse(null) : null;
        var request = new AssessRequest(Indicators.redact(text), found.stream().map(i -> new AssessIndicator(i.type().name(), i.value(), i.display())).toList(), scam);
        var intel = ask(request);
        Analysis own = risks.combine(kind, text, signals, intel, Optional.empty());
        // The language model is a second opinion for the messages fiQ hesitates about, not a step every message must wait for.
        if (!prose || RiskEngine.settled(own, text)) return own;
        Optional<AiAssessment> model = ai.assess(Indicators.redact(text), locale, scam != null ? List.of() : RiskEngine.KINDS.likely(text, GUESSES).stream().map(ScamKinds.Guess::family).toList());
        if (model.isEmpty()) return own;
        Analysis both = risks.combine(kind, text, signals, intel, model);
        // The model gave the scam a name fiQ was not sure of: now its campaign can be found. One question to our own service, not another call to a model.
        if (scam != null || both.scam() == null || intel.campaign() != null || !both.scam().equals(model.get().scam())) return both;
        var named = ask(new AssessRequest(request.text(), request.indicators(), both.scam()));
        return named.campaign() == null ? both : risks.combine(kind, text, signals, named, model);
    }

    private RiskEngine.Intelligence ask(AssessRequest request) {
        return intelligence.callOr(RiskEngine.Intelligence.NONE, c -> c.post().uri("/internal/intelligence/assess").body(request).retrieve().body(RiskEngine.Intelligence.class));
    }
}
