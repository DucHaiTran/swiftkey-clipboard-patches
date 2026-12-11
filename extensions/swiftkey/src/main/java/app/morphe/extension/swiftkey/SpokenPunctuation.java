package app.morphe.extension.swiftkey;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Turns the Vietnamese words for punctuation into the marks themselves: "chào bạn phẩy mai gặp chấm"
 * becomes "chào bạn, mai gặp.". "Chấm" and "phẩy" are also ordinary words, so they become marks only
 * where the speaker paused after them ({@link PauseMarks}); words that follow at once leave them as they
 * are. "Dấu chấm" and "dấu phẩy", "3 phẩy 5" and "google chấm com" need no pause.
 */
final class SpokenPunctuation {
    private static final String MARKS = ".,;:!?";
    private static final Set<String> DOMAINS = new HashSet<>(Arrays.asList(
        "com", "vn", "net", "org", "edu", "gov", "io", "app"));

    private SpokenPunctuation() {}

    /** Lower case, composed accents, without punctuation the recogniser put at the end. */
    private static String normal(String word) {
        String text = Normalizer.normalize(word, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        int end = text.length();
        while (end > 0 && MARKS.indexOf(text.charAt(end - 1)) >= 0) end--;
        return text.substring(0, end);
    }

    private static String[] plainWords(String text) {
        String[] words = text.trim().split("\\s+");
        for (int i = 0; i < words.length; i++) words[i] = normal(words[i]);
        return words;
    }

    /** The words alone, to tell whether two results say the same. */
    static String words(String text) {
        return String.join(" ", plainWords(text));
    }

    private static boolean candidate(String word) {
        return word.equals("chấm") || word.equals("phẩy");
    }

    /** Names the word at this place, also after the recogniser corrects words before it: "the 2nd chấm". */
    private static String key(String[] plain, int at, int used) {
        int count = 0;
        for (int i = 0; i < at; i++) if (plain[i].equals(plain[at])) count++;
        return plain[at] + count + "/" + used;
    }

    /** The mark word the text ends with, unless it is already in the set. Null when there is none. */
    static String pending(String text, Set<String> confirmed) {
        String[] plain = plainWords(text);
        int last = plain.length - 1;
        String previous = last > 0 ? plain[last - 1] : "";
        if (previous.equals("chấm") && second(plain[last]) != 0
                && !confirmed.contains(key(plain, last - 1, 1))) {
            if (last > 1 && plain[last - 2].equals("dấu")) return null;
            String key = key(plain, last - 1, 2);
            return confirmed.contains(key) ? null : key;
        }
        if (!candidate(plain[last]) || previous.equals("dấu")) return null;
        if (plain[last].equals("chấm") && previous.equals("hai") && last > 1 && plain[last - 2].equals("dấu")) return null;
        String key = key(plain, last, 1);
        return confirmed.contains(key) ? null : key;
    }

    /** The mark "chấm" makes together with the next word, or 0. */
    private static char second(String word) {
        switch (word) {
            case "phẩy": return ';';
            case "hỏi": return '?';
            case "than": return '!';
            default: return 0;
        }
    }

    private static boolean startsWithDigit(String word) {
        return !word.isEmpty() && Character.isDigit(word.charAt(0));
    }

    /** True when the text starts with a punctuation mark, which belongs directly after the previous word. */
    static boolean startsWithMark(String text) {
        return !text.isEmpty() && MARKS.indexOf(text.charAt(0)) >= 0;
    }

    /** Writes the marks: those said with "dấu", and those in the set (from {@link #pending}). */
    static String apply(String text, Set<String> confirmed) {
        if (text == null || text.trim().isEmpty()) return text;
        String[] words = text.trim().split("\\s+");
        String[] plain = plainWords(text);
        StringBuilder out = new StringBuilder();
        boolean capital = false;
        boolean glue = false;
        boolean changed = false;
        int i = 0;
        while (i < words.length) {
            boolean explicit = plain[i].equals("dấu") && i + 1 < words.length;
            int at = explicit ? i + 1 : i;
            String word = plain[at];
            String next = at + 1 < words.length ? plain[at + 1] : "";
            String before = i > 0 ? plain[i - 1] : "";
            boolean number = startsWithDigit(next) && startsWithDigit(before);
            boolean domain = word.equals("chấm") && !before.isEmpty() && DOMAINS.contains(next);
            char mark = 0;
            int used = 1;
            if (candidate(word)) {
                boolean one = confirmed.contains(key(plain, at, 1));
                boolean two = confirmed.contains(key(plain, at, 2));
                if (word.equals("chấm") && second(next) != 0 && (explicit ? !one : two)) {
                    mark = second(next);
                    used = 2;
                } else if (explicit || one || two || number || domain) {
                    mark = word.equals("chấm") ? '.' : ',';
                }
            } else if (explicit && word.equals("hai") && next.equals("chấm")) {
                mark = ':';
                used = 2;
            }
            if (mark == 0) {
                if (out.length() > 0 && !glue) out.append(' ');
                out.append(capital ? capitalised(words[i]) : words[i]);
                capital = false;
                glue = false;
                i++;
                continue;
            }
            changed = true;
            // The recogniser may already have put a mark there.
            while (out.length() > 0 && MARKS.indexOf(out.charAt(out.length() - 1)) >= 0) out.setLength(out.length() - 1);
            out.append(mark);
            // "3 phẩy 5" and "google chấm com" are written without a space.
            glue = used == 1 && (number || domain);
            capital = !glue && (mark == '.' || mark == '?' || mark == '!');
            i = at + used;
        }
        return changed ? out.toString() : text;
    }

    private static String capitalised(String word) {
        int first = word.codePointAt(0);
        return new StringBuilder().appendCodePoint(Character.toTitleCase(first))
            .append(word, Character.charCount(first), word.length()).toString();
    }
}
