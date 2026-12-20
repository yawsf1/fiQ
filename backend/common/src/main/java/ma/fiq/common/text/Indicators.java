package ma.fiq.common.text;

import java.math.BigInteger;
import java.net.IDN;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import ma.fiq.common.security.Hashes;

/** Extraction and canonicalisation of fraud indicators. Every service must compare the same canonical value. */
public final class Indicators {
    public enum Type { URL, DOMAIN, PHONE, RIB }

    /** @param value canonical comparison value (peppered hash for RIBs) @param display safe to show to anyone */
    public record Indicator(Type type, String value, String display) {}

    private static final Pattern URL = Pattern.compile(
        "(?i)\\b((?:https?://|www\\.)[^\\s<>\"'،؛]+|(?:[a-z0-9-]+\\.)+(?:com|net|org|ma|info|xyz|top|online|site|shop|app|link|click|live|club|icu|buzz|cc|co|io|me|ly|gl|gd|gy|tk|ml|ga|cf|test|example)(?:/[^\\s<>\"'،؛]*)?)");
    private static final Pattern PHONE = Pattern.compile("(?<![\\d])(?:\\+212|00212|212|0)[\\s.\\-]?(?:\\(0\\))?[5-8](?:[\\s.\\-]?\\d){8}(?!\\d)");
    private static final Pattern RIB = Pattern.compile("(?<!\\d)\\d(?:[ \\-]?\\d){23}(?!\\d)");
    private static final Set<String> SECOND_LEVEL = Set.of("co.ma", "gov.ma", "ac.ma", "org.ma", "net.ma", "press.ma", "co.uk", "com.fr");

    private Indicators() {}

    public static List<Indicator> extract(String raw, String pepper) {
        String text = Disguise.contacts(TextNormalizer.westernDigits(raw));
        Map<String, Indicator> found = new LinkedHashMap<>();
        StringBuilder rest = new StringBuilder(text);
        Matcher m = URL.matcher(text);
        while (m.find()) {
            if (m.start() > 0 && text.charAt(m.start() - 1) == '@') continue;
            normalize(Type.URL, m.group(), pepper).ifPresent(i -> {
                found.put("URL" + i.value(), i);
                host(i.value()).flatMap(h -> normalize(Type.DOMAIN, h, pepper)).ifPresent(d -> found.put("DOMAIN" + d.value(), d));
            });
            for (int i = m.start(); i < m.end(); i++) rest.setCharAt(i, ' ');
        }
        collect(RIB, Type.RIB, rest, pepper, found);
        collect(PHONE, Type.PHONE, rest, pepper, found);
        return new ArrayList<>(found.values());
    }

    private static void collect(Pattern pattern, Type type, StringBuilder text, String pepper, Map<String, Indicator> found) {
        Matcher m = pattern.matcher(text.toString());
        while (m.find()) {
            normalize(type, m.group(), pepper).ifPresent(i -> found.put(type + i.value(), i));
            for (int i = m.start(); i < m.end(); i++) text.setCharAt(i, ' ');
        }
    }

    public static Optional<Indicator> normalize(Type type, String raw, String pepper) {
        if (raw == null || raw.isBlank()) return Optional.empty();
        String value = TextNormalizer.westernDigits(raw.strip());
        return switch (type) {
            case PHONE -> phone(value).map(p -> new Indicator(Type.PHONE, p, p));
            case RIB -> rib(value).map(r -> new Indicator(Type.RIB, Hashes.hmac(r, pepper), r.substring(0, 3) + " " + r.substring(3, 6) + " •••• " + r.substring(20)));
            case URL -> url(value).map(u -> new Indicator(Type.URL, u, defang(u)));
            case DOMAIN -> url(value).flatMap(Indicators::host).map(Indicators::registrable).map(d -> new Indicator(Type.DOMAIN, d, defang(d)));
        };
    }

    private static Optional<String> phone(String value) {
        String d = value.replaceAll("\\(0\\)", "").replaceAll("[^\\d+]", "");
        if (d.startsWith("+212")) d = d.substring(4);
        else if (d.startsWith("00212")) d = d.substring(5);
        else if (d.startsWith("212") && d.length() == 12) d = d.substring(3);
        else if (d.startsWith("0")) d = d.substring(1);
        else if (d.startsWith("+") && d.length() >= 9 && d.length() <= 16) return Optional.of(d);
        return d.matches("[5-8]\\d{8}") ? Optional.of("+212" + d) : Optional.empty();
    }

