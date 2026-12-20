package ma.fiq.common.text;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Multilingual concept lexicon over {@link TextNormalizer#normalize} output. Concepts, not keywords, are what the
 * rule engine scores and what makes the built-in embedding comparable across languages.
 */
public final class Lexicon {
    public enum Concept {
        OTP, CREDENTIALS, BANK, MONEY_TRANSFER, PRIZE, URGENCY, ACCOUNT_THREAT, DELIVERY, GOVERNMENT, JOB, INVESTMENT, CHARITY,
        CLICK_LINK, RELATIVE_EMERGENCY, SECRECY, MOBILE_TOPUP, FEE, SHARE_REQUEST, SAFETY_NOTICE
    }

    private static final Map<Concept, Pattern> PATTERNS = new EnumMap<>(Concept.class);

    private static void add(Concept c, String regex) {
        PATTERNS.put(c, Pattern.compile(regex));
    }

    static {
        add(Concept.OTP, "\\botp\\b|code (?:de )?(?:verification|confirmation|securite|sms|whatsapp|recu|a 6)|verification code|\\b(?:l|had l|dak l)?\\s?code (?:li|lli) |\\blcode\\b|\\bcode d'activation|الكود|كود (?:التحقق|التاكيد|لي|اللي|ديال)|(?:رمز|الرقم|رقمك) ?(?:التحقق|التاكيد|التفعيل|السري)|الرمز|القن السري|\\bn?9en\\b|\\bcode\\b[^.]{0,40}(?:recevoir|recu\\b|\\bsms\\b|chiffres?|digits?)|\\d-?digit code|\\bl?kod\\b|الكود|كود|رمز (?:مكون|من)|(?:سته|\\b6|\\bsix|\\bstt?a)[^.]{0,12}(?:ارقام|chiffres|digits|r9am|ar9am)|\\bcode (?:par erreur|by mistake)|(?:sent|envoye)[^.]{0,15}\\bcode\\b|\\b(?:3tini|3tina|3tih|donne[zr]?|give)[^.]{0,12}\\bl?e? ?code\\b|(?:nmra|nemra|numero|نمره)[^.]{0,25}(?:f l?message|par sms|f sms|فالميساج)");
        add(Concept.CREDENTIALS, "mot de passe|password|code pin|\\bpin\\b|cvv|numero de (?:votre |la )?carte|carte bancaire|card number|identifiants?|coordonnees bancaires|كلمه (?:السر|المرور)|مودباس|رقم (?:البطاقه|لاكارط|بطاقتك)|لاكارط|الكارط|\\bl?kart\\b|cryptogramme|رقم[^.]{0,10}بطاق|معلوماتك (?:البنكيه|الشخصيه)|بياناتك|المعطيات البنكيه|modpass|mot dyal|la ?carte|lacarte|ma3loumat|info(?:s|rmations) bancaires|avec votre carte|نمره[^.]{0,12}(?:الكارط|الكارت|لاكارط)");
        add(Concept.BANK, "banque|\\bbank(?:a|ily)?\\b|\\blbank[ai]?\\b|البنك|بنك|بنكي|بنكك|المصرف|حسابك|compte (?:bancaire|est|a ete|sera)|\\bcih\\b|attijari|\\bbmce\\b|\\bbcp\\b|chaabi|wafa|barid ?bank|بريد بنك|التجاري|الشعبي|hsab(?:ek|k)?\\b|7sab(?:ek|k)?\\b|l7sab|compte dyal");
        add(Concept.MONEY_TRANSFER, "virement|transfer(?:ez|er|t)?|envo(?:yez|yer|ie)[^.]{0,25}(?:argent|dh|mad|dirham|euros?|€|dollars?|somme|montant)|(?:send|wire)[^.]{0,20}(?:\\$|\\d+ ?(?:dh|mad|euros?|€|dollars?|btc|usd))|wafacash|cash ?plus|western union|moneygram|\\brib\\b|vers(?:ez|er|ement)|send money|حول|تحويل|صيفط[^.]{0,25}(?:فلوس|درهم|الفلوس)|(?:فلوس|الفلوس|مبلغ|درهم)[^.]{0,20}(?:صيفط|حول|ارسل)|ارسل[^.]{0,20}(?:مبلغ|درهم|مال)|كاش ?بلوس|وفا ?كاش|sif[et]{1,2}[^.]{0,25}(?:flous|dh|derhem|dirham)|(?:flous|lflous)[^.]{0,20}sif|\\b7awel|\\bhawel|\\bvirer\\b|(?:aider?|preter?|avancer?|depanner?|lend|help)[^.]{0,20}\\d+ ?(?:dh|mad|euros?|dirhams?|dollars?)|\\b(?:l)?3arboun|العربون|acompte");
        add(Concept.PRIZE, "gagn(?:e|ez|ant)|felicitations?|(?:votre|ton) cadeau|cadeau (?:gratuit|offert)|tirage|loterie|tombola|you (?:have )?won|winner|prize|reward|ربحت|ربحتي|فزت|مبروك|جائزه|هديه|كادو|\\bl?[ck]ado\\b|hdiya|debloquer vos gains|tires? au sort|للفوز|الفوز ب|قرعه|rbe[7h]ti|rb7ti|mabrouk|mabrok");
        add(Concept.URGENCY, "urgent|immediatement|tout de suite|dans les (?:24|48|12) ?h|avant (?:ce soir|demain|minuit)|derniere chance|sous (?:24|48) ?h|expire|rapidement|within \\d+ hours|immediately|last chance|right now|عاجل|فورا|حالا|دابا|في اقرب|قبل (?:ما|نهايه|منتصف)|اخر فرصه|خلال \\d+ ?ساع|24 ساعه|48 ساعه|\\bdaba\\b|dghya|bzerba|9bel|qbel|f ?24|24 ?h|48 ?h|مستعجل|\\bmzroub|\\bvite\\b|offre limitee|places limitees|beaucoup de demandes|limited (?:offer|time)|بسرعه|الان|\\btoday\\b|within the hour");
        add(Concept.ACCOUNT_THREAT, "(?:compte|carte|acces)[^.]{0,30}(?:bloqu|suspend|desactiv|ferme|limite)|(?:bloqu|suspen|desactiv)[^.]{0,30}(?:compte|carte)|(?:account|apple id|profile)[^.]{0,30}(?:blocked|suspended|locked|closed|limited)|(?:حساب|بطاق|لاكارط)[^.]{0,30}(?:توقيف|ايقاف|موقوف|توقف|حظر|محظور|بلوك|سد|تسد|يتسد|اغلاق)|(?:توقيف|ايقاف|حظر|تجميد|اغلاق)[^.]{0,20}(?:حساب|بطاق)|(?:7sab|hsab|compte|carte)[^.]{0,30}(?:bloqu|bloka|tbloka|tsed|ysed|tsad|w9ef|mw9ef)|\\bt?blo[ck]a|حساب[^.]{0,30}(?:يتمسح|يتحيد|يحذف)|espace client[^.]{0,30}restreint|(?:licence|license)[^.]{0,25}expire|تبلوك|بلوكاج|(?:ligne|droits|abonnement)[^.]{0,25}(?:coup|suspend|expir)|(?:ligne|abonnement)[^.]{0,20}t?9(?:e|a)?t|poursuites?|متابعه قضائيه|judiciaire");
        add(Concept.DELIVERY, "colis|livraison|livreur|\\bposte\\b|amana|\\bdhl\\b|chronopost|aramex|parcel|package|delivery|customs|douane|طرد|شحنه|التوصيل|الديوانه|امانه|البريد|بريد المغرب|lcolis|\\bcoli\\b|barid");
        add(Concept.GOVERNMENT, "impots?|\\bdgi\\b|cnss|tresorerie|tribunal|ministere|prefecture|gendarmerie|\\bdgsn\\b|amende|infraction|narsa|moqadem|cnops|\\bamo\\b|aide sociale|soutien social|الضمان الاجتماعي|الدعم الاجتماعي|الضرائب|المحكمه|وزاره|مخالفه|الامن الوطني|المقدم|الدعم|العماله|الخزينه|da3m|dda3m|l7okouma|police|remboursement|subvention|منحه|دعم الدوله");
        add(Concept.JOB, "recrut(?:e|ement|ons)|offre d'emploi|embauche|travail (?:a domicile|depuis|en ligne)|salaire|\\bcv\\b|postulez|part[- ]time|work from home|job offer|توظيف|وظيفه|الخدمه|فرصه عمل|خدمه من الدار|الخدمه من الدار|عمل من المنزل|راتب|صالير|khedma (?:men|mn) (?:dar|ddar)|khdma|khedma|salaire");
        add(Concept.INVESTMENT, "investi(?:r|ssez|ssement|ssements)|rendement|trading|crypto|bitcoin|\\busdt\\b|forex|doubl(?:e|ez|er)[^.]{0,25}(?:argent|mise|capital)|profit|guaranteed return|استثمار|استثمر|ارباح|ربح يومي|تداول|دوبل|ضاعف|stitmar|doubl(?:i|e)? flous|rib7|arba7|gains? (?:garantis?|assures?)|اربح|(?:حط|7et|misez)[^.]{0,20}\\d+[^.]{0,30}(?:خود|khoud|recevez)");
        add(Concept.CHARITY, "\\bdons?\\b|faites un don|donation|association caritative|operation urgente[^.]{0,30}(?:enfant|malade)|صدقه|تبرع|ساعدونا|مساعده[^.]{0,20}(?:مريض|يتيم|طفل)|عمليه جراحيه|اليتامي|sada9a|tbara3|3awnou");
        add(Concept.CLICK_LINK, "clique[rz]?|click|suivez (?:ce|le) lien|(?:ce|le|sur le|via le) lien|this link|lien (?:ci|suivant)|ouvrez|اضغط|الرابط|رابط|كليكي|دخل (?:ل|لهاد|على)|ادخل|\\bkliki|\\bcliqui|\\bdkhol|\\bdkhel|lien|had lien|sign in|log in|connectez|reconnect|planifiez");
        add(Concept.RELATIVE_EMERGENCY, "(?:c'est|cest) moi[^.]{0,40}(?:nouveau|numero|telephone)|mama(?:n|ti)?\\b[^.]{0,60}(?:numero|nemra|telephone|argent)|papa[^.]{0,60}(?:numero|telephone|argent)|nouveau numero|accident|hopital|new number|الوالده|ماما[^.]{0,40}(?:نمره|تيليفون|فلوس)|نمرتي الجديده|نمره جديده|رقمي الجديد|حادثه|كسيده|محتاج|\\bm7taj|besoin d'aide|(?:je suis|suis) bloque|\\bana bloque|stuck (?:at|in)|i lost my phone|السبيطار|المستشفي|nemra (?:jdida|jdid)|nmra jdida|tilifoun (?:t)?(?:khser|kser|tser9)|sbitar|ksida|7adita");
        add(Concept.SECRECY, "ne (?:dites|dis|parlez)[^.]{0,20}(?:a personne|rien)|gardez[^.]{0,20}secret|confidentiel|don't tell|ما تقول|متقولش|ماتقولش|بلا ما تقول|لا تخبر|ma tgoul|matgoul|mat9oul|ma t9oul");
        add(Concept.MOBILE_TOPUP, "recharge|\\bjawal\\b|روشارج|تعبئه|ريشارج|rechar[jg]|شارجي|\\bcharj?gi|\\bcharji");
        add(Concept.FEE, "frais|payez|payer|reglez|regler|fee\\b|taxe|\\bpay\\b|رسوم|خلص|تخلص|اداء|ادفع|دفع|khelles|khalles|khles|lkhlas|\\bkhl{1,2}[ae]?s|recharge[rz] (?:votre|ton) (?:portefeuille|compte|solde|wallet)|(?:غير|فقط|\\bghir|seulement|\\bonly|\\bjust)[^.]{0,18}\\d+ ?(?:dh|mad|درهم|euros?|usd)");
        add(Concept.SHARE_REQUEST, "(?:envo(?:yez|ie)|communiqu(?:ez|er)|donn(?:ez|e|er)|confirm(?:ez|er)|saisi(?:ssez|r)|transmett(?:ez|re)|partag(?:ez|e)|dict(?:ez|e)[ -]|lisez[ -]moi|lis[ -]moi|read me|forward|tapez|renouvel(?:ez|er)|send|give|enter|confirm|verify|verifi(?:ez|er)|mettre a jour|update)|صيفط|سيفط|عطيني|عطينا|ارسل|اكد|ادخل|ابعث|حين|تاكيد|\\bsif[et]{0,2}\\b|\\bsifti|\\b3tini|\\b3tina|\\baked\\b|\\bakked|\\bdir\\b|\\bgo?u?l(?:na|ia|iya|ha lia)\\b|قول(?:ها|و|يها)? ?ليا|قولنا|ارسال|سجل|حدث|عطيتي|نحتاج|\\bn7taj|\\bqra lia|اعطني|اعطيني|اعطونا|زودني|شارجي|\\bchar[jg]i");
        add(Concept.SAFETY_NOTICE, "ne (?:le |la |les )?(?:communiquez|partagez|donnez|divulguez|transmettez)[^.]{0,40}(?:jamais|personne|a un tiers|pas)|ne jamais (?:le |la )?(?:communiquer|partager|donner)|never (?:share|ask|give)|do not share|don't share|jamais (?:votre|vos|de) |لا تشارك|لا تعط|لا تفصح|ما تعطيه|ماتعطيه|ما تشاركش|لا نطلب|لن نطلب|matchark|ma tchark|ma t3tih|mat3tih|personne ne vous");
    }

    /**
     * Darija has no fixed spelling: 9bl, 9bel, qbel and قبل are one word. Its consonant skeleton is, so the verbs that matter most
     * are also looked up there. Only for Darija, because French and English words lose too much without their vowels.
     */
    private static final Map<Concept, Pattern> SKELETONS = new EnumMap<>(Concept.class);

    private static final String SEND = "sft(?:h|hm|l|n|lh|hl|lhm|hlt)?(?! lk)";
    private static final String MONEY = "(?:l|d)?(?:dh|dhs|drhm|fls|mlyn|ryl)";

    static {
        SKELETONS.put(Concept.MONEY_TRANSFER, word(SEND + "(?: [a-z3]+){0,4} " + MONEY + "|" + MONEY + "(?: [a-z3]+){0,3} " + SEND));
        SKELETONS.put(Concept.SHARE_REQUEST, word(SEND + "|3t(?:n|hl|hn|nh|l)"));
        SKELETONS.put(Concept.URGENCY, word("kbl|db|dj|fsa3"));
        SKELETONS.put(Concept.FEE, word("t?xls(?: [a-z3]+){0,3} " + MONEY));
        SKELETONS.put(Concept.PRIZE, word("rbht|mbrk"));
    }

    private static Pattern word(String alternatives) {
        return Pattern.compile("(?<![a-z3])(?:" + alternatives + ")(?![a-z3])");
    }

    /** The spelling-free form, or empty when the text is not Darija. */
    public static String darijaSkeleton(String normalized) {
        return switch (TextNormalizer.detect(normalized)) {
            case DARIJA, ARABIZI, MIXED -> TextNormalizer.skeleton(normalized.replaceAll("(?<=[a-z])5(?=[a-z])", "kh"));
            default -> "";
        };
    }

    private Lexicon() {}

    public static Map<Concept, String> find(String normalized) {
        Map<Concept, String> hits = new EnumMap<>(Concept.class);
        PATTERNS.forEach((concept, pattern) -> {
            Matcher m = pattern.matcher(normalized);
            if (m.find()) hits.put(concept, m.group().strip());
        });
        String skeleton = darijaSkeleton(normalized);
        if (!skeleton.isEmpty()) {
            SKELETONS.forEach((concept, pattern) -> {
                Matcher m = pattern.matcher(skeleton);
                if (!hits.containsKey(concept) && m.find()) hits.put(concept, original(normalized, skeleton, m));
            });
        }
        return hits;
    }

    /** People should see their own words as the reason, not the skeleton. */
    private static String original(String normalized, String skeleton, Matcher m) {
        String hit = m.group().strip();
        String firstWord = hit.contains(" ") ? hit.substring(0, hit.indexOf(' ')) : hit;
        for (String w : normalized.split("[^\\p{L}\\p{N}]+")) if (TextNormalizer.skeleton(w).equals(firstWord)) return w;
        return "";
    }

    public static Optional<String> first(Concept concept, String normalized) {
        Matcher m = PATTERNS.get(concept).matcher(normalized);
        return m.find() ? Optional.of(m.group().strip()) : Optional.empty();
    }
}
