package app.morphe.extension.swiftkey;

import android.content.Context;
import android.content.SharedPreferences;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.util.Log;
import android.view.MotionEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Gboard-style voice typing for SwiftKey.
 *
 * Stop after send: when a messaging app empties its text field (as WhatsApp and Telegram do after the
 * send button), voice typing stops and the words still being recognised are dropped, so the sent
 * message does not come back. Apps empty the field either in place (a selection update to 0,0) or by
 * replacing the text, which restarts the input; both are handled. Translator: a microphone in
 * SwiftKey's translator box ({@link TranslatorVoiceInput}). Any key stops listening, and the spoken words for
 * punctuation become marks ({@link VoicePunctuationTransformer}, through {@link PunctuationGate}). The patch
 * calls the public hooks on the main thread.
 */
public final class VoiceTypingHooks {
    private static final String TAG = "MorpheVoice";
    static final String PREFS = "morphe_voice_typing";
    static final String KEY_STOP_AFTER_SEND = "stop_after_send";
    static final String KEY_SPOKEN_PUNCTUATION = "spoken_punctuation";
    static final String KEY_PUNCTUATION_DELAY = "punctuation_delay_ms";
    static final String KEY_TOOLBAR = "toolbar_while_listening";
    static final String KEY_AUTO_CAPITALIZE = "auto_capitalize";
    static final String KEY_PUNCTUATION_RULES = "punctuation_rules";
    static final int MIN_DELAY = 250, DEFAULT_DELAY = 500, MAX_DELAY = 2000, DELAY_STEP = 250;

    private static Context appContext;
    private static InputMethodService service;
    /** SwiftKey's voice typing view model while its panel is open. */
    private static Object session;
    private static boolean listening;
    private static boolean dropPending;
    /** The field held text during this voice session, so an empty field means the app emptied it. */
    private static boolean sawText;
    private static PunctuationGate gate;
    private static Method stopMethod;
    private static Object stopTrigger;
    /** The theme view model given to the translator box. */
    private static Object translatorTheme;
    /** SwiftKey's translator panel while it is attached to the keyboard. */
    private static android.view.View translatorPanel;

    private VoiceTypingHooks() {}

