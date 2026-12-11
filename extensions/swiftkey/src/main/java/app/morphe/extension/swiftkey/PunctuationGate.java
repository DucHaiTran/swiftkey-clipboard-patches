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
 * {@link PauseMarks} into the results. The recogniser often finishes a segment before the pause after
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
    private final PauseMarks marks = new PauseMarks();
    /** Finished results kept back, in order: Object[]{kind, bundle}. All say the same words. */
    private final List<Object[]> held = new ArrayList<>();
    private String heldWords;
    private Bundle lastPartial;
    /** The words of the segment SwiftKey already has as finished; the recogniser may repeat it once. */
    private String finishedWords;
    private boolean finished;
    private boolean closed;

    PunctuationGate(RecognitionListener target, long delay) {
        this.target = target;
        this.delay = delay;
    }

    /** Listening stopped: what SwiftKey shows is what it commits, so nothing may follow. */
    void close() {
        closed = true;
        handler.removeCallbacks(paused);
        held.clear();
    }

    private static String text(Bundle results) {
        ArrayList<String> texts = results == null ? null : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return texts == null || texts.isEmpty() || texts.get(0) == null ? "" : texts.get(0).trim();
    }

    private void receive(int kind, Bundle results) {
        String text = text(results);
        if (closed) {
            pass(kind, results);
            return;
        }
        if (text.isEmpty()) {
            if (kind == RESULTS) endOfSpeech();
            if (kind == RESULTS || held.isEmpty()) pass(kind, results);
            return;
        }
        String words = SpokenPunctuation.words(text);
        boolean complete = kind != PARTIAL || results.getBoolean(FINAL);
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
        }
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
    }

    /** Nothing more was said after the word. */
    private void paused() {
        if (closed || !marks.waiting()) return;
        marks.confirm();
        if (!held.isEmpty()) release();
        else if (lastPartial != null) deliver(PARTIAL, lastPartial, true);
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
        for (String text : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)) texts.add(marks.write(text));
        changed.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, texts);
        if (!keepFinal) changed.remove(FINAL);
        pass(kind, changed);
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
