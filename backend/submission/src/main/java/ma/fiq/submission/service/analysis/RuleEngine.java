package ma.fiq.submission.service.analysis;



import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import ma.fiq.common.text.Indicators;
import ma.fiq.common.text.Indicators.Indicator;
import ma.fiq.common.text.Lexicon;
import ma.fiq.common.text.Lexicon.Concept;
import ma.fiq.common.text.TextNormalizer;
import ma.fiq.submission.model.Dto.Signal;

/**
 * Deterministic evidence. Weights are probabilities combined with noisy-or in {@link RiskEngine}; a negative weight
 * discounts. Single words score little: what matters is a request combined with a lever.
 */
public class RuleEngine {
    /** Above this, the wording alone is a reason to warn; calibrated on kinds of scam left out of the model's training. */
    public static final double READS_LIKE_SCAM = 0.85;
    public static final double NEARLY_CERTAIN = 0.90;
    /** Below this, fewer than one scam in a hundred was ever scored, even of kinds left out of the training. */
    public static final double READS_ORDINARY = 0.05;
    private static final double WARNING_AT_MOST = 0.30;
    public static final PatternModel WORDING = PatternModel.load();

    public static final Set<String> OFFICIAL = Set.of("attijariwafabank.com", "cihbank.ma", "groupebcp.com", "banquepopulaire.ma", "chaabinet.ma", "bankofafrica.ma", "albaridbank.ma", "creditdumaroc.ma",
        "poste.ma", "cnss.ma", "inwi.ma", "orange.ma", "iam.ma", "oncf.ma", "google.com", "youtube.com", "facebook.com", "instagram.com", "whatsapp.com", "apple.com", "microsoft.com", "wikipedia.org", "jumia.ma", "glovoapp.com", "avito.ma", "royalairmaroc.com", "dhl.com", "aramex.com");
    private static final Set<String> SHORTENERS = Set.of("bit.ly", "tinyurl.com", "t.co", "is.gd", "cutt.ly", "rb.gy", "goo.gl", "ow.ly", "shorturl.at", "tiny.cc", "s.id");
    private static final Pattern BRANDS = Pattern.compile("attijari|wafa(?:bank|cash)|\\bcih|banque-?populaire|chaabi|bmce|bankofafrica|barid|poste-?maroc|maroc-?poste|\\bposte|amana|cnss|inwi|orange|maroc-?telecom|\\biam|impots|\\bdgi|narsa|jumia|glovo|whatsapp|paypal|\\bdhl|netflix|\\bapple|icloud|microsoft|facebook|instagram|bank");
    private static final Pattern REMOTE_ACCESS = Pattern.compile("any ?desk|team ?viewer|rust ?desk|quick ?support");
    private static final Pattern GUARANTEED = Pattern.compile("garanti|guaranteed|sans (?:aucun )?risque|مضمون|madmoun|100 ?%");
    private static final Pattern CHAIN = Pattern.compile("(?:ارسل|انشر|صيفط|بارطاجي) (?:هذه |هاد )?(?:ال)?(?:رساله|ميساج)|(?:transferez|partagez|envoyez) ce message|forward this (?:message )?to|(?:sift|partage[rz]?) (?:l )?had (?:l)?message");
    private static final Pattern FORTUNE = Pattern.compile("personne de confiance|trust(?:ed|worthy) person|شخص (?:امين|ثقه)|business proposal|heritage de|inheritance|ورثت|(?:valise|malle) (?:de|pleine)|package of (?:gold|money)|تركه|نقل اموال|transferer (?:ma|mes|une) (?:fortune|fonds)|(?:veuve|widow|ارمله|سرطان|cancer)[^.]{0,80}(?:fortune|heritage|trust|confiance|اموال|امين|donner|give)");
    private static final Pattern UNPAID_BILL = Pattern.compile("(?:facture|abonnement|\\bdette)[^.]{0,50}(?:impaye|non paye|en retard|coup(?:ure|e))|(?:unpaid|overdue) (?:bill|invoice)|(?:bill|invoice)[^.]{0,40}(?:unpaid|overdue|cut off|disconnect)"
        + "|(?:فاتور|الضو|الكهرباء)[^.]{0,50}(?:غير م(?:خلص|ؤدا|ودا|دفوع)|ما ?(?:ت)?خلص|قطع|تقطع)|(?:fa[ck]?tou?ra|\\bddo\\b)[^.]{0,50}(?:ma ?(?:t)?kh(?:e|a)?ls|mkh(?:e|a)?lsa|[yt]t?9(?:e|a)?t{1,2}[e3a])");
    private static final Pattern FAKE_SUPPORT = Pattern.compile("(?:virus|infecte|pirate|hacked|infected|فيروس|مخترق)[^.]{0,80}(?:appelez|installez|cliquez|call|install|click|اتصل)");
    private static final String CURRENCY = "(?:dhs?|mad|dirhams?|drhm|درهم|دراهم|ريال|euros?|€|\\$|dollars?|usd|btc|usdt)";
    private static final Pattern AMOUNT = Pattern.compile("(?:(\\d{1,3}(?: \\d{3})+|\\d+(?:[.,]\\d+)?) ?" + CURRENCY + "(?![a-z]))");
    private static final Pattern STAKE = Pattern.compile("\\b(?:envo(?:ie|yez)|vers(?:e|ez)|mise[zr]?|deposez|depot|investissez|payez|send|pay|deposit|put|give|invest|jm3|jme3|7et|7t|7to|d5el|dkhe?l|dkhol|3tina|3tini|khe?ls|s[ie]f[te][a-z0-9]*(?! (?:lik|lih))|sift[a-z0-9]*(?! (?:lik|lih)))\\b|صيفط|سيفط|ارسل|حط|دخل|ادفع|ايداع|استثمر|جمع|عطينا|خلص|شارجي");
    private static final Pattern RECEIVE = Pattern.compile("\\b(?:rec(?:evez|evoir|ois|oit)|gagne[rz]?|recuper(?:e|ez|er)|get|receive|earn|back|return|t?a?kho?u?d(?:o|i)?|chd|ched|tchd|trje?3|terje3|yrje3|rbe?7|terbe7)\\b|تستلم|تربح|كيربح|يربح|توصلك|يوصلك|خود|تاخد|ترجع|يرجع|تحصل|تشد|توفر لك|دخلا");
    private static final Pattern BLACKMAIL = Pattern.compile("(?:video|webcam|camera|\\bphotos?\\b|pictures|recorded you|tswr|tsawr|فيديو|صور|تصاور)");
    private static final Pattern EXPOSE = Pattern.compile("(?:tes|vos) contacts|everyone|your (?:friends|family|contacts)|publier|diffuser|publish|سننشر|ننشر|نصيفط[^.]{0,20}(?:عائل|صحاب)|n(?:e)?sift[^.]{0,20}(?:3a2il|3ail|s7ab|famil)|ghadi n(?:e)?(?:sift|nchr|nshr)");
    private static final Pattern OFFER = Pattern.compile("\\bcredit\\b|\\bprets? (?:\\d|personnel|rapide|sans|immediat)|\\bloan\\b|\\bvisa\\b|قرض|سلف|كريدي|فيزا|تاشيره");
    private static final Pattern EASY = Pattern.compile("sans (?:justificatif|garantie|rendez|condition|enquete)|no (?:credit check|guarantee|documents)|accorde|approved|garanti|guaranteed|bla (?:ma |garanti|fawa|dm|wra)|بدون (?:ضمان|شروط|فوا[ئي]د|وثا[ئي]ق)|بلا (?:فوا[ئي]د|ضمان|وراق|ما)|مضمون|madmoun|مضمونه");
    private static final Pattern RENTAL = Pattern.compile("appart|\\bstudio\\b|\\bvilla\\b|location|apartment|\\bflat\\b|\\bkari\\b|\\bkra\\b|للكراء|كاري|برطما|شقه");
    private static final Pattern UNSEEN = Pattern.compile("a l'etranger|abroad|avant (?:la )?visite|sans visite|before (?:viewing|visit)|par courrier|نص الثمن|beaucoup de demandes|الناس بزاف|bzaf dial nas|براني|برا المغرب");
    private static final Pattern UPFRONT = Pattern.compile("caution|acompte|\\bavance|deposit|تسبيق|عربون|3arbon|tsbi9|حول");
    private static final Pattern EFFORTLESS = Pattern.compile("(?:travail|job|boulot|khdma|khedma|argent|money) (?:facile|simple|easy|sahla)|easy (?:job|money|work)|(?:خدمه|عمل|فلوس) ساهل[هة]?|sans (?:effort|experience)|bla (?:ma dir walo|3a?dab|tajriba)|likez|like videos");
    private static final Pattern EVERY = Pattern.compile("(?:كل|\\bkol|\\bkoul|chaque|\\bper|\\bevery|\\bpar) ?(?:نهار|يوم|سيمانه|اسبوع|شهر|nhar|youm|simana|chhe?r|jour|semaine|mois|day|week|month)|يوميا|quotidien|daily");
    private static final Pattern ACCOUNT = Pattern.compile("الحساب|\\bcompte\\b|\\baccount\\b");
    private static final Pattern RISKY_TLD = Pattern.compile(".*\\.(xyz|top|click|link|icu|buzz|club|live|online|site|tk|ml|ga|cf|shop)$");