    /** KeyboardService.onCreate. */
    public static void start(Object keyboardService) {
        try {
            service = (InputMethodService) keyboardService;
            appContext = service.getApplicationContext();
            Log.i(TAG, "started");
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not start", error);
        }
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static boolean enabled(String key, boolean fallback) {
        return appContext != null && prefs(appContext).getBoolean(key, fallback);
    }

    /** The voice typing view model starts observing: the voice panel opened. */
    public static void attach(Object viewModel) {
        session = viewModel;
        dropPending = false;
        sawText = !fieldEmpty();
        Log.i(TAG, "voice panel opened, field has text " + sawText);
    }

    /** True when the current text field exists and holds no text at all. */
    private static boolean fieldEmpty() {
        try {
            InputConnection connection = service == null ? null : service.getCurrentInputConnection();
            if (connection == null) return false;
            CharSequence before = connection.getTextBeforeCursor(1, 0);
            CharSequence after = connection.getTextAfterCursor(1, 0);
            return before != null && before.length() == 0 && after != null && after.length() == 0;
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not read the text field", error);
            return false;
        }
    }

    /** The translator box microphone started listening. */
    static void translatorMicStarted() {
        sawText = !fieldEmpty();
    }

    /** KeyboardService.onStartInput, before SwiftKey handles it. */
    public static void onStartInput(Object keyboardService, EditorInfo info, boolean restarting) {
        try {
            boolean translator = TranslatorVoiceInput.inUse();
            if (session == null && !translator) return;
            Log.i(TAG, "input started, restarting " + restarting + ", selection " + info.initialSelStart + ","
                + info.initialSelEnd + " in " + info.packageName + (translator ? ", translator" : ""));
            // Replacing the text (setText("") after send) restarts the input with an empty field.
            if (!restarting || !sawText || info.initialSelStart > 0 || info.initialSelEnd > 0) return;
            if (!enabled(KEY_STOP_AFTER_SEND, true) || !fieldEmpty()) return;
            Log.i(TAG, "the app emptied the field, stopping voice typing");
            if (session != null) stopWithoutCommit();
            if (translator) TranslatorVoiceInput.appFieldEmptied();
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not check the restarted field", error);
        }
    }

    /** KeyboardService.onFinishInput. */
    public static void onFinishInput() {
        if (session != null) Log.i(TAG, "input finished");
    }

    /** TranslatorLanguagePickerLayout.onAttachedToWindow. */
    public static void translatorShown(Object panel) {
        translatorPanel = (android.view.View) panel;
        Log.i(TAG, "translator shown, from " + translatorLanguage("k") + " to " + translatorLanguage("l"));
    }

    /** TranslatorLanguagePickerLayout.onDetachedFromWindow. */
    public static void translatorHidden(Object panel) {
        if (translatorPanel == panel) translatorPanel = null;
        Log.i(TAG, "translator hidden");
    }

    /** The translator panel's language ("k" model, "k" source / "l" destination, "a" id in 9.13.19.3). */
    private static String translatorLanguage(String which) {
        android.view.View panel = translatorPanel;
        if (panel == null) return null;
        try {
            Object model = field(panel, "k");
            Object language = model == null ? null : field(model, which);
            Object id = language == null ? null : field(language, "a");
            if (!(id instanceof String) || "autodetect_id".equals(id)) return null;
            return VoiceTranslator.googleCode((String) id);
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Could not read the translator language", error);
            return null;
        }
    }

    static String translatorSourceLanguage() {
        return translatorLanguage("k");
    }

    /** The translator text box was built (of0.z constructor). */
    public static void translatorBox(Object box, android.view.View button, android.widget.EditText field) {
        try {
            TranslatorVoiceInput.install(button, field);
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not add the translator microphone", error);
        }
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        java.lang.reflect.Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }


    /**
     * The voice panel closes (view model T). When unfinished is true SwiftKey is about to commit the
     * words still being recognised; over a field the app emptied, that would bring the sent message back.
     */
    public static void detach(Object viewModel, boolean unfinished) {
        Log.i(TAG, "voice panel closed, unfinished words " + unfinished);
        if (session != viewModel) return;
        if (unfinished && sawText && enabled(KEY_STOP_AFTER_SEND, true) && fieldEmpty()) {
            Log.i(TAG, "the field is empty, dropping the unfinished words");
            dropPending = true;
        }
        session = null;
        listening = false;
    }

    /** Every voice typing state change: true while SwiftKey starts, listens or shows results. */
    public static void onVoiceState(boolean active) {
        if (active != listening) Log.i(TAG, "listening " + active);
        listening = active;
        if (!active && gate != null) {
            gate.close();
            gate = null;
        }
    }

    /** Called where SwiftKey would commit the unfinished words on stop. True drops them. */
    public static boolean consumeDrop() {
        boolean drop = dropPending;
        dropPending = false;
        Log.i(TAG, "voice typing stops" + (drop ? ", unfinished words dropped" : ""));
        return drop;
    }

    /** KeyboardService.onUpdateSelection, before SwiftKey handles it. */
    public static void onUpdateSelection(Object keyboardService, int oldSelStart, int oldSelEnd,
            int newSelStart, int newSelEnd, int candidatesStart, int candidatesEnd) {
        try {
            boolean wasComposing = composing();
            trackSelection(newSelStart, newSelEnd, candidatesStart, candidatesEnd);
            if (session != null && listening && !applying
                    && android.os.SystemClock.uptimeMillis() - editedAt > 800
                    && android.os.SystemClock.uptimeMillis() - rewrittenAt > 800 && cursorMovedByUser(wasComposing, oldSelStart, oldSelEnd,
                    newSelStart, newSelEnd, candidatesStart, candidatesEnd)) {
                tappedAt = android.os.SystemClock.uptimeMillis();
                tappedStart = newSelStart;
                tappedEnd = newSelEnd;
                stopListening("cursor moved in the text");
            }
            if (session != null) Log.i(TAG, "selection " + oldSelStart + "," + oldSelEnd + " -> " + newSelStart + ","
                + newSelEnd + " composing " + candidatesStart + "," + candidatesEnd + " session " + (session != null));
            keepTappedCursor(newSelStart, newSelEnd, candidatesStart);
            boolean translator = TranslatorVoiceInput.inUse();
            if (session == null && !translator) return;
            if (oldSelEnd > 0 || newSelEnd > 0) sawText = true;
            // Between sentences SwiftKey briefly stops listening, so any open voice session counts.
            if (oldSelEnd <= 0) return;
            if (newSelStart != 0 || newSelEnd != 0 || candidatesStart >= 0) return;
            if (!enabled(KEY_STOP_AFTER_SEND, true) || !fieldEmpty()) return;
            if (session != null) {
                // The app emptied the field: the message was sent. Stop without re-inserting it.
                Log.i(TAG, "field cleared by the app, stopping voice typing");
                stopWithoutCommit();
            }
            // The translator replaces its text in the field as the box changes; an empty field while
            // the box still holds text, and still empty a moment later, means the app sent it.
            if (translator && TranslatorVoiceInput.hasText()) {
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    if (TranslatorVoiceInput.inUse() && fieldEmpty()) {
                        Log.i(TAG, "field cleared by the app, stopping the translator microphone");
                        TranslatorVoiceInput.appFieldEmptied();
                    }
                }, 300);
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not check the cleared field", error);
        }
    }

