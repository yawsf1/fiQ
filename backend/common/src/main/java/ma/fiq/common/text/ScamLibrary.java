package ma.fiq.common.text;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Messages written from patterns such as {@code (Pay|Send) {amt} DH}. The same pattern and number of variants always
 * give the same texts. Used twice: scams become the reference library in the database, scams and ordinary messages
 * together train the pattern model. All contacts use reserved names and unassigned numbers, so nobody real is named.
 */
public final class ScamLibrary {
    /** @param pattern number of the line it came from, unique within a file */
    public record Entry(String family, String category, String language, int pattern, String text) {}

    private static final List<String> BANKS = List.of("CIH Bank", "Attijariwafa bank", "Banque Populaire", "BMCE", "Barid Bank", "Crédit Agricole", "CFG Bank", "Crédit du Maroc");
    private static final List<String> BANKS_AR = List.of("البنك الشعبي", "التجاري وفا بنك", "بريد بنك", "بنك إفريقيا", "القرض الفلاحي", "البنك");
    private static final List<String> CITIES = List.of("Casablanca", "Rabat", "Fès", "Marrakech", "Tanger", "Agadir", "Oujda", "Meknès", "Tétouan", "Safi");
    private static final List<String> CITIES_AR = List.of("الدار البيضاء", "الرباط", "فاس", "مراكش", "طنجة", "أكادير", "وجدة", "مكناس", "تطوان");
    private static final List<String> JOBS = List.of("serveur", "caissière", "chauffeur", "agent de saisie", "infirmière", "cuisinier", "téléconseiller", "comptable");
    private static final List<String> JOBS_AR = List.of("نادل", "سائق", "محاسب", "ممرضة", "بائع", "طباخ");
    private static final List<String> BRANDS = List.of("Marjane", "Maroc Telecom", "Inwi", "Orange", "Coca-Cola", "Royal Air Maroc", "Carrefour", "Jumia", "Decathlon");
    private static final List<String> SHOPS = List.of("Marjane", "Carrefour", "Decathlon", "Zara", "Aswak Assalam", "Kitea", "Electroplanet", "Jumia");
    private static final List<String> STREAMS = List.of("Netflix", "Spotify", "Shahid", "beIN", "Disney+");
    private static final List<String> GOVERNMENT = List.of("CNSS", "Impôts", "DGI", "CNOPS", "AMO");
    private static final List<String> GOVERNMENT_AR = List.of("الضمان الاجتماعي", "المديرية العامة للضرائب", "الصندوق الوطني", "التأمين الصحي");
    private static final List<String> UTILITIES = List.of("ONEE", "Lydec", "Redal", "Amendis", "Radeema");
    private static final List<String> NAMES = List.of("Alaoui", "Benali", "Tazi", "Idrissi", "Berrada", "Chraibi");
    private static final List<String> MONTHS = List.of("janvier", "février", "mars", "avril", "mai", "juin", "septembre", "octobre", "novembre");
    private static final List<String> SITE = List.of("paiement", "amende", "colis", "espace-client", "verif", "cadeau", "gain", "service", "secure", "maroc", "dossier", "confirm", "bonus", "info", "portail");
    private static final List<String> ENDING = List.of("example", "example.com", "example.net", "example.org", "test");

    private final Random random;
    private int amount;

    private ScamLibrary(long seed) {
        random = new Random(seed);
    }

    public static List<Entry> scams(int variants) {
        return read("/library/scams.txt", variants);
    }

    public static List<Entry> ordinary(int variants) {
        return read("/library/ordinary.txt", variants);
    }

    /** Questions people ask after a result. The family is the topic of the answer. */
    public static List<Entry> questions(int variants) {
        return read("/library/questions.txt", variants);
    }

    private static List<Entry> read(String resource, int variants) {
        List<Entry> out = new ArrayList<>();
        each(resource, (family, category, language, line, pattern) -> {
            var writer = new ScamLibrary(line * 7919L);
            Set<String> texts = new LinkedHashSet<>();
            for (int i = 0; i < variants * 3 && texts.size() < variants; i++) texts.add(writer.write(pattern));
            for (String t : texts) out.add(new Entry(family, category, language, line, t));
        });
        return out;
    }