    /** Longer than almost any scam message: beyond this, words far apart no longer belong to one request. */
    private static final int PASSAGE = 45;
    private static final int STEP = 15;

    /** A long text, such as a page in a screenshot, is judged by its most suspicious passage and not by words collected from all over it. */
    public List<Signal> evaluate(String raw, List<Indicator> indicators) {
        List<Signal> s = List.of();
        List<String> passages = passages(raw);
        for (String passage : passages) {
            List<Signal> found = request(passage, indicators, passages.size() > 1);
            if (s.isEmpty() || RiskEngine.noisyOr(found) > RiskEngine.noisyOr(s)) s = found;
        }
        for (Indicator i : indicators) if (i.type() == Indicators.Type.URL) link(i, s);
        return s;
    }

    public static List<String> passages(String raw) {
        String[] words = raw.strip().split("\\s+");
        if (words.length <= PASSAGE) return List.of(raw);
        List<String> out = new ArrayList<>();
        for (int i = 0; i == 0 || i + PASSAGE - STEP < words.length; i += STEP) out.add(String.join(" ", List.of(words).subList(i, Math.min(words.length, i + PASSAGE))));
        return out;
    }

    private static final Pattern SENTENCE = Pattern.compile("(?<=[.!?؟])\\s+|\\n+(?=\\s*(?:[-•*]|\\d+[.)]))");

