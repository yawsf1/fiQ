package ma.fiq.submission.service.analysis;



import java.util.EnumSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What a message is doing, whatever its words: the moves scams are built from, and the marks of ordinary messages that
 * look like them. {@link PatternModel} learns how much each one counts. Matches {@code TextNormalizer.normalize} output.
 */
public enum Moves {
    /** Wants the digits that appeared on someone's phone. */
    DIGITS_SHOWN("(?:chiffres|numeros|numbers|digits|\\bcodes?\\b|r9am|nwamer|nwamr|l?code\\b|ارقام|نوامر|كود|رمز)[^.]{0,70}(?:telephone|portable|ecran|recu|recevoir|arriv|affich|screen|phone|sms|message|tilifoun|weslo?k|ywsl|li jak|li tl3|li ban|يصل|وصل|جاك|يجيك|طلعو|بانو|ظهر|شاش|ميساج|رساله|تيليفون)"
        + "|(?:sms|message|ميساج|رساله)[^.]{0,40}(?:chiffres|numbers|digits|r9am|nwamer|ارقام|نوامر)"),
    READ_TO_ME("\\b(?:dict|lis(?:ez|-| )|dis-les|dites?[ -]moi|read (?:me|it|them|out)|tell (?:me|our|us)|text me|what do they say|9ra (?:lia|liya)|goul(?:i|ha|hom)? (?:lia|liya|lina)|chno (?:homa|mktoub))|قرا ليا|اقرا علي|قول(?:ي|ها|هم)? (?:ليا|لينا)|اخبرني|زود(?:ني|نا)? |شنو (?:هما|مكتوب)"),
    /** The numbers printed on a bank card. */
    CARD_NUMBERS("(?:chiffres|numeros?|numbers?|r9am|rr9m|nmra|nemra|date|cvv|infos|details|ارقام|رقم|نمر[هة]|تاريخ)[^.]{0,40}(?:\\bcarte|\\bcard\\b|lkart|kart[ae]?\\b|بطاق|كارط|كارت)|(?:dos|verso|derriere|recto|devant|back|front|lour|اللور|ظهر|وجه)[^.]{0,20}(?:carte|card|بطاق|كارط)|(?:carte|card|بطاق|كارط)[^.]{0,40}(?:\\bdate|expir|tarikh|تاريخ)|(?:autre|nouvelle|another|new|اخري|jdida) (?:carte|card)|كارط اخري|بطاقه اخري"),
    /** A small sum that comes back much larger. */
    GROWTH("devien|transform|multipli|par dix|fois (?:votre|ta|ton)|becomes?\\b|\\bturn\\b[^.]{0,30}\\binto|double|triple|\\bx ?\\d+\\b|تصبح|ضاعف|نضاعف|مضوبل|doubl|mdobl|katrje3|كترجع|(?:w|et|and|و) ?(?:khoud|takhod|tched|terbe7|touche|recois|خذ|خود|تشد|تربح|خد)"),
    EVERYONE_WINS("(?:tout le monde|voisins|amis?|tous) [^.]{0,25}(?:gagn|touch|recu)|everyone [^.]{0,15}(?:paid|wins)|(?:all|they) got paid|s7ab[a-z]* [^.]{0,25}(?:jarb|khdaw|cheddo)|jiran[a-z]*|صحاب[^.]{0,20}(?:داخلين|شدو|جربو)|جيراني|كلهم (?:قبضوا|شدو|داخلين)|اسال|سول "),
    NO_EFFORT("pendant que vous dormez|while you sleep|on s'occupe de tout|s'occupe de tout|sans rien faire|bla ?ma ?(?:dir|t3mel)|na3es|بلا ما دير|وانت نا[ءي]م|وانت ناعس|halal|حلال"),
    /** Cannot meet, cannot be seen, cannot be visited. */
    CANNOT_MEET("pas de (?:visite|rencontre|remise)|inutile de visiter|j'habite loin|je suis (?:loin|a l'etranger|en deplacement)|can't meet|abroad|far away|no need to visit|ma ?n9d[a-z]*|maymknch|b3id|makayn lach|لا يمكن اللقاء|لا داعي للزياره|بعيد|ما نقدر|ما يمكن|مسافر|برا المغرب|خارج المغرب|ما كاين لاش"),
    HALF_FIRST("la moitie|half (?:now|first|before)|\\bnoss?\\b|النص|النصف|avant (?:l'envoi|envoi|la visite|de signer)|before (?:i send|shipping|viewing|signing)|d'avance|in advance|مسبقا|قبل (?:الارسال|الزياره|التوقيع|ما تشوف|ما تسيني)|9bel ma ?t"),
    ONLY_SHIPPING("(?:seulement|uniquement|juste|only|just|ghir|غير|فقط)[^.]{0,30}(?:transport|voyage|expedition|shipping|assurance|insurance|النقل|الشحن|الطرانسبور|التامين)|(?:transport|shipping|expedition|الشحن|النقل)[^.]{0,30}(?:seulement|uniquement|only|ghir|غير|فقط|a payer)"),
    FAMILY("\\b(?:votre|ton|ta|your) (?:fils|fille|neveu|niece|tante|oncle|frere|soeur|mari|femme|mere|pere|cousin|son|daughter|nephew|aunt|uncle|brother|sister|husband|wife|mother|father)|\\b(?:weldek|weld|bent|bentek|khouk|rajlek|mratek|lwalida|lwalid)\\b|ولد(?:ك| )|بنت(?:ك| )|خوك|راجلك|مراتك|والدتك|والدك|ابن|اخوك|زوج|عمك|خالك"),
    TROUBLE("urgences?|clinique|hopital|operer|accident|ambulance|renverse|garde a vue|commissariat|police|prison|relache|douane|hospital|jail|released|boulis|lbolisi|7bs|jadarm|ytl9o|sbitar|ksida|ta7t?|مستعجلات|المستشفي|سبيطار|عمليه|حادث|كسيده|شرطه|بوليس|جدارم|يطلق|انعاش|لامبيلونص|طاح"),
    /** Money expected from the reader, in any form. */
    NEEDS_SUM("(?:il (?:me|nous)? ?(?:manque|faut)|besoin de|sans|contre|reste|short|need|unless i get|waiting for|khass(?:ni|na)?|ba9i ghir|b9at|katsenna|خاص(?:ني|نا)?|ينقص|ناقص|باقي|بقي|احتاج|محتاج|ينتظر|كتسني|الا اذا|مقابل)[^.]{0,30}\\d{2,}"),
    NEXT_STEP_PAYS("(?:derniere etape|avant de (?:signer|recevoir)|avant la remise|reservez|hold your|last step|before you get|khtwa|7bes smiyt|خطوه|قبل (?:تسليم|التوقيع)|احجز|حبس سميتك|kit|medical|visite medicale|فحص|الفحص)"),
    NEW_ACCOUNT("(?:rib|compte|bank details|account|lcompte|حساب)[^.]{0,30}(?:change|nouveau|new|bdel|jdid|تغير|بدل|جديد)|(?:nouveau|new|change)[^.]{0,20}(?:rib|compte|banque|account)|بدلنا الحساب|(?:ancien|old|l9dim|القديم)[^.]{0,20}(?:ferme|closed|tsed|مغلق|تسد)"),
    GIFT_CARDS("cartes? (?:cadeaux?|de recharge|dial recharge)|gift cards?|gratte|scratch|بطاقات|rechargez? [^.]{0,30}code"),
    WILL_SHOW("(?:recevr|verr|see|ychouf|tchouf|يشوف|تشوف|سترا|يرا)[^.]{0,40}(?:sauf|unless|ila ma|الا)|(?:proches|famille|family|contacts|babak|femme|wife|mrat|مرات|عايلت|زوجت)[^.]{0,40}(?:recevr|verr|sees?|will|chouf|شوف|سترا)|(?:ila ma|الا ما)[^.]{0,60}(?:chouf|شوف|nnchr|ننشر)"),
    /** Money that only passes through the reader: how thieves hide where it came from. */
    PASSES_THROUGH("(?:recevoir|recevez|encaisser|receive)[^.]{0,40}(?:virements|paiements|argent|payments|transfers|money)[^.]{0,60}(?:gard|commission|pass|renvoy|keep|\\d ?%)|(?:passer?|send|put)[^.]{0,25}(?:sur|par|through)[^.]{0,12}(?:ton compte|votre compte|le tien|your account|yours)|(?:pret|lou)[a-z-]{0,8}[^.]{0,12}(?:ta carte|ton compte|votre compte)|(?:flous|virement)[^.]{0,25}\\bf(?:i)? ?(?:ton |l)?(?:compte|7sab|hsab) dyal(?:e)?k|(?:ndouz|ndewez|nsifet|ndkhel)[^.]{0,25}(?:compte|hsab|7sab) dyal|(?:kri|sellef)[^.]{0,8}lia[^.]{0,12}(?:carte|compte)|kayd[a-z]*[^.]{0,12}flous w [a-z]*khr[a-z]*"
        + "|(?:ندوز|نصيفط|ندخل)[^.]{0,25}(?:الحساب|الكونط) ديالك|يمر المال|(?:يستقبلون|استقبال|تستقبل|كتستقبل)[^.]{0,30}(?:اموال|تحويلات|فلوس|تعاود)|تمرير اموال|(?:كري|سلف) ليا[^.]{0,12}(?:لاكارط|الكونط)|كيدخلو ليه الفلوس"),
    /** The scratched numbers of a gift card are cash that cannot be traced. */
    CARD_CODES("(?:carte|card|recharge|بطاق|كارط)[^.]{0,60}(?:code|numeros|photo|lcode|tsawr|كود|رموز|الرمز|تصوير)[^.]{0,40}|(?:playstation|google play|itunes|steam)[^.]{0,60}(?:codes?|photos?|tsawr|الكود|رموز|صور)"),
    /** An approval in the bank's own app, asked for by someone else. */
    APPROVE_THIS("(?:accept|valid|approuv|approv|confirm)[a-z]*[^.]{0,25}(?:notif|demande|request)|appuyez sur accepter|اضغط علي قبول|وافق علي|برك علي قبول|accepter[^.]{0,30}notif|notif[^.]{0,40}(?:accept|valid|اكد|قبول)|نوتيف[^.]{0,30}(?:اكد|قبول)"),
    GIVE_BACK("(?:rendre|renvoy|rembours|return|send back|rje3|red)[a-z-]*[^.]{0,25}(?:difference|reste|surplus|lba9i)|(?:اعد|ارجع|رجع|رد)[^.]{0,15}(?:الفرق|الباقي)"),
    REMOTE("any ?desk|team ?viewer|rust ?desk|quick ?support"),
    CURSE("voyant|marabout|guerisseur|(?:jete|put)[^.]{0,10}(?:un sort|curse)|\\bs7our|\\bt9af|lf9ih|chouwaf|السحور|سحرا|الثقاف|التقاف|البخور|روحاني|الشواف"),
    /** You get it only after you pay: a flat, a dog, a patient, a file. */
    PAY_THEN("(?:\\d{2,} ?(?:dhs?|mad|درهم|dollars?)|loyer|rent\\b|caution|\\bkra\\b|كرا)[^.]{0,40}(?:\\bavant (?:de|d'|l|que)|\\bbefore (?:giv|return|admit|we|i )|\\b3ad\\b|\\b9bel ma|\\bd'abord|\\bfirst\\b|قبل (?:ان|ما|ادخال|العمليه|التصوير)|عاد ي|عاد ت|اولا|and the keys|et les cles|w les cles|w s{0,2}(?:a|w)?(?:rout|wart)|المفتاح|الساروت|السوارت)|(?:les cles|keys)[^.]{0,30}(?:par la poste|by post|coursier)"),
    /** Writing from a phone that is not the usual one, and asking for something. */
    OTHER_PHONE("(?:d'un|du|un|avec le) (?:autre )?(?:telephone|portable|numero) (?:d'un|d'une|de l|a un|de mon)|autre (?:portable|telephone|numero)|(?:friend's|another|borrowed) phone|tilifoun (?:sa7bi|wa7d|dial)|هاتف (?:اخر|صديق)|تيليفون (?:صاحبي|واحد)"),
    BETWEEN_US("entre nous|discretion|n'ose|bin(?:at)?na|بيناتنا|بيننا|سري|matgoul|ما تقول|لا تخبر|ne (?:dites|dis|previens|prevenez|parle)"),
    I_AM_SERVICE("\\b(?:ici|c'est|this is|je suis) (?:le |la |l'|votre |the |your )?(?:service|siege|banque|conseiller|assurance|bank|agent|support|[a-z]+ de (?:la banque|l'assurance))|\\bm3ak\\b|\\b7na mn\\b|معاك|معك|حنا من|نحن (?:من|نحاول)|service (?:client|opposition|apres-vente)"),
    LOVE("mon amour|cheri|ma belle|my love|darling|7bib|3omri|حبيب|عمري"),

