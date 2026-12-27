package ma.fiq.intelligence.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import ma.fiq.common.Demo;
import ma.fiq.common.cache.JsonCache;
import ma.fiq.common.text.Indicators;
import ma.fiq.common.text.TextNormalizer;
import ma.fiq.intelligence.model.Dto.IndicatorRef;
import ma.fiq.intelligence.repository.CampaignRepository;
import ma.fiq.intelligence.repository.DemoHistory;
import ma.fiq.intelligence.repository.DisputeRepository;
import ma.fiq.intelligence.repository.HistoryRepository;
import ma.fiq.intelligence.repository.ReportRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Deterministic synthetic campaignService, every row flagged {@code demo}. Links use the reserved .example suffix. */
@Component
@ConditionalOnProperty(name = "fiq.demo", havingValue = "true")
public class DemoSeeder implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DemoSeeder.class);

    private record Story(String key, String scam, String name, String description, String category, String status, int reports, int startedDaysAgo, int endedDaysAgo, String[] regions, String[] texts) {}

    private static final List<Story> STORIES = List.of(
        new Story("parcel", "parcel-fee", "Colis en attente", "Faux SMS de livraison qui réclame de petits frais de douane par lien.", "DELIVERY", "VERIFIED", 92, 46, 0,
            new String[] {"CASABLANCA_SETTAT", "CASABLANCA_SETTAT", "CASABLANCA_SETTAT", "RABAT_SALE_KENITRA", "RABAT_SALE_KENITRA", "TANGER_TETOUAN", "MARRAKECH_SAFI", "FES_MEKNES", "SOUSS_MASSA"},
            new String[] {"Amana: votre colis est en attente. Payez 19 DH de frais de livraison avant ce soir sur http://amana-colis.example/payer",
                "Votre colis n'a pas pu être livré. Réglez les frais de douane (19,90 DH) ici : amana-colis.example/suivi",
                "أمانة: الطرد ديالك محبوس. خلص 19 درهم باش يوصلك من هنا amana-colis.example/payer",
                "Lcolis dyalk m7bous f douane, khelles 19 dh daba mn had lien amana-colis.example/payer"}),
        new Story("otp", "code-mistake", "Le code envoyé par erreur", "Quelqu’un prétend avoir envoyé un code WhatsApp par erreur pour voler le compte.", "ACCOUNT_TAKEOVER", "VERIFIED", 71, 38, 0,
            new String[] {"FES_MEKNES", "FES_MEKNES", "CASABLANCA_SETTAT", "CASABLANCA_SETTAT", "ORIENTAL", "BENI_MELLAL", "RABAT_SALE_KENITRA", "DRAA_TAFILALET"},
            new String[] {"سلام خويا عافاك وصلك واحد الكود بالغلط فالواتساب صيفطو ليا دابا ضروري",
                "salam khoya 3afak wslek wa7d lcode f whatsapp bla ma n9sed sifto lia daba darori",
                "Bonjour, j'ai envoyé mon code de vérification WhatsApp sur votre numéro par erreur, envoyez-le moi vite svp",
                "سلام ختي وصلك كود ديال 6 أرقام بالغلط عافاك صيفطيه ليا دابا"}),
        new Story("bank", "bank-suspended", "Compte bancaire suspendu", "Messages imitant une banque pour obtenir identifiants et codes.", "BANK_IMPERSONATION", "VERIFIED", 64, 55, 1,
            new String[] {"CASABLANCA_SETTAT", "CASABLANCA_SETTAT", "RABAT_SALE_KENITRA", "RABAT_SALE_KENITRA", "TANGER_TETOUAN", "MARRAKECH_SAFI", "ORIENTAL"},
            new String[] {"Votre compte bancaire est suspendu. Confirmez vos identifiants sous 24h sur http://banque-securite.example/login",
                "البنك: تم إيقاف حسابك. أكد معلوماتك البنكية خلال 24 ساعة عبر الرابط banque-securite.example/login",
                "lbank: compte dyalk ghadi ytbloka, aked ma3loumat dyalk daba f banque-securite.example/login"}),
        new Story("relative", "new-number", "Maman, j’ai changé de numéro", "Un inconnu se fait passer pour un enfant ou un proche et demande un virement urgent.", "RELATIVE", "CANDIDATE", 37, 19, 0,
            new String[] {"MARRAKECH_SAFI", "MARRAKECH_SAFI", "SOUSS_MASSA", "CASABLANCA_SETTAT", "RABAT_SALE_KENITRA", "GUELMIM"},
            new String[] {"Maman c'est moi, mon téléphone est cassé, voici mon nouveau numéro 0600000017. J'ai besoin d'un virement de 2000 DH urgent",
                "ماما هادي نمرتي الجديدة 0600000017 تيليفوني تهرس، صيفطي ليا 2000 درهم فكاش بلوس دابا ضروري",
                "mama hadi nemra jdida dyali 0600000017, sifti lia 2000 dh f cash plus daba darori"}),
        new Story("job", "job-fee", "Travail à domicile payé d’avance", "Fausse offre d’emploi qui demande des frais de dossier.", "JOB_OFFER", "VERIFIED", 48, 52, 3,
            new String[] {"ORIENTAL", "ORIENTAL", "FES_MEKNES", "BENI_MELLAL", "CASABLANCA_SETTAT", "TANGER_TETOUAN", "DRAA_TAFILALET"},
            new String[] {"Recrutement urgent : travail à domicile, salaire 6000 DH par semaine. Payez 150 DH de frais de dossier via Wafacash au 0600000023",
                "فرصة عمل من المنزل براتب 6000 درهم فالأسبوع. خلص 150 درهم ديال الملف فكاش بلوس 0600000023",
                "khedma mn dar salaire 6000 dh f simana, khelles 150 dh dyal dossier f cash plus 0600000023"}),
        new Story("invest", "return-promise", "Doublez votre argent en 48 h", "Promesse de gains garantis en crypto via un faux site.", "INVESTMENT", "VERIFIED", 43, 58, 6,
            new String[] {"CASABLANCA_SETTAT", "CASABLANCA_SETTAT", "TANGER_TETOUAN", "TANGER_TETOUAN", "SOUSS_MASSA", "RABAT_SALE_KENITRA"},
            new String[] {"Investissez 500 DH et doublez votre argent en 48h, profit garanti. Inscription : http://rendement-rapide.example/vip",
                "استثمر 500 درهم وربح 1000 فـ48 ساعة أرباح مضمونة دخل لهاد الرابط rendement-rapide.example/vip",
                "stitmar 500 dh w rbe7 1000 f 48h arba7 madmouna dkhol rendement-rapide.example/vip",
                "Placement garanti : versez 500 DH par virement sur le RIB " + Demo.RIB_REPORTED + " et doublez votre argent en 48h"}),
        new Story("prize", "prize", "Vous avez gagné un téléphone", "Faux tirage au sort d’opérateur ou de supermarché.", "PRIZE", "VERIFIED", 39, 60, 24,
            new String[] {"BENI_MELLAL", "MARRAKECH_SAFI", "DRAA_TAFILALET", "FES_MEKNES", "CASABLANCA_SETTAT"},
            new String[] {"Félicitations ! Vous avez gagné un téléphone au tirage. Cliquez ici pour confirmer vos informations : cadeau-tirage.example/gagnant",
                "مبروك ربحتي تيليفون فالقرعة كليكي هنا باش تأكد معلوماتك cadeau-tirage.example/gagnant",
                "mabrouk rbe7ti telephone, kliki hna bach taked ma3loumat cadeau-tirage.example/gagnant"}),
        new Story("aid", "social-aid", "Aide sociale à valider", "Faux message administratif sur le versement d’une aide.", "GOVERNMENT", "CANDIDATE", 28, 14, 0,
            new String[] {"DRAA_TAFILALET", "BENI_MELLAL", "SOUSS_MASSA", "SOUSS_MASSA", "ORIENTAL", "LAAYOUNE"},
            new String[] {"الدعم الاجتماعي: باش توصل بالدعم ديالك أكد رقم البطاقة والمعلومات عبر الرابط aide-sociale.example/valider قبل غدا",
                "da3m: bach tchd da3m dyalk aked ma3loumat w ra9m lacarte f aide-sociale.example/valider",
                "Aide sociale : confirmez votre carte bancaire pour recevoir le versement sur aide-sociale.example/valider avant demain"}),
        new Story("charity", "charity", "Opération urgente pour un enfant", "Collecte non vérifiée diffusée dans des groupes.", "CHARITY", "CANDIDATE", 17, 26, 8,
            new String[] {"FES_MEKNES", "RABAT_SALE_KENITRA", "CASABLANCA_SETTAT"},
            new String[] {"عاجل ساعدونا طفل مريض محتاج عملية جراحية صيفطو الفلوس فكاش بلوس 0600000041 الله يجازيكم",
                "Urgent faites un don pour l'opération d'un enfant malade, envoyez l'argent par Cash Plus au 0600000041"}));

    private static final String[] LOOSE = {
        "Votre chauffeur est en route, payez la course d'avance sur ce lien taxi-rapide.example",
        "مبروك ربحتي رحلة لتركيا صيفط رقم لاكارط باش نأكدو ليك",
        "salam 3ndi iphone jdid b 1000 dh sift lia avance f wafacash daba",
        "Votre facture d'électricité est impayée, coupure sous 24h, réglez sur facture-elec.example"};

    private final ReportRepository reports;
    private final CampaignRepository campaigns;
    private final DisputeRepository disputes;
    private final HistoryRepository history;
    private final DemoHistory demoHistory;
    private final CampaignService campaignService;
    private final ReputationService reputation;
    private final Embeddings embeddings;
    private final String pepper;
    private final TransactionTemplate tx;
    private final JsonCache cache;

    public DemoSeeder(ReportRepository reports, CampaignRepository campaigns, DisputeRepository disputes, HistoryRepository history, DemoHistory demoHistory, CampaignService campaignService, ReputationService reputation, Embeddings embeddings, @Value("${fiq.pepper}") String pepper, TransactionTemplate tx, JsonCache cache) {
        this.reports = reports;
        this.campaigns = campaigns;
        this.disputes = disputes;
        this.history = history;
        this.demoHistory = demoHistory;
        this.campaignService = campaignService;
        this.reputation = reputation;
        this.embeddings = embeddings;
        this.pepper = pepper;
        this.tx = tx;
        this.cache = cache;
    }

    @Override
    public void run(ApplicationArguments args) {
        tx.executeWithoutResult(s -> {
            if (!reports.hasDemo()) stories();
            // Installations seeded before fiQ knew scams by name learn the names of these examples.
            for (Story story : STORIES) {
                UUID id = Demo.id("campaign:" + story.key);
                if (reports.nameDemo(id, story.scam) > 0) campaigns.refresh(id);
            }
        });
        // The long part runs after the service is up, so a first start never looks like a failed one.
        Thread.ofVirtual().name("demo-history").start(this::history);
    }

    /** Checked on its own, so an installation that already has the first stories gains the history and keeps its own reports. */
    private void history() {
        try {
            tx.executeWithoutResult(s -> {
                if (campaigns.exists(DemoHistory.FIRST)) return;
                log.info("Writing three years of synthetic history; it appears on the radar when complete");
                int written = demoHistory.write(embeddings.model(), pepper);
                cache.evict("public:");
                log.info("Seeded {} reports of synthetic history", written);
            });
        } catch (RuntimeException e) {
            log.error("The synthetic history was not written. fiQ works without it; restart the service to try again.", e);
        }
    }

    private void stories() {
        var random = new Random(2026);
        Instant now = Instant.now();
        int people = 0;
        for (Story s : STORIES) {
            UUID campaign = Demo.id("campaign:" + s.key);
            campaigns.createDemo(campaign, s.name, s.description, s.category, s.status);
            String[] vectors = new String[s.texts.length];
            for (int i = 0; i < vectors.length; i++) vectors[i] = Embeddings.literal(embeddings.embed(Indicators.redact(s.texts[i])));
            int span = s.startedDaysAgo - s.endedDaysAgo;
            for (int i = 0; i < s.reports; i++) {
                String text = s.texts[i < s.texts.length ? i : random.nextInt(s.texts.length)];
                int t = List.of(s.texts).indexOf(text);
                // Campaigns swell towards a peak in their last third, then fade.
                double position = Math.min(0.999, Math.max(0, 0.68 + random.nextGaussian() * 0.24));
                Instant at = now.minus(Duration.ofDays(s.endedDaysAgo)).minus(Duration.ofMinutes((long) ((1 - position) * span * 1440) + random.nextInt(180)));
                insert(campaign, s.scam, s.category, text, vectors[t], s.regions[random.nextInt(s.regions.length)], "citizen:" + people++, at, "demo:" + s.key + ":" + i, 0.78 + random.nextInt(20) / 100.0);
            }
            campaigns.refresh(campaign);
            history.add("CAMPAIGN", campaign, "OPENED", "system", "synthetic demonstration data");
            if (s.status.equals("VERIFIED")) history.add("CAMPAIGN", campaign, "VERIFIED", Demo.IMANE.name(), "Indicateurs concordants, plusieurs régions (démo)");
        }
        String[] categories = {"OTHER", "PRIZE", "OTHER", "OTHER"};
        for (int i = 0; i < 22; i++) {
            String text = LOOSE[i % LOOSE.length];
            insert(null, null, categories[i % LOOSE.length], text, Embeddings.literal(embeddings.embed(text)), ma.fiq.common.Region.values()[random.nextInt(12)].name(), "citizen:" + people++, now.minus(Duration.ofHours(random.nextInt(24 * 55))), "demo:loose:" + i, 0.5);
        }
        Indicators.normalize(Indicators.Type.PHONE, "0600000041", pepper).flatMap(i -> reputation.find("PHONE", i.value())).ifPresent(i ->
            disputes.createDemo(Demo.id("dispute:1"), i.id(), Demo.YASSIR.id(), "Ce numéro appartient à une association que je connais. (démo)"));
        log.info("Seeded {} synthetic reports", people);
    }

    private void insert(UUID campaign, String scam, String category, String text, String vector, String region, String person, Instant at, String key, double score) {
        UUID id = Demo.id(key);
        String reporter = campaignService.pseudonym(Demo.id(person));
        reports.insert(id, reporter, key, Indicators.redact(text), TextNormalizer.detect(text).name(), category, score >= 0.68 ? "HIGH" : "ELEVATED", score, region, vector, embeddings.model(), campaign, campaign == null ? null : 0.9, at, true, scam, campaign == null ? null : "DETAIL");
        for (var i : Indicators.extract(text, pepper)) reports.link(id, reputation.sight(new IndicatorRef(i.type().name(), i.value(), i.display()), reporter, at, true));
    }
}