    private static final Set<String> JUST_A_LINK = Set.of("lien", "رابط", "الرابط");

    /** On a page about many things, a password in one sentence and "click" in another are not a request for the password. */
    private static boolean asksFor(Concept secret, String raw) {
        return SENTENCE.splitAsStream(raw).map(x -> Lexicon.find(TextNormalizer.normalize(x)))
            .anyMatch(c -> c.containsKey(secret) && (c.containsKey(Concept.SHARE_REQUEST) || (c.containsKey(Concept.CLICK_LINK) && !JUST_A_LINK.contains(c.get(Concept.CLICK_LINK)))));
    }

    private static List<Signal> request(String raw, List<Indicator> all, boolean page) {
        List<Indicator> indicators = all.stream().filter(i -> i.type() != Indicators.Type.URL || passageHas(raw, i)).toList();
        List<Signal> s = new ArrayList<>();
        String text = TextNormalizer.normalize(raw);
        Map<Concept, String> c = Lexicon.find(text);
        boolean link = indicators.stream().anyMatch(i -> i.type() == Indicators.Type.URL);
        boolean safety = c.containsKey(Concept.SAFETY_NOTICE);
        boolean share = c.containsKey(Concept.SHARE_REQUEST);
        boolean click = link || c.containsKey(Concept.CLICK_LINK);
        boolean money = c.containsKey(Concept.MONEY_TRANSFER);
        boolean fee = c.containsKey(Concept.FEE);
        boolean urgent = c.containsKey(Concept.URGENCY);
        boolean unknownSite = indicators.stream().anyMatch(i -> i.type() == Indicators.Type.URL && !official(Indicators.registrable(Indicators.host(i.value()).orElse(""))));
        Optional<String> promise = promise(text);
        boolean lure = promise.isPresent() || c.containsKey(Concept.PRIZE) || c.containsKey(Concept.INVESTMENT) || (c.containsKey(Concept.JOB) && (share || fee));

        if (safety) {
            s.add(new Signal("SAFETY_NOTICE", -0.5, c.get(Concept.SAFETY_NOTICE)));
        } else {
            if (c.containsKey(Concept.OTP) && share && (!page || asksFor(Concept.OTP, raw))) s.add(new Signal("ASKS_OTP", 0.75, c.get(Concept.OTP)));
            if (c.containsKey(Concept.CREDENTIALS) && (share || click) && (!page || asksFor(Concept.CREDENTIALS, raw))) s.add(new Signal("ASKS_CREDENTIALS", 0.65, c.get(Concept.CREDENTIALS)));
        }
        Set<Moves> moves = Moves.find(text);
        // Reading digits aloud to someone, or typing the numbers of a card into a chat, is never part of anything honest.
        if (!safety && !moves.contains(Moves.ABOUT_A_SCAM) && !moves.contains(Moves.ALREADY_PAID)) {
            if (moves.contains(Moves.DIGITS_SHOWN) && moves.contains(Moves.READ_TO_ME) && s.stream().noneMatch(x -> x.code().equals("ASKS_OTP"))) s.add(new Signal("ASKS_OTP", 0.6, null));
            if (moves.contains(Moves.CARD_NUMBERS) && (share || moves.contains(Moves.READ_TO_ME)) && s.stream().noneMatch(x -> x.code().equals("ASKS_CREDENTIALS"))) s.add(new Signal("ASKS_CREDENTIALS", 0.5, null));
        }
        if (c.containsKey(Concept.RELATIVE_EMERGENCY) && (money || c.containsKey(Concept.MOBILE_TOPUP))) s.add(new Signal("RELATIVE_EMERGENCY", 0.6, c.get(Concept.RELATIVE_EMERGENCY)));
        if (money && (urgent || lure || c.containsKey(Concept.SECRECY) || c.containsKey(Concept.CHARITY) || c.containsKey(Concept.RELATIVE_EMERGENCY))) s.add(new Signal("ASKS_MONEY", 0.4, c.get(Concept.MONEY_TRANSFER)));
        // Nobody multiplies a stranger's money: small sum out, big sum back is the whole scam in one sentence.
        promise.ifPresent(m -> s.add(new Signal("RETURN_PROMISE", 0.7, m)));
        if (!safety && unknownSite && (money || fee || c.containsKey(Concept.DELIVERY)) && AMOUNT.matcher(text).find()) s.add(new Signal("PAYS_ON_UNKNOWN_SITE", 0.4, c.getOrDefault(Concept.MONEY_TRANSFER, c.getOrDefault(Concept.FEE, c.get(Concept.DELIVERY)))));
        if (c.containsKey(Concept.ACCOUNT_THREAT)) s.add(new Signal("ACCOUNT_THREAT", click || share ? 0.5 : 0.25, c.get(Concept.ACCOUNT_THREAT)));
        if (c.containsKey(Concept.PRIZE)) {
            boolean hook = click || fee || share || c.containsKey(Concept.CREDENTIALS);
            s.add(new Signal(hook ? "PRIZE_HOOK" : "PRIZE", hook ? 0.6 : 0.15, c.get(Concept.PRIZE)));
        }
        if (c.containsKey(Concept.DELIVERY) && click && (fee || share)) s.add(new Signal("DELIVERY_FEE", 0.55, c.get(Concept.DELIVERY)));
        if (c.containsKey(Concept.GOVERNMENT) && click && (fee || share || c.containsKey(Concept.CREDENTIALS) || c.containsKey(Concept.CLICK_LINK))) s.add(new Signal("GOVERNMENT_LINK", 0.45, c.get(Concept.GOVERNMENT)));
        if (c.containsKey(Concept.JOB) && (fee || (money && (share || urgent)))) s.add(new Signal("JOB_FEE", 0.5, c.get(Concept.JOB)));
        if (c.containsKey(Concept.INVESTMENT) && (money || click || urgent || c.containsKey(Concept.PRIZE) || GUARANTEED.matcher(text).find())) s.add(new Signal("INVESTMENT_PROMISE", 0.5, c.get(Concept.INVESTMENT)));
        if (c.containsKey(Concept.CHARITY) && (money || (urgent && ACCOUNT.matcher(text).find()))) s.add(new Signal("CHARITY_PRESSURE", urgent ? 0.4 : 0.2, c.get(Concept.CHARITY)));
        if (c.containsKey(Concept.MOBILE_TOPUP) && share && (urgent || c.containsKey(Concept.RELATIVE_EMERGENCY) || c.containsKey(Concept.PRIZE))) s.add(new Signal("ASKS_TOPUP", 0.45, c.get(Concept.MOBILE_TOPUP)));
        if (c.containsKey(Concept.SECRECY)) s.add(new Signal("SECRECY", 0.3, c.get(Concept.SECRECY)));
        if (!safety) {
            boolean amount = AMOUNT.matcher(text).find();
            if (amount && EXPOSE.matcher(text).find()) first(BLACKMAIL, text).ifPresent(m -> s.add(new Signal("BLACKMAIL", 0.7, m)));
            if (amount && (fee || money || share || text.contains("avance") || text.contains("advance")) && EASY.matcher(text).find()) first(OFFER, text).ifPresent(m -> s.add(new Signal("ADVANCE_FEE", 0.5, m)));
            if (amount && (fee || money || UPFRONT.matcher(text).find()) && UNSEEN.matcher(text).find()) first(RENTAL, text).ifPresent(m -> s.add(new Signal("UNSEEN_RENTAL", 0.5, m)));
            if (amount && EVERY.matcher(text).find() && (EFFORTLESS.matcher(text).find()) && s.stream().noneMatch(x -> x.weight() > 0.3)) s.add(new Signal("EASY_MONEY", 0.4, first(EFFORTLESS, text).orElse(null)));
            first(REMOTE_ACCESS, text).ifPresent(m -> s.add(new Signal("REMOTE_ACCESS", 0.5, m)));
            if (click && (fee || urgent)) first(UNPAID_BILL, text).ifPresent(m -> s.add(new Signal("UNPAID_BILL", 0.5, m)));
            first(FAKE_SUPPORT, text).ifPresent(m -> s.add(new Signal("FAKE_SUPPORT", 0.5, m)));
            if (!moves.contains(Moves.ABOUT_A_SCAM)) {
                if (moves.contains(Moves.PASSES_THROUGH)) s.add(new Signal("USES_YOUR_ACCOUNT", 0.6, null));
                if (moves.contains(Moves.CARD_CODES) && GIFT_CARD.matcher(text).find() && share) s.add(new Signal("GIFT_CARD_CODES", 0.6, null));
                if (moves.contains(Moves.APPROVE_THIS) && BANKING.matcher(text).find()) s.add(new Signal("ASKS_APPROVAL", 0.55, null));
                if (moves.contains(Moves.GIVE_BACK) && amount && !moves.contains(Moves.SEE_YOU)) s.add(new Signal("OVERPAYMENT", 0.5, null));
                if (moves.contains(Moves.PAY_THEN) && share && WORDING.score(raw) >= 0.5) s.add(new Signal("PAY_FIRST", 0.4, null));
                if (amount && moves.contains(Moves.CURSE)) s.add(new Signal("CURSE_FEE", 0.55, null));
                first(CHANGED_RIB, text).ifPresent(m -> s.add(new Signal("NEW_BANK_DETAILS", 0.5, m)));
            }
            first(CHAIN, text).ifPresent(m -> s.add(new Signal("CHAIN_MESSAGE", 0.4, m)));
            first(FORTUNE, text).ifPresent(m -> s.add(new Signal("UNEXPECTED_FORTUNE", 0.4, m)));
        }
        double wording = safety ? 0 : WORDING.score(raw);
        if (wording >= READS_LIKE_SCAM) s.add(new Signal("READS_LIKE_SCAM", wording >= NEARLY_CERTAIN ? 0.55 : 0.4, null));
        // "Careful, a message says you won a car", "I topped up the card": the words of a scam, told by someone warning a friend or telling their day. The wording decides, so a scam
        // that merely adds "beware of fraud" keeps its signals.
        if (wording < WARNING_AT_MOST && !link && (moves.contains(Moves.WARNS_OTHERS) || moves.contains(Moves.ABOUT_A_SCAM) || moves.contains(Moves.ALREADY_PAID))) s.removeIf(x -> x.weight() > 0);
        boolean lever = s.stream().anyMatch(x -> x.weight() > 0);
        // Hiding a word proves intent only next to a request; letters borrowed from another alphabet are never an accident.
        boolean imitation = TextNormalizer.imitatesLetters(raw);
        if (lever || imitation) TextNormalizer.disguised(raw).ifPresent(w -> s.add(new Signal("DISGUISED_TEXT", imitation ? 0.4 : 0.3, w)));
        if (urgent && (lever || link)) s.add(new Signal("URGENCY", 0.2, c.get(Concept.URGENCY)));
        return s;
    }