    /** Moroccan RIB: 24 digits whose two last digits are the mod-97 key. */
    private static Optional<String> rib(String value) {
        String d = value.toUpperCase(Locale.ROOT).replaceFirst("^MA\\d{2}", "").replaceAll("[^\\d]", "");
        if (d.length() != 24) return Optional.empty();
        return new BigInteger(d).mod(BigInteger.valueOf(97)).signum() == 0 ? Optional.of(d) : Optional.empty();
    }

    private static Optional<String> url(String value) {
        String v = value.replaceAll("[.,;:!?)\\]}»]+$", "").replace("[.]", ".").replaceFirst("(?i)^hxxp", "http");
        if (!v.matches("(?i)^https?://.*")) {
            if (v.contains("://")) return Optional.empty();
            v = "http://" + v;
        }
        try {
            int schemeEnd = v.indexOf("://") + 3;
            int hostEnd = v.length();
            for (char c : new char[] {'/', '?', '#'}) {
                int i = v.indexOf(c, schemeEnd);
                if (i > 0) hostEnd = Math.min(hostEnd, i);
            }
            String authority = v.substring(schemeEnd, hostEnd);
            authority = authority.substring(authority.lastIndexOf('@') + 1);
            String host = IDN.toASCII(authority.replaceFirst(":\\d+$", "").toLowerCase(Locale.ROOT));
            if (!host.matches("[a-z0-9.-]+\\.[a-z0-9-]{2,}") && !host.matches("\\d{1,3}(\\.\\d{1,3}){3}")) return Optional.empty();
            String path = v.substring(hostEnd).replaceFirst("#.*$", "");
            String query = "";
            int q = path.indexOf('?');
            if (q >= 0) {
                query = stripTracking(path.substring(q + 1));
                path = path.substring(0, q);
            }
            path = path.replaceFirst("/+$", "");
            return Optional.of(host.replaceFirst("^www\\.", "") + path + (query.isEmpty() ? "" : "?" + query));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static String stripTracking(String query) {
        StringBuilder out = new StringBuilder();
        for (String p : query.split("&")) {
            if (p.isEmpty() || p.matches("(?i)(utm_[a-z]+|fbclid|gclid|ref|src)=.*")) continue;
            if (!out.isEmpty()) out.append('&');
            out.append(p);
        }
        return out.toString();
    }

    /** Host part of a canonical URL value. */
    public static Optional<String> host(String canonicalUrl) {
        String host = canonicalUrl.split("[/?]", 2)[0];
        return host.isEmpty() ? Optional.empty() : Optional.of(host);
    }

    public static String registrable(String host) {
        if (host.matches("\\d{1,3}(\\.\\d{1,3}){3}")) return host;
        String[] parts = host.split("\\.");
        if (parts.length <= 2) return host;
        String lastTwo = parts[parts.length - 2] + "." + parts[parts.length - 1];
        return SECOND_LEVEL.contains(lastTwo) ? parts[parts.length - 3] + "." + lastTwo : lastTwo;
    }

    /** Shown everywhere instead of a live link, so nobody opens a reported address by accident. */
    public static String defang(String url) {
        int slash = url.indexOf('/');
        String host = slash < 0 ? url : url.substring(0, slash);
        return host.replace(".", "[.]") + (slash < 0 ? "" : url.substring(slash));
    }

    /** Removes personal data before text leaves the submission service. */
    public static String redact(String text) {
        String t = TextNormalizer.westernDigits(text);
        t = t.replaceAll("[\\w.+-]+@[\\w-]+\\.[\\w.]+", "[email]");
        t = RIB.matcher(t).replaceAll("[account]");
        t = t.replaceAll("(?<!\\d)\\d(?:[ -]?\\d){12,18}(?!\\d)", "[card]");
        t = t.replaceAll("(?<![\\d+.])\\d{4,8}(?![\\d.])(?!\\s*(?i:dh|mad|درهم|dirham))", "[code]");
        return t;
    }

}