    /**
     * A touch on the keys (KeyboardFrame.dispatchTouchEvent, before the key sees it): any key, also shift or
     * 123, stops listening at once. The words shown so far stay.
     */
    public static void onKeyboardTouch(MotionEvent event) {
        int action = event.getActionMasked();
        if (action != MotionEvent.ACTION_DOWN && action != MotionEvent.ACTION_POINTER_DOWN) return;
        stopListening("key pressed");
    }

    /** The app's text field was tapped (InputMethodService.onViewClicked), as when moving the cursor. */
    public static void onViewClicked() {
        if (session != null && listening) {
            tappedAt = android.os.SystemClock.uptimeMillis();
            tappedStart = -1;
        }
        stopListening("text field tapped");
    }

    /**
     * Voice typing keeps the cursor at the end of the words it composes, and changes nothing while it
     * composes nothing. A cursor elsewhere means the text was touched, also in apps that do not report taps.
     */
    static boolean cursorMovedByUser(boolean wasComposing, int oldSelStart, int oldSelEnd, int newSelStart,
            int newSelEnd, int candidatesStart, int candidatesEnd) {
        if (candidatesStart >= 0) return newSelStart != newSelEnd || newSelEnd != candidatesEnd;
        // Emptied after sending is handled on its own; a commit of the composed words ends composing.
        // Voice typing only adds words after the cursor, so a cursor further back was placed there.
        if (wasComposing || newSelEnd == 0) return false;
        return newSelEnd < oldSelEnd || newSelStart != newSelEnd && (newSelStart != oldSelStart || newSelEnd != oldSelEnd);
    }

    /** When the text was tapped to stop listening, and the cursor the tap placed. */
    private static long tappedAt;
    private static int tappedStart = -1, tappedEnd = -1;

    /**
     * Stopping commits the unfinished words, which moves the cursor to their end. A tap on the text
     * meant to place the cursor there, so it is put back.
     */
    private static void keepTappedCursor(int newSelStart, int newSelEnd, int candidatesStart) {
        if (android.os.SystemClock.uptimeMillis() - tappedAt > 1000) return;
        if (candidatesStart >= 0) {
            tappedStart = newSelStart;
            tappedEnd = newSelEnd;
        } else if (tappedStart >= 0 && (newSelStart != tappedStart || newSelEnd != tappedEnd)) {
            InputConnection connection = service == null ? null : service.getCurrentInputConnection();
            int start = tappedStart, end = tappedEnd;
            tappedAt = 0;
            tappedStart = -1;
            if (connection != null) connection.setSelection(start, end);
        } else {
            tappedAt = 0;
        }
    }

    /** Stops the voice bar or the translator microphone at once; the words shown so far stay. */
    static void stopListening(String reason) {
        stopListeningNow(reason);
    }

    private static void stopListeningNow(String reason) {
        TranslatorVoiceInput.stopListening(reason);
        Object viewModel = session;
        if (viewModel == null || !listening) return;
        Log.i(TAG, reason + ", stopping voice typing");
        try {
            if (stopMethod == null) findStop(viewModel.getClass());
            stopMethod.invoke(viewModel, stopTrigger);
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Could not stop voice typing", error);
        }
    }

    static InputMethodService inputService() {
        return service;
    }

    static boolean spokenPunctuation() {
        return enabled(KEY_SPOKEN_PUNCTUATION, true);
    }

    static boolean autoCapitalize() {
        return enabled(KEY_AUTO_CAPITALIZE, true);
    }