    private static boolean passageHas(String passage, Indicator url) {
        return Indicators.extract(passage, "").stream().anyMatch(i -> i.type() == Indicators.Type.URL && i.value().equals(url.value()));
    }

    private static final Pattern GIFT_CARD = Pattern.compile("playstation|google play|itunes|\\bsteam\\b|carte?s? cadeau|gift card|بلايستايشن|بلاي|بطاقات|كارطات");
    private static final Pattern BANKING = Pattern.compile("banque|\\bl?bank[a]?\\b|\\bcih\\b|attijari|bmce|fraud|achat|paiement|payment|carte|operation|البنك|لابانك|بنك|الاحتيال|كارط|عمليه|العمليه");
    private static final Pattern CHANGED_RIB = Pattern.compile("(?:change de banque|rib a change|ancien compte est ferme|changed (?:our )?bank|bank details have changed|bdelna l(?:banka?|compte|hsab)|بدلنا (?:البنك|الحساب)|غيرنا البنك|تغيير حسابنا)[^\\n]{0,120}(?:rib|compte|account|\\d{12,}|الحساب|الريب|الكونط|فهاد)");
    /** "7ett 400 w khod 3200": on WhatsApp nobody writes the currency. */
    private static final Pattern BARE_PROMISE = Pattern.compile("\\b(?:mets|met|put in|put|7[eo]?tt?|dkhe?l|jme3)\\b (\\d{2,})\\b[^.\\d]{1,25}?(?:recuper|touch|take|khou?d|che?d|rbe?7)[a-z]* (?:out )?(\\d{2,})\\b|(?:حط|دخل|ضع) (\\d{2,})(?!\\d)[^.\\d]{1,12}?(?:خود|شد|خذ|خد) (\\d{2,})(?!\\d)");