    // Marks of ordinary messages.
    ALREADY_PAID("\\bj'ai (?:paye|avance|achete|pris|regle|perdu|recu|recharge)|\\bi (?:paid|bought|lost|got|sent)|\\b(?:khlst|khlest|chrit|3titou|3titha|jbdt|khdit|charjit|sle7t|mchit|9smna|khlstou)\\b|(?<!\\p{L})(?:خلصت|خلصتو|شريت|شارجيت|عطيتو|جبدت|خديت|صلحت|مشيت|قسمنا|قسمناها|دفعت|سددت|اشتريت|اصلحت|قسمنا|كملت)(?!\\p{L})"),
    ABOUT_A_SCAM("arnaque|escroc|\\bfaux\\b|\\bscam|\\bfake|nasb|nsbo|nssaba|نصب|نصاب|خدعه|احتيال|محتال|مزيف|(?:raccroche|hang up|9et3i?|sedi|قطعي?|سدي?|اغلقي?)[^.]{0,20}(?:3lih|عليه|الهاتف|الخط|suite|$)"),
    WARNS_OTHERS("\\b(?:attention|mefie[zr]?|prevenez|met en garde|alerte contre|careful|beware|watch out|warns?|warned|red(?:o)? l?bal(?:ek|kom)?|3endak)\\b|رد(?:و|ي)? (?:بالك|البال)|عنداك|احذر|انتبه|حذر(?:ت|وا)?|تحذر|يحذر|كذوب|kdoub"),
    IN_PERSON("(?:en|au|a l') ?(?:agence|magasin|guichet|accueil|caisse)|sur place|en main propre|a la (?:livraison|reception)|chez le gardien|on delivery|when the courier|in cash when|3nd (?:l7aris|l3essas|livraison)|f l'agence|mn lagare|عند (?:الباب|الاستلام|الحارس|العساس)|من الوكاله|فالوكاله|يد بيد|ملي جا"),
    SEE_YOU("quand on se|on se (?:voit|croise)|when i see you|at dinner|ntla9a|nchoufk|tchoufni|mli tkoun|حين نلتقي|نتلاقا|نلتقي|ملي تكون|نشوفك|في مقهي"),
    COMFORT("rien de grave|bien passee?|personne n'est blesse|nobody is hurt|went well|l7amdollah|mzyan|الحمد لله|مزيان|بخير|نجحت");

    private final Pattern pattern;

    Moves(String regex) {
        pattern = Pattern.compile(regex);
    }

    boolean in(String normalized) {
        return pattern.matcher(normalized).find();
    }

    static Set<Moves> find(String normalized) {
        Set<Moves> out = EnumSet.noneOf(Moves.class);
        for (Moves m : values()) if (m.in(normalized)) out.add(m);
        return out;
    }
}
