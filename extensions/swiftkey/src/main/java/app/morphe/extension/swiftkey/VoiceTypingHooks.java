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

/**
 * Gboard-style voice typing for SwiftKey.
 *
 * Stop after send: when a messaging app empties its text field (as WhatsApp and Telegram do after the
 * send button), voice typing stops and the words still being recognised are dropped, so the sent
 * message does not come back. Apps empty the field either in place (a selection update to 0,0) or by
 * replacing the text, which restarts the input; both are handled. Translator: a microphone in
 * SwiftKey's translator box ({@link TranslatorVoiceInput}). Any key stops listening, and the spoken words for
 * punctuation become marks ({@link SpokenPunctuation}). The patch calls the public hooks on the
 * main thread.
 */
public final class VoiceTypingHooks {
    private static final String TAG = "MorpheVoice";
    static final String PREFS = "morphe_voice_typing";
    static final String KEY_STOP_AFTER_SEND = "stop_after_send";
    static final String KEY_SPOKEN_PUNCTUATION = "spoken_punctuation";
    static final String KEY_PUNCTUATION_DELAY = "punctuation_delay_ms";
    static final String KEY_TOOLBAR = "toolbar_while_listening";
    static final int MIN_DELAY = 500, DEFAULT_DELAY = 1500, MAX_DELAY = 3000;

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

    static boolean spokenPunctuation() {
        return enabled(KEY_SPOKEN_PUNCTUATION, true);
    }

    /** How long nothing may be said after "chấm" or "phẩy" before it becomes a mark. */
    static int punctuationDelay(Context context) {
        int delay = prefs(context).getInt(KEY_PUNCTUATION_DELAY, DEFAULT_DELAY);
        return Math.max(MIN_DELAY, Math.min(MAX_DELAY, delay));
    }

    /** SwiftKey gives its speech recogniser this listener (w50.o). */
    public static RecognitionListener recognitionListener(RecognitionListener listener) {
        if (gate != null) gate.close();
        gate = null;
        if (!spokenPunctuation()) return listener;
        gate = new PunctuationGate(listener, punctuationDelay(appContext));
        return gate;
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
            if (!SpokenPunctuation.startsWithMark(text) || text.length() < 2) return null;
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