    private static final Pattern BARE_PAYOUT = Pattern.compile("(?:" + RECEIVE.pattern() + ") (\\d{2,})\\b(?! ?(?:%|h\\b|min))");

    /** "Send 100, take 1000": a request to pay in, a later payout, and a second amount well above the first. */
    private static Optional<String> promise(String text) {
        var quick = BARE_PROMISE.matcher(text);
        if (quick.find()) {
            int in = quick.group(1) != null ? 1 : 3;
            if (Double.parseDouble(quick.group(in + 1)) >= 1.5 * Double.parseDouble(quick.group(in))) return Optional.of(quick.group());
        }
        if (!STAKE.matcher(text).find() || !RECEIVE.matcher(text).find()) return Optional.empty();
        var m = AMOUNT.matcher(text);
        double paid = 0;
        int start = 0;
        while (m.find()) {
            double n = Double.parseDouble(m.group(1).replace(" ", "").replace(',', '.'));
            if (paid == 0) {
                paid = n;
                start = m.start();
            } else if (n >= 1.5 * paid || (n >= 0.1 * paid && EVERY.matcher(text).find())) {
                return Optional.of(text.substring(start, m.end()).length() <= 60 ? text.substring(start, m.end()) : m.group());
            }
        }
        var bare = BARE_PAYOUT.matcher(text); // "tu en reçois 500": the currency is often said only once
        return paid > 0 && bare.find() && Double.parseDouble(bare.group(1)) >= 1.5 * paid ? Optional.of(bare.group()) : Optional.empty();
    }

