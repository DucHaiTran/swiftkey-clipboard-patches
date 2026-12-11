package app.morphe.extension.swiftkey;

import java.util.HashSet;
import java.util.Set;

/**
 * Which "chấm" and "phẩy" of a growing spoken text are marks. One at the end of the text waits; the
 * owner runs the timer and calls {@link #confirm} when nothing more was said in time.
 */
final class PauseMarks {
    private final Set<String> confirmed = new HashSet<>();
    private String pending;
    private String words = "";

    /** The text so far. True when the wait must start again, because the words changed. */
    boolean update(String text) {
        String now = SpokenPunctuation.words(text);
        boolean changed = !now.equals(words);
        words = now;
        pending = SpokenPunctuation.pending(text, confirmed);
        return changed && pending != null;
    }

    /** The text ends with a word that may still become a mark. */
    boolean waiting() {
        return pending != null;
    }

    /** The speaker paused after the last word: it is a mark from now on. */
    void confirm() {
        if (pending != null) confirmed.add(pending);
        pending = null;
    }

    String write(String text) {
        return SpokenPunctuation.apply(text, confirmed);
    }

    void clear() {
        confirmed.clear();
        pending = null;
        words = "";
    }
}