    /** Between 0.25 and 2 seconds, in steps of 0.25. */
    static int sanitizeDelay(int value) {
        int clamped = Math.max(MIN_DELAY, Math.min(MAX_DELAY, value));
        return Math.round(clamped / (float) DELAY_STEP) * DELAY_STEP;
    }

    /** How long nothing may be said after a spoken mark before it becomes the mark. */
    static int punctuationDelay(Context context) {
        try {
            return sanitizeDelay(prefs(context).getInt(KEY_PUNCTUATION_DELAY, DEFAULT_DELAY));
        } catch (RuntimeException error) {
            return DEFAULT_DELAY;
        }
    }

    private static String rulesSource;
    private static List<VoicePunctuationRules.Rule> activeRules;

    /** The phrase list, as saved (the built-in one when nothing is saved). */
    static List<VoicePunctuationRules.Rule> readRules(Context context) {
        return VoicePunctuationRules.parse(prefs(context).getString(KEY_PUNCTUATION_RULES, ""));
    }

    /** Saves the whole list; null brings the built-in list back. */
    static void writeRules(Context context, List<VoicePunctuationRules.Rule> rules) {
        SharedPreferences.Editor editor = prefs(context).edit();
        if (rules == null) editor.remove(KEY_PUNCTUATION_RULES);
        else editor.putString(KEY_PUNCTUATION_RULES, VoicePunctuationRules.serialize(rules));
        editor.apply();
    }

    /** The enabled phrases, longest first; none when spoken punctuation is off. */
    static List<VoicePunctuationRules.Rule> activeRules() {
        if (appContext == null || !spokenPunctuation()) return new ArrayList<>();
        String source = prefs(appContext).getString(KEY_PUNCTUATION_RULES, "");
        if (activeRules == null || !source.equals(rulesSource)) {
            rulesSource = source;
            activeRules = VoicePunctuationRules.active(VoicePunctuationRules.parse(source));
        }
        return activeRules;
    }

    /** SwiftKey gives its speech recogniser this listener (w50.o). */
    public static RecognitionListener recognitionListener(RecognitionListener listener) {
        if (gate != null) gate.close();
        gate = null;
        voiceEnded();
        if (!spokenPunctuation() && !autoCapitalize()) return listener;
        gate = new PunctuationGate(listener, punctuationDelay(appContext),
            new VoiceMarks(activeRules(), autoCapitalize()));
        return gate;
    }

    // ---- Edits of committed text for spoken punctuation ----

    private static Handler main;

    private static void post(Runnable action) {
        if (main == null) main = new Handler(Looper.getMainLooper());
        main.post(action);
    }
    private static int selStart = -1, selEnd = -1, candStart = -1, candEnd = -1;
    /** "Xóa từ" commands whose word is in the committed text: to delete, and deleted. */
    private static final java.util.Set<String> deletesPending = new java.util.LinkedHashSet<>();
    private static final java.util.Set<String> deletesDone = new java.util.LinkedHashSet<>();
    /** The converted text of the latest result: what voice typing has put in the field. */
    private static String lastOutput = "";
    /** A spoken line break went into the field; a space SwiftKey puts after it is dropped. */
    private static boolean lineBreak;
    /** Edits made here: their selection updates are not voice typing. */
    private static boolean applying;
    /** When this code last changed the text; the selection updates it causes come a little later. */
    private static long editedAt;
    /**
     * When voice typing last changed words it had already written ("ram phẩy" became "ram,"): where the
     * editor does not compose, SwiftKey rewrites them in the field and the cursor moves back.
     */
    private static long rewrittenAt;
    /**
     * Words a spoken line break ended, and until when SwiftKey may write them a second time after it: where
     * the editor does not compose, SwiftKey commits them again once the line break is in.
     */
    private static String repeatGuard;
    private static long repeatGuardUntil;

    private static boolean composing() {
        return candStart >= 0 && candEnd > candStart;
    }

    /** The text before what voice typing is about to compose; null when unknown. */
    static String textBeforeVoice() {
        try {
            InputConnection connection = service == null ? null : service.getCurrentInputConnection();
            if (connection == null || selStart != selEnd) return null;
            if (!composing()) {
                CharSequence before = connection.getTextBeforeCursor(64, 0);
                return before == null ? null : before.toString();
            }
            int composed = selEnd - candStart;
            if (composed < 0) return null;
            CharSequence text = connection.getTextBeforeCursor(64 + composed, 0);
            if (text == null || text.length() < composed) return null;
            return text.subSequence(0, text.length() - composed).toString();
        } catch (RuntimeException error) {
            return null;
        }
    }

