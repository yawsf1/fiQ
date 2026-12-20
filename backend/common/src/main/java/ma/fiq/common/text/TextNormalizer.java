package ma.fiq.common.text;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Normalisation for Darija (both scripts), Arabic and French, plus lightweight language identification. */
public final class TextNormalizer {
    public enum Language { DARIJA, ARABIZI, ARABIC, FRENCH, ENGLISH, MIXED, UNKNOWN }

    private static final Pattern MARKS = Pattern.compile("[\\u064B-\\u0652\\u0670\\u0640\\p{M}]");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Set<String> DARIJA = Set.of("ديال", "ديالك", "واش", "دابا", "راه", "بزاف", "غادي", "باش", "عافاك", "خويا", "ختي", "شي", "هاد", "كاين", "فلوس", "الفلوس", "صيفط", "صيفطي", "سيفط", "عيط", "كليكي", "ربحتي", "راك", "ماشي", "دير", "ديري", "لقيت", "بغيت", "عندي", "عندك", "حيت", "فين", "كيفاش", "شحال", "طونوبيل", "ليا", "ليك", "دخل", "مزيان", "هادي", "نتا", "نتي", "اللي", "صافي");
    private static final Set<String> ARABIZI = Set.of("wach", "dyal", "dyalk", "dyali", "daba", "bzaf", "ghadi", "bach", "3afak", "afak", "khoya", "khti", "chi", "had", "kayn", "flous", "lflous", "sift", "sifet", "sifti", "3ayet", "3ayt", "rbe7ti", "rbehti", "rak", "rah", "machi", "dir", "diri", "l9it", "bghit", "3ndi", "3andi", "3andek", "3ndk", "hit", "fin", "kifach", "ch7al", "lia", "lik", "dkhol", "dkhel", "mezyan", "mzyan", "safi", "salam", "hada", "hadi", "li", "chno", "labas", "ghda", "lyoum", "lbank", "lbanka", "nta", "nti", "ila", "men", "mn", "3la", "f", "kliki", "na9ra", "lien", "hna", "wla", "ma", "khassek", "khasek", "kolchi", "ana");
    private static final Set<String> FRENCH = Set.of("le", "la", "les", "des", "du", "de", "votre", "vous", "est", "sur", "pour", "avec", "un", "une", "et", "en", "cliquez", "compte", "bonjour", "nous", "avez", "pas", "ne", "colis", "ce", "cette", "veuillez", "merci", "dans", "au", "aux", "je", "tu", "ton", "sera", "par", "qui", "que", "mon", "suis");
    private static final Set<String> ENGLISH = Set.of("the", "your", "you", "is", "are", "to", "and", "of", "for", "has", "have", "click", "please", "account", "with", "this", "will", "been", "our", "we", "here", "now", "be", "not", "from");

    private TextNormalizer() {}

