package ma.fiq.intelligence.repository;



import java.util.List;
import java.util.Random;
import java.util.UUID;
import ma.fiq.common.Demo;
import ma.fiq.common.text.Indicators;
import ma.fiq.common.text.TextNormalizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * What the radar could hold three years after launch. Wholly synthetic, deterministic and flagged {@code demo}: 400
 * campaigns that grow with adoption and follow the calendar. Written set by set, so a clean start stays quick.
 */
@Repository
@ConditionalOnProperty(name = "fiq.demo", havingValue = "true")
public class DemoHistory {
    public static final int DAYS = 1095;
    public static final UUID FIRST = Demo.id("history:0");
    private static final int CAMPAIGNS = 400;

    /** {@code peak} is the month in which this kind of scam is busiest. {@code %s} becomes the campaign's own site or number. */
    private record Family(String name, String category, int peak, String kind, String... texts) {}

    private static final List<Family> FAMILIES = List.of(
        new Family("Colis bloqué", "DELIVERY", 11, "DOMAIN", "Votre colis est bloqué. Réglez 19 DH de frais sur %s avant ce soir", "الطرد ديالك محبوس، خلص 19 درهم من هنا %s", "lcolis dyalk m7bous, khelles 19 dh f %s"),
        new Family("Compte bancaire à confirmer", "BANK_IMPERSONATION", 1, "DOMAIN", "Votre compte sera suspendu. Confirmez vos identifiants sur %s", "حسابك البنكي سيتم إيقافه. أكد معلوماتك عبر %s", "compte dyalk ghadi ytbloka, aked ma3loumat f %s"),
        new Family("Code envoyé par erreur", "ACCOUNT_TAKEOVER", 7, "PHONE", "J'ai envoyé mon code sur votre numéro par erreur, renvoyez-le au %s", "وصلك كود بالغلط عافاك صيفطو ليا ف %s", "wslek wa7d lcode bla ma n9sed, sifto lia f %s"),
        new Family("Nouveau numéro d’un proche", "RELATIVE", 8, "PHONE", "Maman c'est mon nouveau numéro %s, envoie 2000 DH vite", "ماما هادي نمرتي الجديدة %s صيفطي ليا 2000 درهم", "mama hadi nemra jdida %s sifti lia 2000 dh daba"),
        new Family("Emploi contre frais de dossier", "JOB_OFFER", 9, "PHONE", "Travail à domicile bien payé. Versez 150 DH de dossier au %s", "خدمة من الدار، خلص 150 درهم ديال الملف ف %s", "khedma mn dar, khelles 150 dh dyal dossier f %s"),
        new Family("Gains garantis", "INVESTMENT", 2, "RIB", "Doublez votre argent en 48 h, versement sur le RIB %s", "ضاعف فلوسك ف48 ساعة، صيفط للحساب %s", "doubel flousk f 48h, versement f RIB %s"),
        new Family("Tirage au sort", "PRIZE", 12, "DOMAIN", "Vous avez gagné un téléphone, confirmez vos informations sur %s", "مبروك ربحتي تيليفون، أكد معلوماتك ف %s", "mabrouk rbe7ti telephone, dkhel l %s"),
        new Family("Aide sociale", "GOVERNMENT", 3, "DOMAIN", "Validez votre carte sur %s pour recevoir votre aide", "أكد رقم البطاقة عبر %s باش توصل بالدعم", "bach tchd da3m aked lacarte f %s"),
        new Family("Mouton de l’Aïd à petit prix", "OTHER", 5, "RIB", "Mouton livré avant l'Aïd, avance de 800 DH sur le RIB %s", "حولي العيد حتى لباب الدار، تسبيق 800 درهم ف %s", "7awli l3id livraison, avance 800 dh f RIB %s"),
        new Family("Location de vacances", "OTHER", 7, "RIB", "Appartement bord de mer, réservez avec 1000 DH sur le RIB %s", "شقة قدام البحر، حجز ب1000 درهم ف %s", "appart 7da lb7er, reservation 1000 dh f RIB %s"),
        new Family("Collecte non vérifiée", "CHARITY", 3, "PHONE", "Aidez un enfant malade, envoyez vos dons au %s", "ساعدو طفل مريض، صيفطو ف %s", "3awnou wa7d tfel mrid, sifto f %s"),
        new Family("Facture impayée", "GOVERNMENT", 10, "DOMAIN", "Facture impayée, coupure sous 24 h. Réglez sur %s", "فاتورة غير مخلصة، خلص قبل 24 ساعة ف %s", "facture ma mkhelsach, khelles f %s"));
    private static final String[] REGIONS = {"CASABLANCA_SETTAT", "CASABLANCA_SETTAT", "CASABLANCA_SETTAT", "CASABLANCA_SETTAT", "CASABLANCA_SETTAT", "CASABLANCA_SETTAT", "RABAT_SALE_KENITRA", "RABAT_SALE_KENITRA", "RABAT_SALE_KENITRA", "RABAT_SALE_KENITRA",
        "FES_MEKNES", "FES_MEKNES", "FES_MEKNES", "MARRAKECH_SAFI", "MARRAKECH_SAFI", "MARRAKECH_SAFI", "TANGER_TETOUAN", "TANGER_TETOUAN", "TANGER_TETOUAN", "SOUSS_MASSA", "SOUSS_MASSA", "ORIENTAL", "ORIENTAL", "BENI_MELLAL", "BENI_MELLAL", "DRAA_TAFILALET", "GUELMIM", "LAAYOUNE", "DAKHLA"};