    /** A new utterance starts: earlier "xóa từ" commands are done with. */
    static void newUtterance() {
        deletesDone.clear();
        lastOutput = "";
    }

    /** The converted text of the latest finished result, until it is checked in the field. */
    private static String finishedOutput;
    /** SwiftKey ignores an empty result, so the gate gives it this instead; it is removed once committed. */
    static final String NOTHING = "\u200B";

    /**
     * The gate gave SwiftKey this converted text; deletes name "xóa từ" said before any word of it. Finished
     * is true when SwiftKey commits it.
     */
    static void voiceOutput(String raw, String text, List<String> deletes, boolean finished) {
        String next = text == null ? "" : text;
        if (!lastOutput.isEmpty() && !next.startsWith(lastOutput)) rewrittenAt = android.os.SystemClock.uptimeMillis();
        if (!next.equals(lastOutput)) repeatGuard = null;
        lastOutput = next;
        for (String key : deletes) {
            if (!deletesDone.contains(key)) deletesPending.add(key);
        }
        if (finished) finishedOutput = lastOutput;
        if (!composing() && (finished || !deletesPending.isEmpty())) post(VoiceTypingHooks::reconcile);
    }

    /** Voice typing ended: nothing more to delete. */
    static void voiceEnded() {
        deletesPending.clear();
        deletesDone.clear();
        finishedOutput = null;
    }

    private static void trackSelection(int newSelStart, int newSelEnd, int candidatesStart, int candidatesEnd) {
        selStart = newSelStart;
        selEnd = newSelEnd;
        candStart = candidatesStart;
        candEnd = candidatesEnd;
        if (applying || composing()) return;
        dropRepeatedWords();
        if (finishedOutput != null || !deletesPending.isEmpty()) reconcile();
        if (lineBreak) post(VoiceTypingHooks::trimSpaceAfterLineBreak);
    }

    /**
     * Once SwiftKey committed what was said (nothing composing), makes the field say what the gate gave it.
     * SwiftKey trims line breaks off the words it commits and keeps its space before a mark that starts
     * them; and "xóa từ" said before any other word removes the last word before them.
     */
    private static void reconcile() {
        if (composing() || selStart != selEnd || fieldComposing()) return;
        String out = finishedOutput != null ? finishedOutput : lastOutput;
        int deletes = deletesPending.size();
        finishedOutput = null;
        deletesDone.addAll(deletesPending);
        deletesPending.clear();
        String core = out.trim();
        boolean nothing = out.equals(NOTHING);
        boolean attach = core.isEmpty() ? out.indexOf('\n') >= 0
            : VoicePunctuationRules.kindOf(core.substring(0, 1)) == VoicePunctuationRules.Kind.CLOSING;
        if (deletes == 0 && !attach && out.equals(core) && !nothing) return;
        try {
            InputConnection connection = service == null ? null : service.getCurrentInputConnection();
            if (connection == null) return;
            CharSequence read = connection.getTextBeforeCursor(1024, 0);
            if (read == null) return;
            String text = read.toString();
            String body = VoiceMarks.trimEnd(text);
            String trailing = text.substring(body.length());
            if (body.length() < core.length()
                || !body.regionMatches(true, body.length() - core.length(), core, 0, core.length())) {
                debug("field does not end with " + quote(core) + ": " + quote(body));
                return;
            }
            String head = body.substring(0, body.length() - core.length());
            String kept = head;
            for (int index = 0; index < deletes; index++) {
                String shorter = VoicePunctuationTransformer.dropLastWord(kept);
                if (shorter == null) break;
                kept = shorter;
            }
            String words = nothing ? "" : body.substring(head.length());
            if (nothing) {
                kept = VoiceMarks.trimEnd(kept);
                String wanted = kept.isEmpty() || kept.endsWith("\n") ? kept : kept + " ";
                if (!wanted.equals(text)) replaceEnd(connection, text, wanted);
                debug("committed text fixed: " + quote(text) + " -> " + quote(wanted) + ", " + deletes + " word(s) deleted");
                return;
            }
            if (out.startsWith("\n") || attach) {
                kept = VoiceMarks.trimEnd(kept);
            } else if (!kept.equals(head) && !kept.isEmpty() && !words.isEmpty()
                && !Character.isWhitespace(kept.charAt(kept.length() - 1))) {
                kept += " ";
            }
            // The field keeps SwiftKey's capitals; the line breaks and spaces are the gate's.
            String written = (out.startsWith("\n") && !core.isEmpty() ? "\n" : "") + words
                + (out.endsWith("\n") ? "\n" : "");
            if (core.isEmpty() && out.indexOf('\n') >= 0) written = "\n";
            String wanted = kept + written + (written.endsWith("\n") ? "" : trailing);
            if (wanted.equals(text)) return;
            if (written.endsWith("\n")) {
                lineBreak = true;
                if (!words.trim().isEmpty()) {
                    repeatGuard = words.trim();
                    repeatGuardUntil = android.os.SystemClock.uptimeMillis() + 4000;
                }
            }
            replaceEnd(connection, text, wanted);
            debug("committed text fixed: " + quote(text) + " -> " + quote(wanted)
                + (deletes > 0 ? ", " + deletes + " word(s) deleted" : ""));
        } catch (RuntimeException error) {
            debug("fixing the committed text failed " + error);
        }
    }