    public static String westernDigits(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '٠' && c <= '٩') c = (char) ('0' + c - '٠');
            else if (c >= '۰' && c <= '۹') c = (char) ('0' + c - '۰');
            if (c == '\u200B' || c == '\u200C' || c == '\u200D' || c == '\u200E' || c == '\u200F' || c == '\uFEFF' || (c >= '\u202A' && c <= '\u202E') || (c >= '\u2066' && c <= '\u2069')) continue;
            out.append(c);
        }
        return out.toString();
    }

    /** Lowercase, accent-free, with Arabic letter variants unified and disguised spellings undone, see {@link Disguise}. */
    public static String normalize(String raw) {
        return SPACES.matcher(Disguise.reveal(plain(raw)).text()).replaceAll(" ").strip();
    }

    /** The first word somebody took care to hide, readable again. Empty for text written normally. */
    public static Optional<String> disguised(String raw) {
        return Disguise.reveal(plain(raw)).word();
    }

    /** Letters of another alphabet stand in for Latin ones. No keyboard does that by accident. */
    public static boolean imitatesLetters(String raw) {
        return Disguise.reveal(plain(raw)).foreign();
    }

    private static String plain(String raw) {
        String s = Normalizer.normalize(westernDigits(raw), Normalizer.Form.NFKD);
        s = MARKS.matcher(s).replaceAll("").toLowerCase(Locale.ROOT);
        return s.replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ٱ', 'ا').replace('ى', 'ي').replace('ة', 'ه')
            .replace('ڤ', 'ف').replace('پ', 'ب').replace('گ', 'ك').replace('ڭ', 'ك').replace('’', '\'').replace('œ', 'o');
    }

    public static Language detect(String raw) {
        String s = normalize(raw.replaceAll("(?i)(https?://|www\\.)\\S+", " "));
        int arabic = 0;
        int latin = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u0600' && c <= '\u06FF') arabic++;
            else if (c >= 'a' && c <= 'z') latin++;
        }
        if (arabic + latin < 3) return Language.UNKNOWN;
        int darija = 0;
        int arabizi = 0;
        int french = 0;
        int english = 0;
        for (String w : s.split("[^\\p{L}\\p{N}]+")) {
            if (DARIJA.contains(w) || (w.length() > 3 && w.startsWith("و") && DARIJA.contains(w.substring(1)))) darija++;
            if (ARABIZI.contains(w) || w.matches("(?=.*[a-z])(?=.*[379])[a-z379]{3,}")) arabizi++;
            if (FRENCH.contains(w)) french++;
            if (ENGLISH.contains(w)) english++;
        }
        double ratio = arabic / (double) (arabic + latin);
        if (ratio > 0.2 && ratio < 0.8 && latin > 12) return Language.MIXED;
        if (ratio >= 0.5) return darija > 0 ? Language.DARIJA : Language.ARABIC;
        if (arabizi >= 2 && french >= 3 && Math.abs(arabizi - french) <= 2) return Language.MIXED;
        if (arabizi > 0 && arabizi >= french && arabizi >= english) return Language.ARABIZI;
        if (french > 0 && french >= english) return Language.FRENCH;
        if (english > 0) return Language.ENGLISH;
        return Language.UNKNOWN;
    }

    /**
     * Script-independent consonant skeleton: "صيفط الكود" and "sifet lcode" land close together, so the same
     * campaign is recognised whether it is written in Arabic letters or Arabizi.
     */
    public static String skeleton(String raw) {
        String s = normalize(raw.replaceAll("(?i)(https?://|www\\.)\\S+", " "));
        s = s.replace("sh", "c").replace("ch", "c").replace("kh", "x").replace("gh", "g").replace("ph", "f").replace("qu", "k");
        StringBuilder out = new StringBuilder(s.length());
        char last = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = map(s.charAt(i));
            if (c == 0 || (c == last && c != ' ')) continue;
            if (c == ' ' && (out.isEmpty() || last == ' ')) continue;
            out.append(c);
            last = c;
        }
        return out.toString().strip();
    }

    private static char map(char c) {
        return switch (c) {
            case 'ب', 'p' -> 'b';
            case 'ت', 'ط', 'ث' -> 't';
            case 'ج', 'g' -> 'j';
            case 'ح', '7' -> 'h';
            case 'خ' -> 'x';
            case 'د', 'ذ', 'ض', 'ظ' -> 'd';
            case 'ر' -> 'r';
            case 'ز' -> 'z';
            case 'س', 'ص' -> 's';
            case 'ش' -> 'c';
            case 'ع' -> '3';
            case 'غ' -> 'j';
            case 'ف', 'v' -> 'f';
            case 'ق', 'ك', '9', 'q' -> 'k';
            case 'ل' -> 'l';
            case 'م' -> 'm';
            case 'ن' -> 'n';
            case 'ه' -> 'h';
            case 'ا', 'و', 'ي', 'ء', 'ئ', 'ؤ', 'a', 'e', 'i', 'o', 'u', 'y', 'w' -> 0;
            default -> Character.isLetter(c) ? c : c == '3' ? '3' : Character.isDigit(c) ? 0 : ' ';
        };
    }
}