    private interface Line {
        void accept(String family, String category, String language, int line, String pattern);
    }

    private static void each(String resource, Line line) {
        String file;
        try (var in = ScamLibrary.class.getResourceAsStream(resource)) {
            file = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String family = "";
        String category = "";
        int n = 0;
        for (String l : file.split("\n")) {
            n++;
            if (l.isBlank() || l.startsWith("#")) continue;
            if (l.startsWith("@")) {
                String[] head = l.substring(1).split("\\|");
                family = head[0].strip();
                category = head[1].strip();
            } else line.accept(family, category, l.substring(0, 2), n, l.substring(3).strip());
        }
    }

    private String write(String pattern) {
        amount = 50 * (1 + random.nextInt(10));
        var out = new StringBuilder();
        int end = sequence(pattern, 0, out::append);
        if (end != pattern.length()) throw new IllegalStateException("Unbalanced brackets: " + pattern);
        return out.toString().replaceAll("\\s+", " ").replaceAll(" ([,،.؟?!])", "$1").strip();
    }

    /** Writes up to the end of this group and returns where it stopped. */
    private int sequence(String p, int at, Consumer<String> out) {
        while (at < p.length() && p.charAt(at) != ')' && p.charAt(at) != '|') {
            char c = p.charAt(at);
            if (c == '(') {
                List<String> choices = new ArrayList<>();
                do {
                    var choice = new StringBuilder();
                    at = sequence(p, at + 1, choice::append);
                    if (at >= p.length()) throw new IllegalStateException("Unbalanced brackets: " + p);
                    choices.add(choice.toString());
                } while (p.charAt(at) == '|');
                out.accept(one(choices));
                at++;
            } else if (c == '{') {
                int close = p.indexOf('}', at);
                out.accept(slot(p.substring(at + 1, close)));
                at = close + 1;
            } else {
                out.accept(String.valueOf(c));
                at++;
            }
        }
        return at;
    }

    private String slot(String name) {
        return switch (name) {
            case "amt" -> String.valueOf(amount);
            case "big" -> String.valueOf(100 * (6 + random.nextInt(90)));
            case "x2" -> String.valueOf(amount * 2);
            case "x10" -> String.valueOf(amount * (4 + random.nextInt(9)));
            case "site" -> site();
            case "siteopt" -> random.nextInt(3) == 0 ? site() : "";
            case "phone" -> "06000" + String.format("%05d", random.nextInt(100_000));
            case "rib" -> "999780" + String.format("%018d", random.nextLong(1_000_000_000_000_000L));
            case "bank" -> one(BANKS);
            case "bankar" -> one(BANKS_AR);
            case "city" -> one(CITIES);
            case "cityar" -> one(CITIES_AR);
            case "job" -> one(JOBS);
            case "jobar" -> one(JOBS_AR);
            case "brand" -> one(BRANDS);
            case "shop" -> one(SHOPS);
            case "stream" -> one(STREAMS);
            case "gov" -> one(GOVERNMENT);
            case "govar" -> one(GOVERNMENT_AR);
            case "util" -> one(UTILITIES);
            case "name" -> one(NAMES);
            case "monthname" -> one(MONTHS);
            case "mail" -> "recrutement@entreprise.example";
            case "code" -> String.format("%06d", random.nextInt(1_000_000));
            case "h" -> String.valueOf(8 + random.nextInt(15));
            case "day" -> String.valueOf(1 + random.nextInt(28));
            case "month" -> String.valueOf(1 + random.nextInt(12));
            default -> throw new IllegalStateException("Unknown slot " + name);
        };
    }

    private String site() {
        return (random.nextBoolean() ? "http://" : random.nextBoolean() ? "https://" : "") + one(SITE) + "-" + one(SITE) + random.nextInt(90) + "." + one(ENDING);
    }

    private String one(List<String> of) {
        return of.get(random.nextInt(of.size()));
    }
}