    /**
     * The editor still holds composing text, which SwiftKey is about to commit: the selection updates may
     * not have said so yet. Changing the text now would make SwiftKey type its words a second time.
     */
    private static boolean fieldComposing() {
        try {
            InputConnection connection = service == null ? null : service.getCurrentInputConnection();
            if (connection == null) return false;
            CharSequence text = connection.getTextBeforeCursor(1024, InputConnection.GET_TEXT_WITH_STYLES);
            if (!(text instanceof android.text.Spanned)) return false;
            return android.view.inputmethod.BaseInputConnection.getComposingSpanStart(
                new android.text.SpannableString(text)) >= 0;
        } catch (RuntimeException error) {
            return false;
        }
    }

    /** SwiftKey wrote the words before a spoken line break again after it: drop the copy. */
    private static void dropRepeatedWords() {
        String words = repeatGuard;
        if (words == null) return;
        if (android.os.SystemClock.uptimeMillis() > repeatGuardUntil) {
            repeatGuard = null;
            return;
        }
        if (selStart != selEnd || fieldComposing()) return;
        try {
            InputConnection connection = service == null ? null : service.getCurrentInputConnection();
            if (connection == null) return;
            CharSequence read = connection.getTextBeforeCursor(1024, 0);
            if (read == null) return;
            String text = read.toString();
            int cut = repeatedTail(text, words);
            if (cut < 0) return;
            repeatGuard = null;
            replaceEnd(connection, text, text.substring(0, cut));
            debug("dropped words written again after a line break: " + quote(text.substring(cut)));
        } catch (RuntimeException error) {
            debug("dropping repeated words failed " + error);
        }
    }

    /** Where the copy of words after the last line break starts, or -1 when the text does not end with one. */
    static int repeatedTail(String text, String words) {
        String body = VoiceMarks.trimEnd(text);
        int newline = body.lastIndexOf('\n');
        if (newline < 0) return -1;
        String after = body.substring(newline + 1).trim();
        String before = VoiceMarks.trimEnd(body.substring(0, newline));
        if (after.isEmpty() || !after.equalsIgnoreCase(words.trim())) return -1;
        if (!before.regionMatches(true, Math.max(0, before.length() - words.trim().length()), words.trim(), 0,
            words.trim().length())) return -1;
        return newline + 1;
    }

    /** Voice typing may still put a space at the start of a spoken new line; drop it. */
    private static void trimSpaceAfterLineBreak() {
        if (!lineBreak || composing() || selStart != selEnd || fieldComposing()) return;
        lineBreak = false;
        try {
            InputConnection connection = service == null ? null : service.getCurrentInputConnection();
            if (connection == null) return;
            CharSequence read = connection.getTextBeforeCursor(1024, 0);
            if (read == null) return;
            String text = read.toString();
            int newline = text.lastIndexOf('\n');
            if (newline < 0) return;
            int spaces = 0;
            while (newline + 1 + spaces < text.length()
                && (text.charAt(newline + 1 + spaces) == ' ' || text.charAt(newline + 1 + spaces) == '\u00A0')) {
                spaces++;
            }
            if (spaces == 0) return;
            replaceEnd(connection, text, text.substring(0, newline + 1) + text.substring(newline + 1 + spaces));
            debug("trimmed " + spaces + " space(s) after a line break");
        } catch (RuntimeException error) {
            debug("trim after line break failed " + error);
        }
    }

