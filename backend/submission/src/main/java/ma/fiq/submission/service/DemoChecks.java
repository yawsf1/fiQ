package ma.fiq.submission.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.common.Demo;
import ma.fiq.common.text.Indicators;
import ma.fiq.submission.model.Dto.Analysis;
import ma.fiq.submission.model.Dto.CampaignMatch;
import ma.fiq.submission.model.Dto.Kind;
import ma.fiq.submission.repository.SubmissionRepository;
import ma.fiq.submission.service.analysis.RiskEngine;
import ma.fiq.submission.service.analysis.RuleEngine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Gives the demonstration family a past. The messages are invented; the results come from the real rules, without a model. */
@Component
@ConditionalOnProperty(name = "fiq.demo", havingValue = "true")
public class DemoChecks implements ApplicationRunner {
    private record Check(String key, Demo.User user, int hoursAgo, Kind kind, String campaign, String campaignName, String text) {}

    private static final List<Check> CHECKS = List.of(
        new Check("salma-parcel", Demo.SALMA, 29, Kind.TEXT, "parcel", "Colis en attente", "Amana: votre colis est en attente. Payez 19 DH de frais de livraison avant ce soir sur http://amana-colis.example/payer"),
        new Check("salma-bank", Demo.SALMA, 53, Kind.TEXT, "bank", "Compte bancaire suspendu", "Votre compte bancaire est suspendu. Confirmez vos identifiants sous 24h sur http://banque-securite.example/login"),
        new Check("salma-friend", Demo.SALMA, 75, Kind.TEXT, null, null, "Salut Salma, on se retrouve à 18h devant le cinéma ? J'ai pris les billets."),
        new Check("salma-ad", Demo.SALMA, 170, Kind.TEXT, null, null, "Votre facture d'électricité est impayée, coupure sous 24h, réglez sur facture-elec.example"),
        new Check("salma-number", Demo.SALMA, 260, Kind.PHONE, null, null, "0600000091"),
        new Check("fatima-code", Demo.FATIMA, 20, Kind.TEXT, "otp", "Le code envoyé par erreur", "سلام خويا عافاك وصلك واحد الكود بالغلط فالواتساب صيفطو ليا دابا ضروري"),
        new Check("karim-job", Demo.KARIM, 46, Kind.TEXT, "job", "Travail à domicile payé d’avance", "فرصة عمل من المنزل براتب 6000 درهم فالأسبوع. خلص 150 درهم ديال الملف فكاش بلوس 0600000023"));

    private final SubmissionRepository submissions;
    private final String pepper;

    public DemoChecks(SubmissionRepository submissions, @Value("${fiq.pepper}") String pepper) {
        this.submissions = submissions;
        this.pepper = pepper;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (submissions.hasDemo()) return; // a deleted example stays deleted
        for (Check c : CHECKS) {
            UUID id = Demo.id("check:" + c.key);
            var match = c.campaign == null ? null : new CampaignMatch(Demo.id("campaign:" + c.campaign), c.campaignName, "VERIFIED", 0.97, 1, 40, false);
            Analysis a = new RiskEngine().combine(c.kind, c.text, new RuleEngine().evaluate(c.text, Indicators.extract(c.text, pepper)), new RiskEngine.Intelligence(List.of(), match, null, null), Optional.empty());
            Instant at = Instant.now().minus(Duration.ofHours(c.hoursAgo));
            submissions.createDemo(id, c.user.id(), "demo:" + c.key, c.kind, c.text, c.user.language(), a, match, at);
        }
    }
}
