package ma.fiq.common.text;

import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/**
 * Undoes the tricks used to slip a known message past a filter: letters set apart ("s i f t l i"), letters of another
 * alphabet that look the same, the letter O used as a zero and digits used as letters. Arabizi writes real sounds with
 * 2, 3, 5, 6, 7, 8 and 9, so those digits are never touched. Addresses are left alone: a lookalike there is evidence.
 */
final class Disguise {
    /** @param word the first word that was hidden, readable again @param foreign letters of another alphabet were mixed in */
    record Revealed(String text, Optional<String> word, boolean foreign) {}

    private static final String LOOKALIKE = "авеһнікмоөпрсԁтухүѕјԛԝӏгɡɑıł" + "αβγεηικνορςτυχω" + "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘʀꜱᴛᴜᴠᴡʏᴢ";
    private static final String PLAIN = "abehhikmoonpcdtyxysjqwlrgail" + "abyenikvopctuxw" + "abcdefghijklmnoprstuvwyz";
    private static final String CURRENCY = "(?:dhs?|mad|dirhams?|drhm|درهم|euros?|€|\\$)(?![a-z])";

    private static final Pattern ADDRESS = Pattern.compile("(?:https?://|www\\.)\\S+|\\S+@\\S+\\.\\S+|(?:[a-z0-9-]+\\.)+[a-z]{2,}(?:/\\S*)?");
    private static final Pattern OTHER_ALPHABET = Pattern.compile("[\\p{IsCyrillic}\\p{IsGreek}]");
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    /** Four single characters in a row, so "il n y a pas" stays as it is. Two spaces end a word. */
    private static final Pattern APART = Pattern.compile("(?<![\\p{L}\\p{N}])[\\p{L}\\p{N}](?:(?: ?[-_*|/·•.~+\\p{So}] ?| )[\\p{L}\\p{N}]){3,}(?![\\p{L}\\p{N}])");
    private static final Pattern SHORT_APART = Pattern.compile("(?<![\\p{L}\\p{N}])(?:r[ .]i[ .]b|o[ .]t[ .]p|p[ .]i[ .]n|c[ .]v[ .]v)(?![\\p{L}\\p{N}])");
    private static final Pattern INSIDE = Pattern.compile("(?<=\\p{L})[*_|·•~]+(?=\\p{L})");
    private static final Pattern O_AS_ZERO = Pattern.compile("(?<![\\p{L}\\p{N}])\\d[\\do]*o[\\do]*(?= ?" + CURRENCY + ")|(?<![\\p{L}\\p{N}])\\d[\\do]*oo[\\do]*(?![\\p{L}\\p{N}])|(?<![\\p{L}\\p{N}])[li][0o]{2,}(?= ?" + CURRENCY + ")");
    private static final Pattern DIGITS_APART = Pattern.compile("(?<![\\p{L}\\p{N}])\\d(?: \\d){2,6}(?= ?" + CURRENCY + ")");
    private static final Pattern DIGIT_AS_LETTER = Pattern.compile("(?<=[a-z])[01@€$](?=[a-z])");
    private static final Map<String, String> LETTERS = Map.of("0", "o", "1", "i", "@", "a", "€", "e", "$", "s");
    private static final Pattern STRETCHED = Pattern.compile("(\\p{L})\\1{2,}");

    private static final Pattern PHONE_O = Pattern.compile("(?i)(?<![\\p{L}\\p{N}])[0o][5-8](?:[ .-]?[0-9o]){8}(?![\\p{L}\\p{N}])");
    private static final Pattern DOT = Pattern.compile("(?i)(?<=[a-z0-9])(?: ?(?:\\[\\.]|\\(\\.\\)|[(\\[](?:dot|point)[)\\]]) ?| \\. )(?=(?:com|net|org|ma|info|xyz|top|online|site|shop|app|link|click|live|club)\\b)");

    private String word;
    private boolean foreign;

    private Disguise() {}

    /** @param s lowercase text without accents, spaces not yet collapsed */
    static Revealed reveal(String s) {
        Disguise d = new Disguise();
        StringBuilder out = new StringBuilder(s.length());
        var address = ADDRESS.matcher(s);
        int from = 0;
        while (address.find()) {
            out.append(d.clean(s.substring(from, address.start()))).append(address.group());
            from = address.end();
        }
        out.append(d.clean(s.substring(from)));
        return new Revealed(out.toString(), Optional.ofNullable(d.word), d.foreign);
    }

    private String clean(String s) {
        if (s.isBlank()) return s;
        // A text in Russian or Greek also has letters that look like nothing else; only imitations are translated.
        boolean imitation = OTHER_ALPHABET.matcher(s).results().allMatch(m -> LOOKALIKE.contains(m.group()));
        s = WORD.matcher(s).replaceAll(m -> {
            String plain = latin(m.group());
            if (plain.equals(m.group()) || !(imitation || m.group().matches(".*[a-z].*"))) return m.group();
            if (OTHER_ALPHABET.matcher(m.group()).find()) foreign = true;
            return found(plain);
        });
        s = replace(APART, s, m -> {
            String joined = m.group().replaceAll("[^\\p{L}\\p{N}]", "");
            boolean letters = joined.codePoints().filter(Character::isLetter).count() >= 3;
            if (!letters) return m.group();
            return m.group().contains(".") ? joined : found(joined); // "S.A.R.L" is an abbreviation, not a trick
        });
        s = replace(SHORT_APART, s, m -> m.group().replaceAll("[ .]", ""));
        s = INSIDE.matcher(s).replaceAll("");
        s = replace(O_AS_ZERO, s, m -> found(m.group().replace('o', '0').replaceFirst("^[li]", "1")));
        s = replace(DIGITS_APART, s, m -> m.group().replace(" ", ""));
        s = replace(DIGIT_AS_LETTER, s, m -> found(LETTERS.get(m.group())));
        return STRETCHED.matcher(s).replaceAll("$1");
    }

    /** The same for addresses and phone numbers, which are extracted from the text as it was written. */
    static String contacts(String s) {
        s = replace(PHONE_O, s, m -> m.group().replace('o', '0').replace('O', '0'));
        return DOT.matcher(s).replaceAll(".");
    }

    private String found(String plain) {
        if (word == null || word.length() < 2) word = plain;
        return plain;
    }

    private static String replace(Pattern p, String s, Function<MatchResult, String> by) {
        return p.matcher(s).replaceAll(m -> java.util.regex.Matcher.quoteReplacement(by.apply(m)));
    }

    private static String latin(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            int at = LOOKALIKE.indexOf(s.charAt(i));
            out.append(at < 0 ? s.charAt(i) : PLAIN.charAt(at));
        }
        return out.toString();
    }
}
