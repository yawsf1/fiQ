package ma.fiq.submission.service.analysis;



import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ma.fiq.common.text.Indicators;
import ma.fiq.submission.model.Dto.*;
import ma.fiq.submission.service.ai.AiAssessment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class RiskEngineTest {
    private static final String NEUTRAL = "On se voit demain au café pour le dossier";
    private final RiskEngine engine = new RiskEngine();
    private final RuleEngine rules = new RuleEngine();

    private static Optional<AiAssessment> model(double score) {
        return Optional.of(new AiAssessment(score, "OTHER", List.of(), "because", "p", "m", "v", null));
    }

    private static CampaignMatch campaign(String status, int shared) {
        return new CampaignMatch(UUID.randomUUID(), "C", status, 0.9, shared, 12, false);
    }

    private Analysis combine(String text, RiskEngine.Intelligence intel, Optional<AiAssessment> ai) {
        return engine.combine(Kind.TEXT, text, rules.evaluate(text, Indicators.extract(text, "pepper")), intel, ai);
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.8, 0.95, 1})
    void theModelAloneNeverReachesHigh(double score) {
        assertThat(combine(NEUTRAL, RiskEngine.Intelligence.NONE, model(score)).risk()).isEqualTo(Risk.ELEVATED);
    }

    /** Spelling must not matter: Darija in Latin letters has no standard one. */
    @ParameterizedTest
    @ValueSource(strings = {
        "siftli 100dh 9bl mn 23:00 f had site https://ldjslkjd.com/ bach takhd 1000dh",
        "sifet lia 100 dh 9bel 23:00 f had lien https://ldjslkjd.com/ bach takhod 1000 dh",
        "صيفط ليا 100 درهم قبل 23:00 فهاد السيت https://ldjslkjd.com/ باش تاخد 1000 درهم",
        "Envoie 100 DH avant 23h sur https://ldjslkjd.com/ et tu reçois 1000 DH",
        "Send 100 dollars before 11pm on https://ldjslkjd.com/ and get 1000 dollars"})
    void sendALittleTakeALotIsHighWithoutAnyHelp(String scam) {
        Analysis a = combine(scam, RiskEngine.Intelligence.NONE, Optional.empty());
        assertThat(a.risk()).isEqualTo(Risk.HIGH);
        assertThat(a.signals()).anyMatch(s -> s.code().equals("RETURN_PROMISE"));
        assertThat(a.actions()).contains("DO_NOT_PAY");
    }

    /** The same scam with its words hidden is at least as suspicious, also when no model answers. */
    @ParameterizedTest
    @ValueSource(strings = {
        "s i f t l i 100dh f had site https://ldjslkjd.com bach t a k h d 1000dh",
        "sıftlı 1OOdh f hаd site ldjslkjd.com bach tаkhd 1OOOdh",
        "s.i.f.t.l.i 1 0 0 dh daba, ta*kh*d 1 0 0 0 dh",
        "ص ي ف ط ليا 100 درهم دابا باش ت ا خ د 1000 درهم"})
    void hidingTheWordsDoesNotHelp(String scam) {
        Analysis a = combine(scam, RiskEngine.Intelligence.NONE, Optional.empty());
        assertThat(a.risk()).isEqualTo(Risk.HIGH);
        assertThat(a.signals()).anyMatch(s -> s.code().equals("RETURN_PROMISE"));
    }

    @Test
    void aStrangeSpellingAloneAccusesNobody() {
        assertThat(combine("S O L D E S -50% ce week-end, venez nombreux", RiskEngine.Intelligence.NONE, model(0.1)).risk()).isEqualTo(Risk.LOW);
    }

    @ParameterizedTest
    @ValueSource(strings = {"khlst 100dh f lhanout w khdit 1000dh mn lbank", "J'ai payé 100 DH de taxi et reçu ma prime de 1000 DH", "siftt lik 500 dh dial do, chouf wach weslat"})
    void ordinaryTalkAboutMoneyIsNotAScam(String text) {
        assertThat(combine(text, RiskEngine.Intelligence.NONE, model(0.1)).risk()).isEqualTo(Risk.LOW);
    }

    @Test
    void rulesAloneNeverReassureAboutMoneyOrCodes() {
        assertThat(combine("Notre groupe partage des signaux, entrée à 200 DH seulement", RiskEngine.Intelligence.NONE, Optional.empty()).risk()).isNotEqualTo(Risk.LOW);
    }

    /** A message can be written to fool a model, so a "harmless" from it turns an alarm into a warning and not into silence. */
    @Test
    void theModelCannotSilenceStrongEvidence() {
        String scam = "khoya sifti liya lcode li jak daba daroori";
        assertThat(combine(scam, RiskEngine.Intelligence.NONE, Optional.empty()).risk()).isEqualTo(Risk.HIGH);
        assertThat(combine(scam, RiskEngine.Intelligence.NONE, model(0)).risk()).isEqualTo(Risk.ELEVATED);
        assertThat(combine(scam, RiskEngine.Intelligence.NONE, model(0.4)).risk()).isEqualTo(Risk.HIGH);
    }

    @Test
    void onlyNearCertaintySkipsTheModel() {
        String likely = "khoya sifti liya lcode li jak daba daroori";
        Analysis a = combine(likely, RiskEngine.Intelligence.NONE, Optional.empty());
        assertThat(a.score()).isBetween(RiskEngine.HIGH, RiskEngine.CERTAIN);
        assertThat(RiskEngine.settled(a, likely)).isFalse();
        String certain = "Votre colis est bloqué, payez 25 DH de frais avant ce soir ici http://amana-colis.example.top";
        Analysis b = combine(certain, RiskEngine.Intelligence.NONE, Optional.empty());
        assertThat(b.score()).isGreaterThanOrEqualTo(RiskEngine.CERTAIN);
        assertThat(RiskEngine.settled(b, certain)).isTrue();
    }

    /** A page of notes mentions a password here, "click" there and "before" further down. Nobody is asking for anything. */
    @ParameterizedTest
    @ValueSource(strings = {
        """
        Copier
        فال terminal (فدوسي المشروع) كتبي npm run dev وخليه خدام
        Coller et remplacer les fichiers dans l'explorateur
        فالمتصفح ديري Ctrl + F5 وكليكي على السطر ديال الأستاذة باش يبان التبديل الجديد
        هادي اللائحة ديال التبديلات اللي طلب الأستاذ:
        1. نزيدو 3 ديال الأساتذة
        2. التحقق من الإيميل فاش الكانديدا كيكريي الكونت
        3. الدخول بجوجل غير للأساتذة المسموح ليهم
        4. البروف يدخل حتى بالإيميل والمودباس مع الكابتشا
        5. الوثائق PDF والنقط فدوسي الكانديدا
        6. صفحة Postuler تولي صفحة ديال البحث
        7. الفاليداسيون ديال السوجيات قبل ما يتنشرو""",
        """
        Compte rendu de réunion du site. Page d'accueil : le client veut un bouton plus visible, cliquez dessus ouvre le formulaire de contact.
        L'équipe design envoie les maquettes vendredi. La page de connexion garde l'e-mail et le mot de passe, avec un lien pour le réinitialiser.
        Le tableau de bord affiche les commandes et les factures. On ajoute un export PDF. Il faut finir les tests avant demain soir et préparer la démonstration pour le professeur.""",
        """
        README. Run npm install, then npm run dev and open the address shown in the terminal. Click Register to create a user.
        The password must have ten characters and is stored hashed. The admin page lists the users and their roles. Upload a picture on the profile page.
        Before you send a pull request, run the tests and update the documentation. Known issues: the menu overlaps the logo on small screens."""})
    void aLongTextIsNotJudgedByWordsCollectedFromAllOverIt(String notes) {
        Analysis a = combine(notes, RiskEngine.Intelligence.NONE, Optional.empty());
        assertThat(a.risk()).as("%s", a.signals()).isIn(Risk.LOW, Risk.UNKNOWN);
        assertThat(combine(notes, RiskEngine.Intelligence.NONE, model(0.03)).risk()).isEqualTo(Risk.LOW);
    }

    @ParameterizedTest
    @ValueSource(strings = {"رد بالك راه جا ليا ميساج كيقول ربحت طوموبيل، هادشي غير نصب ما تكليكيش عليه", "red balek mn dak lien li kaydour f whatsapp dial cadeau marjane, rah kdoub", "Attention maman, un faux conseiller appelle pour demander le code, raccroche"})
    void warningAFriendIsNotAScam(String text) {
        assertThat(combine(text, RiskEngine.Intelligence.NONE, Optional.empty()).risk()).isIn(Risk.LOW, Risk.UNKNOWN);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Attention aux arnaques ! Ici votre banque, donnez-moi le code reçu par SMS pour bloquer le paiement", "رد بالك من النصابة، معاك البنك، عطيني الكود اللي جاك باش نوقفو العملية", "Beware of scams. Your account is suspended, verify your password at http://secure-bank.example.top"})
    void mentioningScamsHidesNothing(String text) {
        assertThat(combine(text, RiskEngine.Intelligence.NONE, Optional.empty()).risk()).isIn(Risk.ELEVATED, Risk.HIGH);
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {"7ett 400 w khod 3200 f sa3a, jarreb w chouf;RETURN_PROMISE", "Je peux faire passer 3000 DH sur ton compte ? Tu gardes 200 DH;USES_YOUR_ACCOUNT",
        "It's your boss, buy three Steam gift cards and send me the codes;GIFT_CARD_CODES", "Votre banque : acceptez la notification sur votre téléphone pour annuler l'achat;ASKS_APPROVAL",
        "J'ai viré 2000 DH au lieu de 200, pouvez-vous me rendre la différence ?;OVERPAYMENT", "أنا الفقيه، عندك السحور، صيفط 300 درهم ديال البخور;CURSE_FEE", "Nous avons changé de banque, réglez la facture sur le nouveau RIB;NEW_BANK_DETAILS"})
    void namesTheTrick(String text, String code) {
        Analysis a = combine(text, RiskEngine.Intelligence.NONE, Optional.empty());
        assertThat(a.signals()).anyMatch(s -> s.code().equals(code));
        assertThat(a.risk()).isIn(Risk.ELEVATED, Risk.HIGH);
    }

    @Test
    void aScamInsideALongScreenshotIsStillFound() {
        String chat = "Salam labas 3lik, kif dayra l3a2ila? ".repeat(6) + "khoya sifti liya lcode li jak daba daroori " + "wakha nchoufk ghda f l9ahwa inchallah, sllem 3la lwalida. ".repeat(5);
        assertThat(combine(chat, RiskEngine.Intelligence.NONE, Optional.empty()).signals()).anyMatch(s -> s.code().equals("ASKS_OTP"));
    }

    @Test
    void onlyAVerifiedCampaignConfirms() {
        String scam = "khoya sifti liya lcode li jak daba daroori";
        assertThat(combine(scam, new RiskEngine.Intelligence(List.of(), campaign("CANDIDATE", 2), "OTHER", null), model(1)).risk()).isEqualTo(Risk.HIGH);
        assertThat(combine(scam, new RiskEngine.Intelligence(List.of(), campaign("VERIFIED", 0), "OTHER", null), Optional.empty()).risk()).isEqualTo(Risk.CONFIRMED_CAMPAIGN);
    }

    @Test
    void clearedIndicatorsDoNotCount() {
        var cleared = new IndicatorResult(UUID.randomUUID(), Indicators.Type.PHONE, "06", 0.9, 20, 20, "CLEARED");
        Analysis a = combine(NEUTRAL, new RiskEngine.Intelligence(List.of(cleared), null, null, null), Optional.empty());
        assertThat(a.risk()).isEqualTo(Risk.LOW);
        assertThat(a.signals()).noneMatch(s -> s.code().equals("KNOWN_INDICATOR"));
    }

    @Test
    void aGenuineCodeMessageIsNotAnAlarm() {
        assertThat(combine("Votre code de vérification est 482913. Ne le communiquez à personne.", RiskEngine.Intelligence.NONE, Optional.empty()).risk()).isEqualTo(Risk.LOW);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Votre facture d'électricité est impayée, coupure sous 24h, réglez sur facture-elec.example", "فاتورة الضو غير مخلصة، خلص قبل 24 ساعة ف http://facture-elec.example", "Your electricity bill is overdue. Pay within 24 hours at http://facture-elec.example"})
    void anUnpaidBillWithALinkIsSuspicious(String text) {
        Analysis a = combine(text, RiskEngine.Intelligence.NONE, Optional.empty());
        assertThat(a.risk()).isIn(Risk.ELEVATED, Risk.HIGH);
        assertThat(a.signals()).anyMatch(s -> s.code().equals("UNPAID_BILL"));
        assertThat(a.actions()).contains("DO_NOT_PAY");
    }

    @Test
    void anOrdinaryBillIsNot() {
        String bill = "Votre facture inwi de 199 DH est disponible. Échéance le 25. Payez dans l'application ou en agence.";
        // It asks for money, so "no sign of a scam" needs a second reader that understood it: fiQ's own model has learned such bills.
        assertThat(combine(bill, RiskEngine.Intelligence.NONE, Optional.empty()).risk()).isEqualTo(Risk.LOW);
        assertThat(combine(bill, RiskEngine.Intelligence.NONE, model(0.05)).risk()).isEqualTo(Risk.LOW);
    }

    @Test
    void anUnknownLinkIsNeverCalledSafe() {
        assertThat(combine("Voici les photos du voyage de samedi http://photos-voyage.example/album", RiskEngine.Intelligence.NONE, Optional.empty()).risk()).isEqualTo(Risk.UNKNOWN);
        assertThat(combine("Voici la vidéo dont je te parlais hier https://www.youtube.com/watch", RiskEngine.Intelligence.NONE, Optional.empty()).risk()).isEqualTo(Risk.LOW);
    }

    @Test
    void tooLittleToJudgeIsUnknownNotSafe() {
        assertThat(combine("salut", RiskEngine.Intelligence.NONE, Optional.empty()).risk()).isEqualTo(Risk.UNKNOWN);
        assertThat(engine.combine(Kind.PHONE, "0612345678", List.of(), RiskEngine.Intelligence.NONE, Optional.empty()).risk()).isEqualTo(Risk.UNKNOWN);
    }

    /** The same request in three languages: one name, so strangers who share no word can be linked. */
    @Test
    void namesTheScamWhateverTheLanguage() {
        for (String text : List.of("Bonjour, je vous appelle du service sécurité de votre banque. Quelqu'un essaie de vider votre compte, dictez-moi le code reçu pour que je bloque l'opération.",
            "السلام عليكم، أنا من البنك ديالكم، شفنا شي عملية غريبة فالحساب، عطيني الرمز اللي وصلك دابا باش نوقفوها", "salam a lalla, m3ak lbank, kayn chi wa7ed kay7awel ysre9 lflous mn l7sab dyalek, gouli lia lcode li ja f tilifoun bach n7besso")) {
            Analysis a = combine(text, RiskEngine.Intelligence.NONE, Optional.empty());
            assertThat(a.scam()).as(text).isEqualTo("bank-agent");
            assertThat(a.category()).isEqualTo("BANK_IMPERSONATION");
        }
        assertThat(combine("On se retrouve samedi devant la gare avec les enfants", RiskEngine.Intelligence.NONE, Optional.empty()).scam()).isNull();
    }

    /** Somebody else's campaign in other words is a lead: it neither makes a calm message suspicious nor confirms a suspicious one. */
    @Test
    void theSameScamInOtherWordsIsNeverProof() {
        var lead = new RiskEngine.Intelligence(List.of(), new CampaignMatch(UUID.randomUUID(), "C", "VERIFIED", 0.2, 0, 40, true), "ACCOUNT_TAKEOVER", null);
        Analysis calm = combine(NEUTRAL, lead, Optional.empty());
        assertThat(calm.campaign()).isNull();
        assertThat(calm.risk()).isIn(Risk.LOW, Risk.UNKNOWN);
        Analysis scam = combine("khoya sifti liya lcode li jak daba daroori", lead, Optional.empty());
        assertThat(scam.risk()).isEqualTo(Risk.HIGH);
        assertThat(scam.campaignVerified()).isFalse();
        assertThat(scam.signals()).anyMatch(x -> x.code().equals("CAMPAIGN_OTHER_WORDS"));
    }
}
