package ma.fiq.protection;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import ma.fiq.common.events.Events;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.javamail.JavaMailSender;
import tools.jackson.databind.json.JsonMapper;

/** Every email in every language; the rendered pages are left in target/mail to be looked at. */
class EmailTest {
    private static MimeMessage send(String template, String language, Map<String, String> params, String link) throws Exception {
        var messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        messages.setAlwaysUseMessageFormat(true);
        JavaMailSender mail = Mockito.mock();
        Mockito.when(mail.createMimeMessage()).thenAnswer(i -> new MimeMessage(Session.getInstance(new Properties())));
        new NotificationService(Mockito.mock(JdbcClient.class, Mockito.RETURNS_DEEP_STUBS), new JsonMapper(), messages, mail, "https://fiq.example", "fiQ <no-reply@fiq.test>")
            .deliver(new Events.Notify(null, "to@example.test", language, template, "ACCOUNT", params, link));
        var sent = ArgumentCaptor.forClass(MimeMessage.class);
        Mockito.verify(mail).send(sent.capture());
        sent.getValue().saveChanges();
        return sent.getValue();
    }

    private static String html(Part p) throws Exception {
        if (p.isMimeType("text/html")) return (String) p.getContent();
        if (p.getContent() instanceof MimeMultipart m) {
            for (int i = 0; i < m.getCount(); i++) {
                String found = html(m.getBodyPart(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    @ParameterizedTest
    @ValueSource(strings = {"verify-email", "reset-password", "account-exists", "password-changed", "org-invitation", "family-invitation", "family-alert", "campaign-verified", "payments-at-risk"})
    void everyEmailHasTheLogoTheNameAndOneWayForward(String template) throws Exception {
        for (String language : List.of("en", "fr", "ar", "ary")) {
            MimeMessage m = send(template, language, Map.of("name", "Salma", "target", "Atlas"), "/somewhere?token=abc&x=1");
            String html = html(m);
            assertThat(html).contains("cid:rooster", "fiQ&nbsp;·&nbsp;فيق", "href=\"https://fiq.example/somewhere?token=abc&amp;x=1\"", language.startsWith("ar") ? "dir=\"rtl\"" : "dir=\"ltr\"")
                .doesNotContain("{{").doesNotContain("{0}").doesNotContainPattern("src=\"http");
            assertThat(m.getSubject()).isNotBlank();
            Path out = Files.createDirectories(Path.of("target/mail"));
            String logo = "data:image/png;base64," + Base64.getEncoder().encodeToString(new ClassPathResource("mail/rooster.png").getContentAsByteArray());
            Files.writeString(out.resolve(template + "-" + language + ".html"), html.replace("cid:rooster", logo));
        }
    }

    @Test
    void aNameCannotCarryMarkupOrOpenASlot() throws Exception {
        String html = html(send("family-invitation", "en", Map.of("inviter", "<img src=x>{{link}}", "family", "$1"), "/family"));
        assertThat(html).doesNotContain("<img src=x>").contains("&lt;img src=x&gt;{{link}}").contains("$1");
    }
}