    /**
     * SwiftKey committed the text before the pause after a spoken mark was over (listening stopped):
     * rewrite the end of the committed text.
     */
    static void rewriteCommittedTail(List<VoicePunctuationRules.Rule> rules) {
        if (composing() || selStart != selEnd || fieldComposing()) return;
        try {
            InputConnection connection = service == null ? null : service.getCurrentInputConnection();
            if (connection == null) return;
            CharSequence read = connection.getTextBeforeCursor(64, 0);
            if (read == null) return;
            String text = read.toString();
            String body = VoiceMarks.trimEnd(text);
            Object[] rewrite = VoicePunctuationTransformer.rewriteCommittedTail(body, rules);
            debug("committed " + quote(body) + " rewrite " + (rewrite != null));
            if (rewrite == null) return;
            String wanted = body.substring(0, body.length() - (Integer) rewrite[0])
                + VoiceMarks.trimEnd((String) rewrite[1]);
            if (wanted.indexOf('\n') >= 0) lineBreak = true;
            replaceEnd(connection, text, wanted);
        } catch (RuntimeException error) {
            debug("committed rewrite failed " + error);
        }
    }

    /** Replaces the text before the cursor with wanted, changing only the end that differs, in one edit. */
    private static void replaceEnd(InputConnection connection, String text, String wanted) {
        int common = 0;
        int limit = Math.min(text.length(), wanted.length());
        while (common < limit && text.charAt(common) == wanted.charAt(common)) common++;
        int deleteCount = text.length() - common;
        String replacement = wanted.substring(common);
        if (deleteCount == 0 && replacement.isEmpty()) return;
        applying = true;
        editedAt = android.os.SystemClock.uptimeMillis();
        connection.beginBatchEdit();
        try {
            if (deleteCount > 0) connection.deleteSurroundingText(deleteCount, 0);
            if (!replacement.isEmpty()) connection.commitText(replacement, 1);
        } finally {
            connection.endBatchEdit();
            post(() -> applying = false);
        }
    }

    static String quote(CharSequence text) {
        if (text == null) return "null";
        String value = text.toString();
        if (value.length() > 60) value = "…" + value.substring(value.length() - 60);
        return "\"" + value.replace("\n", "\\n") + "\"";
    }

    private static java.io.File logFile;

    /** For spoken punctuation: logcat and getExternalFilesDir()/voice-punct.log (Samsung logcat turns over fast). */
    static void debug(String line) {
        Log.i(TAG, line);
        try {
            if (appContext == null) return;
            if (logFile == null) {
                java.io.File dir = appContext.getExternalFilesDir(null);
                if (dir == null) return;
                logFile = new java.io.File(dir, "voice-punct.log");
            }
            if (logFile.length() > 512 * 1024) {
                java.io.File old = new java.io.File(logFile.getParentFile(), "voice-punct.old.log");
                old.delete();
                logFile.renameTo(old);
            }
            try (java.io.FileWriter writer = new java.io.FileWriter(logFile, true)) {
                writer.write(new java.text.SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(new java.util.Date())
                    + " " + line + "\n");
            }
        } catch (java.io.IOException | RuntimeException ignored) {
        }
    }

    /**
     * The toolbar asks what is shown over the keyboard (za0.c) and hides unless it is HIDDEN. For voice
     * typing and the translator the answer is HIDDEN too, so the toolbar and its arrow stay.
     */
    public static Object superlayForToolbar(Object state) {
        if (!(state instanceof Enum)) return state;
        String name = ((Enum<?>) state).name();
        if (!name.equals("MULTI_MODAL_VOICE") && !name.equals("TRANSLATOR") || !enabled(KEY_TOOLBAR, true)) return state;
        for (Object other : ((Enum<?>) state).getDeclaringClass().getEnumConstants()) {
            if ("HIDDEN".equals(((Enum<?>) other).name())) return other;
        }
        return state;
    }

    private static int toolbarRow, superlayRow, panelRow;
    private static boolean panelShown;

