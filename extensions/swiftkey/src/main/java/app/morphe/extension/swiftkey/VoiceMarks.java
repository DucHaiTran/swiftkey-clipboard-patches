package app.morphe.extension.swiftkey;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The spoken punctuation of one utterance, as it grows ({@link VoicePunctuationTransformer}). A
 * phrase at the end of the text waits; the owner runs the timer and calls {@link #confirm} when
 * nothing more was said in time. Confirmed phrases stay marks in longer texts.
 */
final class VoiceMarks {
    private static final int MAX_CONFIRMED = 400;
    private static final String MARKS = ".,;:!?";

    private final Set<String> confirmed = new LinkedHashSet<>();
    private List<VoicePunctuationRules.Rule> rules;
    private boolean capitalize;
    private List<String> pending;
    private String words = "";
    /** Committed text before the utterance; null when unknown. */
    private String before;

    VoiceMarks(List<VoicePunctuationRules.Rule> rules, boolean capitalize) {
        settings(rules, capitalize);
    }

    void settings(List<VoicePunctuationRules.Rule> rules, boolean capitalize) {
        this.rules = rules == null ? Collections.emptyList() : rules;
        this.capitalize = capitalize;
    }

    /** The words alone, to tell whether two results say the same. */
    static String words(String text) {
        StringBuilder out = new StringBuilder();
        for (VoicePunctuationTransformer.Token token : VoicePunctuationTransformer.tokenize(text == null ? "" : text)) {
            if (out.length() > 0) out.append(' ');
            out.append(token.norm);
        }
        return out.toString();
    }

    /** True when the text starts with a punctuation mark, which belongs directly after the previous word. */
    static boolean startsWithMark(String text) {
        return text != null && !text.isEmpty() && MARKS.indexOf(text.charAt(0)) >= 0;
    }

    /** Nothing of a new utterance was heard yet. */
    boolean fresh() {
        return words.isEmpty() && confirmed.isEmpty();
    }

    List<VoicePunctuationRules.Rule> rules() {
        return rules;
    }

    void before(String text) {
        before = text;
    }

    String before() {
        return before;
    }

    /** The text so far. True when the wait must start again, because the words changed. */
    boolean update(String text) {
        String now = words(text);
        boolean changed = !now.equals(words);
        words = now;
        List<String> trailing = VoicePunctuationTransformer.trailingKeys(text, rules);
        pending = trailing.isEmpty() || confirmed.containsAll(trailing) ? null : trailing;
        return changed && pending != null;
    }

    /** The text ends with a phrase that may still become a mark. */
    boolean waiting() {
        return pending != null;
    }

    /** The speaker paused after the last words: they are marks from now on. */
    void confirm() {
        if (pending != null) confirmed.addAll(pending);
        pending = null;
        while (confirmed.size() > MAX_CONFIRMED) {
            Iterator<String> oldest = confirmed.iterator();
            oldest.next();
            oldest.remove();
        }
    }

    VoicePunctuationTransformer.Result result(String text) {
        return VoicePunctuationTransformer.transform(new String[] {text == null ? "" : text}, before, rules,
            confirmed, capitalize);
    }

    /** The text with its marks, without trailing spaces: SwiftKey puts the space before the next words. */
    String write(String text) {
        if (text == null) return null;
        return trimEnd(result(text).text);
    }

    static String trimEnd(String text) {
        int end = text.length();
        while (end > 0 && (text.charAt(end - 1) == ' ' || text.charAt(end - 1) == '\u00A0')) end--;
        return text.substring(0, end);
    }

    /** A new utterance: word positions start over. */
    void clear() {
        confirmed.clear();
        pending = null;
        words = "";
        before = null;
    }
}
