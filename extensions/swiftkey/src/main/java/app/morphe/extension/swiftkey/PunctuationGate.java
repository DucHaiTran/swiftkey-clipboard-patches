package app.morphe.extension.swiftkey;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.SpeechRecognizer;
import java.util.ArrayList;
import java.util.List;

/**
 * Stands between the speech recogniser and SwiftKey's listener (w50.c1) and writes the marks of
 * {@link VoiceMarks} into the results. The recogniser often finishes a segment before the pause after
 * "chấm" is long enough. SwiftKey cannot change a finished segment, so it gets that one as unfinished
 * until the pause is over or the next words come. Everything runs on the main thread.
 */
final class PunctuationGate implements RecognitionListener {
    private static final String FINAL = "final_result";
    private static final int PARTIAL = 0, SEGMENT = 1, RESULTS = 2;

    private final RecognitionListener target;
    private final long delay;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable paused = this::paused;
    private final VoiceMarks marks;
    private int sequence;
    /** Finished results kept back, in order: Object[]{kind, bundle}. All say the same words. */
    private final List<Object[]> held = new ArrayList<>();
    private String heldWords;
    private Bundle lastPartial;
    /** The words of the segment SwiftKey already has as finished; the recogniser may repeat it once. */
    private String finishedWords;
    private boolean finished;
    /**
     * A spoken line break SwiftKey was made to commit before the recogniser finished the segment, since it
     * cannot show a line break in the words it composes: the converted text and its words. Later results
     * of the segment repeat them, so only what follows goes to SwiftKey.
     */
    private String committedOut, committedWords;
    private boolean closed;

    PunctuationGate(RecognitionListener target, long delay, VoiceMarks marks) {
        this.target = target;
        this.delay = delay;
        this.marks = marks;
    }

    /**
     * Listening stopped: what SwiftKey shows is what it commits, so nothing may follow. A phrase still
     * waiting for its pause is converted in the committed text when the pause is over.
     */
    void close() {
        closed = true;
        committedOut = committedWords = null;
        held.clear();
        if (!marks.waiting()) handler.removeCallbacks(paused);
    }

    private static String text(Bundle results) {
        ArrayList<String> texts = results == null ? null : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return texts == null || texts.isEmpty() || texts.get(0) == null ? "" : texts.get(0).trim();
    }

    private void receive(int kind, Bundle results) {
        String text = text(results);
        if (kind != PARTIAL || text.isEmpty() || results.getBoolean(FINAL) || committedWords != null || closed) {
            VoiceTypingHooks.debug("in " + (kind == PARTIAL ? "partial" : kind == SEGMENT ? "segment" : "results")
                + (results.getBoolean(FINAL) ? " final" : "") + (closed ? " closed" : "")
                + (committedWords != null ? " committed=" + VoiceTypingHooks.quote(committedWords) : "")
                + " text=" + VoiceTypingHooks.quote(text));
        }
        if (closed) {
            pass(kind, results);
            return;
        }
        if (text.isEmpty()) {
            if (kind == RESULTS) endOfSpeech();
            if (kind == RESULTS || held.isEmpty()) pass(kind, results);
            return;
        }
        String words = VoiceMarks.words(text);
        boolean complete = kind != PARTIAL || results.getBoolean(FINAL);
        if (committedWords != null) {
            if (words.equals(committedWords)) {
                if (!complete) return;
                // The recogniser finished what SwiftKey already has.
                endCommitted();
                if (kind == RESULTS) pass(kind, empty(results));
                return;
            }
            if (!words.startsWith(committedWords + " ")) {
                VoiceTypingHooks.debug("recogniser changed the committed words: " + VoiceTypingHooks.quote(text));
                committedOut = committedWords = null;
            }
        }
        if (!held.isEmpty()) {
            if (words.equals(heldWords) && kind != RESULTS) {
                if (complete) held.add(new Object[] {kind, results});
                return;
            }
            // More was said in time, so the word stays a word; or the session is over.
            if (kind == RESULTS) marks.confirm();
            release();
        }
        if (finished) {
            if (kind == SEGMENT && words.equals(finishedWords)) {
                finishedWords = null;
                deliver(kind, results, true);
                return;
            }
            marks.clear();
            finished = false;
        }
        if (marks.fresh()) {
            marks.before(VoiceTypingHooks.textBeforeVoice());
            VoiceTypingHooks.newUtterance();
        }
        boolean restart = marks.update(text);
        if (restart || !marks.waiting()) handler.removeCallbacks(paused);
        if (kind == RESULTS) marks.confirm();
        if (restart && marks.waiting()) handler.postDelayed(paused, delay);
        if (!complete) {
            lastPartial = results;
            deliver(PARTIAL, results, true);
        } else if (marks.waiting()) {
            held.add(new Object[] {kind, results});
            heldWords = words;
            deliver(PARTIAL, results, false);
        } else {
            finish(words);
            deliver(kind, results, true);
            committedOut = committedWords = null;
        }
    }

    private void endCommitted() {
        committedOut = committedWords = null;
        handler.removeCallbacks(paused);
        marks.clear();
        finished = false;
        lastPartial = null;
    }