    /**
     * The rows of the keyboard from top to bottom (oe0.m0), given the rows that are shown. SwiftKey
     * places the voice bar or translator above the toolbar; with both shown, it goes directly below it.
     */
    public static List<Integer> keyboardRows(List<Integer> rows, List<Integer> shown) {
        if (toolbarRow == 0 || superlayRow == 0) {
            toolbarRow = viewId("toolbar_frame");
            superlayRow = viewId("superlay_frame");
            panelRow = viewId("extended_frame");
        }
        boolean panel = shown.contains(panelRow);
        // A toolbar panel such as the clipboard opened over the keys: do not go on listening behind it.
        if (panel && !panelShown) new Handler(Looper.getMainLooper()).post(() -> stopListening("a panel opened"));
        panelShown = panel;
        return KeyboardRows.arrange(rows, shown, toolbarRow, superlayRow);
    }

    private static int viewId(String name) {
        if (appContext == null) return 0;
        int id = appContext.getResources().getIdentifier(name, "id", "com.touchtype.swiftkey");
        return id != 0 ? id : appContext.getResources().getIdentifier(name, "id", appContext.getPackageName());
    }

    /**
     * SwiftKey puts a space before every finished segment, except one that is a single mark: "chào" then
     * ", mai gặp" would give "chào , mai gặp". Such a segment (w50.d1: "a" results, "b" speaking, "c"
     * config, "d" received audio, "e" trigger) is split into the mark and the rest. Null leaves it as it is.
     */
    public static Object[] splitSegment(Object segment) {
        try {
            List<?> results = (List<?>) field(segment, "a");
            if (results.isEmpty()) return null;
            Object first = results.get(0);
            String text = ((String) field(first, "a")).trim();
            if (!VoiceMarks.startsWithMark(text) || text.length() < 2) return null;
            String rest = text.substring(1).trim();
            if (rest.isEmpty()) return null;
            return new Object[] {segment(segment, first, text.substring(0, 1)), segment(segment, first, rest)};
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Could not split the segment", error);
            return null;
        }
    }

    private static Object segment(Object like, Object result, String text) throws ReflectiveOperationException {
        Object changed = result.getClass().getConstructor(String.class, Float.class)
            .newInstance(text, field(result, "b"));
        List<Object> results = new ArrayList<>();
        results.add(changed);
        return like.getClass().getConstructors()[0].newInstance(results, field(like, "b"), field(like, "c"),
            field(like, "d"), field(like, "e"));
    }

    /** The translator box is being built with this theme view model (nd0.i). */
    public static void translatorTheme(Object themeViewModel) {
        translatorTheme = themeViewModel;
    }

    /**
     * The colours SwiftKey gives its voice bar's microphone (bars, circle) in the current theme, from
     * a.a.I0(theme).e in 9.13.19.3. Null when they cannot be read.
     */
    static int[] microphoneColors() {
        try {
            Object data = field(translatorTheme, "c");
            Object theme = data.getClass().getMethod("d").invoke(data);
            Class<?> builder = Class.forName("a.a", false, theme.getClass().getClassLoader());
            Object voice = builder.getMethod("I0", theme.getClass()).invoke(null, theme);
            Object button = field(voice, "e");
            return new int[] {(Integer) field(button, "a"), (Integer) field(button, "b")};
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Could not read the microphone colours", error);
            return null;
        }
    }

    private static void stopWithoutCommit() {
        Object viewModel = session;
        if (viewModel == null) return;
        try {
            if (stopMethod == null) findStop(viewModel.getClass());
            dropPending = true;
            stopMethod.invoke(viewModel, stopTrigger);
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Could not stop voice typing", error);
        } finally {
            dropPending = false;
        }
    }

    /**
     * The stop method takes SwiftKey's VoiceStopTrigger enum. BUTTON, as if the microphone was tapped:
     * the microphone animation stops at once for it, but finishes its pulse (about a second) for others.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void findStop(Class<?> type) throws NoSuchMethodException {
        for (Method method : type.getMethods()) {
            Class<?>[] parameters = method.getParameterTypes();
            if (method.getReturnType() != void.class || parameters.length != 1 || !parameters[0].isEnum()) continue;
            for (Object constant : parameters[0].getEnumConstants()) {
                if ("BUTTON".equals(((Enum) constant).name())) {
                    stopMethod = method;
                    stopTrigger = constant;
                    return;
                }
            }
        }
        throw new NoSuchMethodException("voice typing stop method");
    }

}