    /** The message touches money, codes or cards. Without a model to read it, silence of the rules proves nothing. */
    public static boolean sensitive(String raw) {
        String text = TextNormalizer.normalize(raw);
        var c = Lexicon.find(text).keySet();
        return AMOUNT.matcher(text).find() || c.contains(Concept.SHARE_REQUEST) || Moves.PAY_THEN.in(text) || c.contains(Concept.OTP) || c.contains(Concept.CREDENTIALS) || c.contains(Concept.MONEY_TRANSFER) || c.contains(Concept.MOBILE_TOPUP);
    }

    private static boolean official(String domain) {
        return OFFICIAL.contains(domain) || domain.endsWith(".gov.ma");
    }

    /** A link that is not on the list of known services: nothing speaks against it, and nothing speaks for it. */
    public static boolean unknownLink(String text) {
        return Indicators.extract(text, "").stream().filter(i -> i.type() == Indicators.Type.URL).anyMatch(i -> !official(Indicators.registrable(Indicators.host(i.value()).orElse(""))));
    }

    private static Optional<String> first(Pattern p, String text) {
        var m = p.matcher(text);
        return m.find() ? Optional.of(m.group()) : Optional.empty();
    }

    private void link(Indicator url, List<Signal> s) {
        String host = Indicators.host(url.value()).orElse("");
        String domain = Indicators.registrable(host);
        if (official(domain)) {
            s.add(new Signal("OFFICIAL_DOMAIN", -0.3, url.display()));
            return;
        }
        if (SHORTENERS.contains(domain)) s.add(new Signal("SHORT_LINK", 0.3, url.display()));
        if (host.contains("xn--")) s.add(new Signal("LOOKALIKE_LETTERS", 0.5, url.display()));
        if (host.matches("\\d{1,3}(\\.\\d{1,3}){3}")) s.add(new Signal("IP_ADDRESS_LINK", 0.5, url.display()));
        if (BRANDS.matcher(host.replace('.', ' ')).find()) s.add(new Signal("IMITATES_BRAND", 0.6, url.display()));
        if (RISKY_TLD.matcher(host).matches()) s.add(new Signal("RISKY_DOMAIN", 0.25, url.display()));
        if (url.value().toLowerCase().matches(".*\\.(apk|exe|scr|bat|msi)(\\?.*)?$")) s.add(new Signal("APP_DOWNLOAD", 0.6, url.display()));
    }
}
