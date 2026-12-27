package ma.fiq.protection.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import ma.fiq.common.FiqCommon;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.events.Events;
import ma.fiq.protection.model.Dto.*;
import ma.fiq.protection.repository.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

/** In-app first, email second. Channels such as WhatsApp would be further implementations of {@link Channel}. */
@Service
public class NotificationService {
    public interface Channel {
        void send(Events.Notify n, String link) throws Exception;
    }

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private final NotificationRepository notifications;
    private final MessageSource messages;
    private final String appUrl;
    private final Channel email;

    public NotificationService(NotificationRepository notifications, MessageSource messages, JavaMailSender mail, @Value("${fiq.app-url}") String appUrl, @Value("${fiq.mail-from}") String from) {
        this.notifications = notifications;
        this.messages = messages;
        this.appUrl = appUrl;
        this.email = (n, link) -> {
            Locale locale = Locale.forLanguageTag(n.language() == null ? "fr" : n.language());
            String subject = messages.getMessage("mail." + n.template() + ".subject", args(n), locale);
            var mime = mail.createMimeMessage();
            var helper = new MimeMessageHelper(mime, true, "UTF-8");
            helper.setFrom(from);
            helper.setTo(n.email());
            helper.setSubject(subject);
            String body = messages.getMessage("mail." + n.template() + ".body", args(n), locale);
            String action = messages.getMessage("mail." + n.template() + ".action", null, locale);
            helper.setText(body + "\n\n" + action + ": " + link + "\n\n" + messages.getMessage("mail.footer", null, locale), html(locale, n.template(), subject, body, action, link));
            helper.addInline("rooster", ROOSTER, "image/png"); // travels inside the message: nothing is loaded, nobody is tracked
            mail.send(mime);
        };
    }

    /** Positional arguments for templates, in a fixed order per key name. */
    private static Object[] args(Events.Notify n) {
        Map<String, String> p = n.params() == null ? Map.of() : n.params();
        return new Object[] {first(p, "name", "inviter", "member", "campaign", "indicator"), first(p, "target", "family")};
    }

    private static String first(Map<String, String> p, String... keys) {
        for (String k : keys) if (p.get(k) != null) return p.get(k);
        return "";
    }

    private static final Pattern SLOT = Pattern.compile("\\{\\{(\\w+)}}");
    private static final String TEMPLATE = template();
    private static final ClassPathResource ROOSTER = new ClassPathResource("mail/rooster.png");

    private static String template() {
        try {
            return new ClassPathResource("mail/template.html").getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** One design for every email. Values are escaped and filled in a single pass, so a name cannot open a slot of its own. */
    private String html(Locale locale, String template, String subject, String body, String action, String link) {
        boolean rtl = FiqCommon.arabic(locale);
        boolean alarm = Set.of("family-alert", "campaign-verified", "payments-at-risk").contains(template);
        Map<String, String> values = Map.ofEntries(Map.entry("lang", locale.getLanguage()), Map.entry("dir", rtl ? "rtl" : "ltr"), Map.entry("start", rtl ? "right" : "left"), Map.entry("end", rtl ? "left" : "right"),
            Map.entry("stripe", alarm ? "#e0553f" : "#ffc247"), Map.entry("subject", subject), Map.entry("body", body), Map.entry("action", action), Map.entry("link", link),
            Map.entry("tagline", messages.getMessage("mail.tagline", null, locale)), Map.entry("fallback", messages.getMessage("mail.fallback", null, locale)),
            Map.entry("footer", messages.getMessage("mail.footer", null, locale)), Map.entry("about", messages.getMessage("mail.about", null, locale)));
        return SLOT.matcher(TEMPLATE).replaceAll(m -> Matcher.quoteReplacement(HtmlUtils.htmlEscape(values.get(m.group(1)), "UTF-8")));
    }

    /** Delivery failure must not lose the in-app notification, so it is recorded rather than thrown. */
    public void deliver(Events.Notify n) {
        String link = n.link() != null && n.link().startsWith("/") ? appUrl + n.link() : n.link();
        if (n.userId() != null) {
            String path = link == null ? null : link.replace(appUrl, "");
            if (path != null && path.contains("token=")) path = path.substring(0, path.indexOf('?')); // secrets stay in the mailbox
            notifications.add(n, n.params() == null ? Map.of() : n.params(), path);
        }
        if (n.email() == null) return;
        String status = "SENT";
        for (int attempt = 1; ; attempt++) {
            try {
                email.send(n, link);
                break;
            } catch (Exception e) {
                log.warn("Email {} attempt {} failed: {}", n.template(), attempt, e.getClass().getSimpleName());
                if (attempt == 3) {
                    status = "FAILED";
                    break;
                }
                try {
                    Thread.sleep(500L * attempt);
                } catch (InterruptedException x) {
                    Thread.currentThread().interrupt();
                    status = "FAILED";
                    break;
                }
            }
        }
        notifications.addDelivery(n.template(), status);
    }

    public Inbox inbox(UUID userId) {
        var items = notifications.latest(userId);
        return new Inbox(items, unread(userId));
    }

    public int unread(UUID userId) {
        return notifications.unread(userId);
    }

    public void read(UUID userId, UUID id) {
        if (notifications.read(userId, id) == 0) throw ApiException.notFound();
    }

    public void readAll(UUID userId) {
        notifications.readAll(userId);
    }
}