    private static Bundle empty(Bundle results) {
        Bundle changed = new Bundle(results);
        changed.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, new ArrayList<>());
        return changed;
    }

    private void finish(String words) {
        handler.removeCallbacks(paused);
        finished = true;
        finishedWords = words;
        lastPartial = null;
    }

    private void release() {
        List<Object[]> results = new ArrayList<>(held);
        held.clear();
        if (results.isEmpty()) return;
        finish(results.size() > 1 ? null : heldWords);
        for (Object[] result : results) deliver((Integer) result[0], (Bundle) result[1], true);
        committedOut = committedWords = null;
    }

    /** Nothing more was said after the word. */
    private void paused() {
        if (!marks.waiting()) return;
        if (closed) {
            marks.confirm();
            VoiceTypingHooks.rewriteCommittedTail(marks.rules());
            return;
        }
        marks.confirm();
        if (!held.isEmpty()) release();
        else if (lastPartial != null) {
            String text = text(lastPartial);
            if (committedWords == null && marks.write(text).endsWith("\n")) {
                // SwiftKey drops a line break from the words it composes: have it commit them now.
                Bundle commit = new Bundle(lastPartial);
                commit.putBoolean(FINAL, true);
                deliver(PARTIAL, commit, true);
                committedOut = marks.write(text);
                committedWords = VoiceMarks.words(text);
                lastPartial = null;
            } else {
                deliver(PARTIAL, lastPartial, true);
            }
        }
    }

    /** No words can follow any more, so the last word is a mark. */
    private void endOfSpeech() {
        if (closed || !marks.waiting()) return;
        handler.removeCallbacks(paused);
        paused();
    }

    private void deliver(int kind, Bundle results, boolean keepFinal) {
        Bundle changed = new Bundle(results);
        ArrayList<String> texts = new ArrayList<>();
        for (String text : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)) {
            if (!texts.isEmpty()) {
                texts.add(marks.write(text));
                continue;
            }
            VoicePunctuationTransformer.Result result = marks.result(text);
            String written = VoiceMarks.trimEnd(result.text);
            if (committedOut != null) written = afterCommitted(written, text);
            // SwiftKey ignores an empty result and would keep the words, as when "xóa từ" removed them all.
            if (written.isEmpty() && !text.trim().isEmpty()) written = VoiceTypingHooks.NOTHING;
            texts.add(written);
            VoiceTypingHooks.voiceOutput(text, written, result.committedDeletes, kind != PARTIAL && keepFinal
                || kind == PARTIAL && keepFinal && results.getBoolean(FINAL));
            VoiceTypingHooks.debug("hyp#" + (++sequence) + " " + (kind == PARTIAL ? "partial" : kind == SEGMENT
                ? "segment" : "results") + (keepFinal ? "" : " held") + " text=" + VoiceTypingHooks.quote(text)
                + " before=" + VoiceTypingHooks.quote(marks.before()) + " waiting=" + marks.waiting()
                + " out=" + VoiceTypingHooks.quote(written)
                + (result.committedDeletes.isEmpty() ? "" : " deletes=" + result.committedDeletes));
        }
        changed.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, texts);
        if (!keepFinal) changed.remove(FINAL);
        pass(kind, changed);
    }

    /** What follows the line break SwiftKey already committed. */
    private String afterCommitted(String written, String text) {
        if (written.startsWith(committedOut)) return written.substring(committedOut.length()).replaceFirst("^[ \u00A0]+", "");
        // The marks came out differently: write the following words as they were said.
        String[] said = text.trim().split("\\s+");
        int skip = committedWords.split(" ").length;
        StringBuilder rest = new StringBuilder();
        for (int index = skip; index < said.length; index++) rest.append(rest.length() > 0 ? " " : "").append(said[index]);
        return rest.toString();
    }

    private void pass(int kind, Bundle results) {
        if (kind == PARTIAL) target.onPartialResults(results);
        else if (kind == SEGMENT) target.onSegmentResults(results);
        else target.onResults(results);
    }

    @Override public void onPartialResults(Bundle partialResults) { receive(PARTIAL, partialResults); }
    @Override public void onSegmentResults(Bundle segmentResults) { receive(SEGMENT, segmentResults); }
    @Override public void onResults(Bundle results) { receive(RESULTS, results); }

    @Override public void onEndOfSegmentedSession() {
        endOfSpeech();
        target.onEndOfSegmentedSession();
    }

    @Override public void onError(int error) {
        endOfSpeech();
        target.onError(error);
    }

    @Override public void onReadyForSpeech(Bundle params) { target.onReadyForSpeech(params); }
    @Override public void onBeginningOfSpeech() { target.onBeginningOfSpeech(); }
    @Override public void onRmsChanged(float rmsdB) { target.onRmsChanged(rmsdB); }
    @Override public void onBufferReceived(byte[] buffer) { target.onBufferReceived(buffer); }
    @Override public void onEndOfSpeech() { target.onEndOfSpeech(); }
    @Override public void onEvent(int eventType, Bundle params) { target.onEvent(eventType, params); }
}