    private final JdbcClient jdbc;

    public DemoHistory(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Must run inside the seeder's transaction: {@code setseed} and the final totals depend on it. */
    public int write(String model, String pepper) {
        var random = new Random(36);
        jdbc.sql("select setseed(0.36)").query((r, n) -> 0).list();
        int month = java.time.LocalDate.now().getMonthValue();
        int total = 0;
        int[] wave = new int[FAMILIES.size()];
        for (int i = 0; i < CAMPAIGNS; i++) {
            // sqrt spreads starting days so that each year brings more campaigns than the one before.
            int start = Math.max(1, (int) (DAYS * (1 - Math.sqrt((i + 1) / (CAMPAIGNS + 1.0)))));
            int f = pick(random, Math.floorMod(month - 1 - start / 30, 12) + 1);
            Family family = FAMILIES.get(f);
            double adoption = 0.12 + 0.88 * Math.pow(1 - start / (double) DAYS, 1.5);
            int reports = (int) Math.max(6, Math.min(2600, 420 * adoption * Math.exp(random.nextGaussian() * 0.75)));
            // Every wave is drawn whole and only what already happened is kept, so recent days look like any others.
            int days = Math.min(6 + random.nextInt(50), 4 + 4 * start);
            UUID id = Demo.id("history:" + i);
            String status = start < 12 && random.nextInt(3) == 0 ? "CANDIDATE" : random.nextInt(25) == 0 ? "REJECTED" : "VERIFIED";
            jdbc.sql("insert into campaign(id, name, category, status, demo) values (?, ?, ?, ?, true)").params(id, family.name + " · vague " + ++wave[f], family.category, status).update();
            jdbc.sql("insert into history(target_type, target_id, action, actor, note, at) values ('CAMPAIGN', ?, 'OPENED', 'system', 'synthetic demonstration data', now() - make_interval(days => ?))").params(id, start).update();
            if (!status.equals("CANDIDATE")) {
                jdbc.sql("insert into history(target_type, target_id, action, actor, note, at) values ('CAMPAIGN', ?, ?, ?, 'Données de démonstration', now() - make_interval(days => ?))").params(id, status, Demo.IMANE.name(), Math.max(0, start - 1)).update();
            }
            String raw = switch (family.kind) {
                case "PHONE" -> "06000" + String.format("%05d", 1000 + i);
                case "RIB" -> Demo.rib("99978" + String.format("%017d", 5_000_000L + i));
                default -> "site-" + (100 + i) + ".example";
            };
            var indicator = Indicators.normalize(Indicators.Type.valueOf(family.kind), raw, pepper).orElseThrow();
            UUID indicatorId = jdbc.sql("insert into indicator(id, type, value, display, demo) values (?, ?, ?, ?, true) on conflict (type, value) do update set demo = true returning id").params(Demo.id("history-indicator:" + i), family.kind, indicator.value(), indicator.display()).query(UUID.class).single();
            String[] texts = new String[family.texts.length];
            String[] languages = new String[texts.length];
            for (int t = 0; t < texts.length; t++) {
                texts[t] = Indicators.redact(family.texts[t].formatted(raw));
                languages[t] = TextNormalizer.detect(texts[t]).name();
            }
            // Two uniform draws make a wave that rises and falls; each region weight leans towards one home region.
            int kept = jdbc.sql("""
                with r as (
                    insert into report(id, reporter, content_hash, text, language, category, risk, score, region, embedding_model, campaign_id, similarity, created_at, demo)
                    select md5(:key || n)::uuid, 'demo:' || floor(random() * :people)::int, :key || n, (cast(:texts as text[]))[t], (cast(:languages as text[]))[t], :category, case when s > 0.68 then 'HIGH' else 'ELEVATED' end, s,
                           case when random() < 0.35 then :home else (cast(:regions as text[]))[1 + floor(random() * :regionCount)::int] end, :model, :id, 0.82 + 0.17 * random(),
                           at, true
                    from (select n, 1 + floor(random() * :textCount)::int as t, round((0.6 + 0.38 * random())::numeric, 2) as s, now() - make_interval(secs => 86400.0 * (:start - :days * (random() + random()) / 2)) as at from generate_series(1, :reports) n) g
                    where at < now() - interval '1 minute'
                    returning id)
                insert into report_indicator(report_id, indicator_id) select id, :indicator from r""")
                .param("key", "demo:h" + i + ":").param("people", 4000 + (int) (90_000 * adoption)).param("texts", texts).param("languages", languages).param("category", family.category)
                .param("home", REGIONS[random.nextInt(REGIONS.length)]).param("regions", REGIONS).param("regionCount", REGIONS.length).param("model", model).param("id", id).param("start", start).param("days", days)
                .param("textCount", texts.length).param("reports", reports).param("indicator", indicatorId).update();
            total += kept;
            if (kept == 0) {
                // A wave that has not really begun yet is not a campaign.
                jdbc.sql("delete from history where target_type = 'CAMPAIGN' and target_id = ?").param(id).update();
                jdbc.sql("delete from campaign where id = ?").param(id).update();
                jdbc.sql("delete from indicator where id = ? and not exists (select 1 from sighting s where s.indicator_id = indicator.id)").param(indicatorId).update();
            }
        }
        jdbc.sql("""
            insert into sighting(indicator_id, reporter, reports, at)
            select ri.indicator_id, p.reporter, count(*), max(p.created_at) from report p join report_indicator ri on ri.report_id = p.id
            where p.content_hash like 'demo:h%' group by 1, 2 on conflict do nothing""").update();
        jdbc.sql("update indicator i set first_seen = x.first, last_seen = x.last from (select indicator_id, min(at) as first, max(at) as last from sighting group by 1) x where x.indicator_id = i.id and i.demo").update();
        jdbc.sql("""
            update campaign c set report_count = x.reports, reporter_count = x.people, first_seen = x.first, last_seen = x.last, confidence = round(((1 - exp(-x.people / 6.0)) * (0.5 + 0.5 * x.agreement))::numeric, 2)
            from (select campaign_id, count(*) as reports, count(distinct reporter) as people, min(created_at) as first, max(created_at) as last, avg(similarity) as agreement from report where content_hash like 'demo:h%' group by 1) x
            where x.campaign_id = c.id""").update();
        return total;
    }

    private static int pick(Random random, int month) {
        double[] weight = new double[FAMILIES.size()];
        double sum = 0;
        for (int i = 0; i < weight.length; i++) {
            int apart = Math.abs(FAMILIES.get(i).peak - month);
            sum += weight[i] = 1 + 5 * Math.exp(-Math.min(apart, 12 - apart));
        }
        double at = random.nextDouble() * sum;
        for (int i = 0; i < weight.length; i++) if ((at -= weight[i]) <= 0) return i;
        return 0;
    }
}
