package app.morphe.extension.swiftkey;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.widget.EditText;
import android.widget.Toast;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Locale;

/**
 * A microphone in SwiftKey's translator text box, like Gboard's: spoken words appear in the box
 * ("Type to translate"), and SwiftKey translates them into the app as it does for typed text.
 * The box's hidden end button (its search arrow elsewhere) becomes the microphone. SwiftKey disables
 * that button while the box is empty, and a disabled button ignores taps, so it is enabled again
 * after each of SwiftKey's changes.
 */
final class TranslatorVoiceInput implements RecognitionListener {
    private static final String TAG = "MorpheVoice";
    private static TranslatorVoiceInput active;
    /** The translator box on screen. */
    private static TranslatorVoiceInput current;

    private final View button;
    private final EditText field;
    private final Context context;
    private SpeechRecognizer recognizer;
    /** Fallback when SwiftKey's own animation is missing. */
    private ObjectAnimator pulse;
    /** SwiftKey's voice bar microphone (circle with moving bars), laid over the button by the patch. */
    private View animation;
    private boolean speaking;
    private CharSequence savedHint;
    /** What the box held when the microphone started, then every finished sentence as it was heard. */
    private String typed = "";
    private String spoken = "";
    /** Finished sentences and the current words. */
    private String heard = "";
    private final VoiceMarks marks = new VoiceMarks(null, true);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable paused = this::paused;
    private boolean listening;
    private boolean heardSomething;
    /** The microphone was used since the box was last emptied. */
    private boolean usedMic;

    private TranslatorVoiceInput(View button, EditText field) {
        this.button = button;
        this.field = field;
        this.context = field.getContext();
    }

    /** The translator box was built: turn its spare end button into a microphone. */
    static void install(View button, EditText field) {
        TranslatorVoiceInput input = new TranslatorVoiceInput(button, field);
        current = input;
        input.findAnimation();
        try {
            // The toolbar's own microphone, at the toolbar's icon size (the arrow it replaces is 15dp).
            String resources = field.getResources().getResourcePackageName(field.getId());
            int icon = field.getResources().getIdentifier("ic_voice_typing", "drawable", resources);
            if (icon == 0) icon = field.getResources().getIdentifier("ic_microphone", "drawable", resources);
            if (icon != 0) {
                Drawable drawable = field.getContext().getDrawable(icon);
                button.getClass().getMethod("setIcon", Drawable.class).invoke(button, drawable);
            }
            int size = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 24,
                field.getResources().getDisplayMetrics()));
            button.setPadding(0, 0, 0, 0);
            setIconSize(button, size);
            // Keep the icon inside a smaller button (short keyboards).
            button.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                int room = Math.round(Math.min(right - left, bottom - top) * 0.8f);
                if (room > 0) setIconSize(button, Math.min(size, room));
            });
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Could not set the microphone icon", error);
        }
        button.setContentDescription(Texts.tr(input.context, "Voice input", "Nhập bằng giọng nói"));
        button.setVisibility(View.VISIBLE);
        button.setEnabled(true);
        button.setOnClickListener(view -> {
            Log.i(TAG, "translator microphone tapped");
            input.toggle();
        });
        // Touching the box, as to move the cursor, stops listening like a key does.
        field.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN && input.listening) {
                stopListening("translator box tapped");
            }
            return false;
        });
        // Added after SwiftKey's own watcher, so this runs after it disables the button.
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                button.setEnabled(true);
            }
        });
        field.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {
                current = input;
                button.setVisibility(View.VISIBLE);
                button.setEnabled(true);
            }

            @Override public void onViewDetachedFromWindow(View view) {
                input.stop();
                if (current == input) current = null;
            }
        });
        Log.i(TAG, "translator microphone installed");
    }

    private static final java.util.WeakHashMap<View, Integer> iconSizes = new java.util.WeakHashMap<>();

    private static void setIconSize(View button, int size) {
        Integer old = iconSizes.get(button);
        if (old != null && old == size) return;
        try {
            button.getClass().getMethod("setIconSize", int.class).invoke(button, size);
            iconSizes.put(button, size);
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Could not size the microphone icon", error);
        }
    }

    /** The translator box is on screen and its microphone was used for the text in it. */
    static boolean inUse() {
        TranslatorVoiceInput box = current;
        return box != null && box.usedMic && box.field.isAttachedToWindow();
    }

    /** The translator box holds text. */
    static boolean hasText() {
        TranslatorVoiceInput box = current;
        return box != null && box.field.getText() != null && box.field.getText().length() > 0;
    }

    /**
     * The app emptied its text field (the translation was sent): stop listening and empty the box, so the
     * next spoken message is not added to the one already sent.
     */
    static void appFieldEmptied() {
        TranslatorVoiceInput box = current;
        if (box == null || !box.usedMic) return;
        boolean wasListening = box.listening;
        box.stop();
        box.usedMic = false;
        box.typed = "";
        box.spoken = "";
        box.heard = "";
        box.marks.clear();
        if (box.field.getText() != null && box.field.getText().length() > 0) box.field.setText("");
        Log.i(TAG, "translation sent, translator box emptied, microphone was listening " + wasListening);
    }

    private void toggle() {
        if (listening) stop(); else start();
    }

    private void start() {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(context, Texts.tr(context, "Allow the microphone: use SwiftKey voice typing once.",
                "Hãy cho phép micro: dùng nhập giọng nói của SwiftKey một lần."), Toast.LENGTH_LONG).show();
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Toast.makeText(context, Texts.tr(context, "No speech recognition service on this phone.",
                "Điện thoại không có dịch vụ nhận giọng nói."), Toast.LENGTH_LONG).show();
            return;
        }
        if (active != null && active != this) active.stop();
        active = this;
        String current = field.getText() == null ? "" : field.getText().toString().trim();
        typed = current.isEmpty() ? "" : current + " ";
        spoken = "";
        heard = "";
        marks.clear();
        marks.settings(VoiceTypingHooks.activeRules(), VoiceTypingHooks.autoCapitalize());
        marks.before(typed);
        listening = true;
        usedMic = true;
        heardSomething = false;
        VoiceTypingHooks.translatorMicStarted();
        savedHint = field.getHint();
        field.setHint(Texts.tr(context, "Speak now", "Bắt đầu nói"));
        if (!showAnimation()) {
            pulse = ObjectAnimator.ofFloat(button, "alpha", 1f, 0.35f);
            pulse.setDuration(600);
            pulse.setRepeatMode(ValueAnimator.REVERSE);
            pulse.setRepeatCount(ValueAnimator.INFINITE);
            pulse.start();
        }
        listen();
    }

    private void findAnimation() {
        int id = field.getResources().getIdentifier("morphe_translator_mic", "id",
            field.getResources().getResourcePackageName(field.getId()));
        if (id != 0 && button.getParent() instanceof View) animation = ((View) button.getParent()).findViewById(id);
        if (animation == null) Log.w(TAG, "No microphone animation in the translator box");
    }

    private boolean showAnimation() {
        if (animation == null) return false;
        try {
            int[] colors = VoiceTypingHooks.microphoneColors();
            if (colors == null) colors = new int[] {0xFF8AB4F8, 0xFF3C4043};
            animation.getClass().getMethod("setMicColor", int.class).invoke(animation, colors[0]);
            animation.getClass().getMethod("setPulseColor", int.class).invoke(animation, colors[1]);
            speaking = false;
            animation.getClass().getMethod("setState", stateType()).invoke(animation, listeningState());
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Could not play the microphone animation", error);
            return false;
        }
        // Transparent, not hidden: the box animates its children's visibility, which would look slow.
        button.setAlpha(0f);
        animation.setAlpha(1f);
        return true;
    }

    private void hideAnimation() {
        if (animation == null) return;
        animation.setAlpha(0f);
        try {
            animation.getClass().getMethod("setState", stateType()).invoke(animation, (Object) null);
            // Play frame 0 only, as SwiftKey does when its microphone is tapped off.
            animation.getClass().getMethod("f", int.class, int.class, int.class).invoke(animation, 0, 0, 0);
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Could not stop the microphone animation", error);
        }
    }

    private Class<?> stateType() throws NoSuchMethodException {
        return animation.getClass().getMethod("getState").getReturnType();
    }

    /** SwiftKey's "listening" state (w50.o0); the animation only asks it whether someone is speaking. */
    private Object listeningState() throws ClassNotFoundException {
        ClassLoader loader = animation.getClass().getClassLoader();
        Class<?> type = Class.forName("w50.o0", false, loader);
        return Proxy.newProxyInstance(loader, new Class<?>[] {type}, (proxy, method, arguments) -> {
            switch (method.getName()) {
                case "a": return speaking;
                case "equals": return proxy == arguments[0];
                case "hashCode": return System.identityHashCode(proxy);
                case "toString": return "TranslatorListening";
                default: return null;
            }
        });
    }

    /** Stops listening at once and keeps the words in the box. */
    static void stopListening(String reason) {
        TranslatorVoiceInput input = active;
        if (input == null || !input.listening) return;
        Log.i(TAG, reason + ", stopping the translator microphone");
        input.stop();
    }

    private void listen() {
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context);
            recognizer.setRecognitionListener(this);
        }
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.getPackageName());
        String language = VoiceTypingHooks.translatorSourceLanguage();
        if (language == null) language = Locale.getDefault().toLanguageTag();
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, language);
        Log.i(TAG, "translator microphone listening in " + language);
        recognizer.startListening(intent);
    }

    void stop() {
        if (!listening && recognizer == null) return;
        listening = false;
        handler.removeCallbacks(paused);
        if (active == this) active = null;
        if (pulse != null) pulse.cancel();
        hideAnimation();
        button.setAlpha(1f);
        field.setHint(savedHint);
        if (recognizer != null) {
            recognizer.cancel();
            recognizer.destroy();
            recognizer = null;
        }
        Log.i(TAG, "translator microphone stopped");
    }

    private void show(Bundle results, boolean finished) {
        ArrayList<String> texts = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (texts == null || texts.isEmpty() || texts.get(0).trim().isEmpty()) return;
        heard = spoken + texts.get(0).trim();
        if (finished) spoken = heard + " ";
        heardSomething = true;
        {
            boolean restart = marks.update(heard);
            if (restart || !marks.waiting()) handler.removeCallbacks(paused);
            if (restart) handler.postDelayed(paused, VoiceTypingHooks.punctuationDelay(context));
        }
        write();
    }

    /** Nothing more was said after a word for punctuation. */
    private void paused() {
        if (!listening) return;
        marks.confirm();
        write();
    }

    /** SwiftKey translates whatever the box holds whenever it changes. */
    private void write() {
        VoicePunctuationTransformer.Result result = marks.result(heard);
        // "Xóa từ" said first removes words the box held before the microphone started.
        String base = typed;
        for (int index = 0; index < result.committedDeletes.size(); index++) {
            String shorter = VoicePunctuationTransformer.dropLastWord(base);
            if (shorter == null) break;
            base = shorter;
        }
        String words = VoiceMarks.trimEnd(result.text);
        if (!base.equals(typed) && !base.isEmpty() && !words.isEmpty() && !base.endsWith("\n")) base += " ";
        String text = join(base, words);
        VoiceTypingHooks.debug("translator heard=" + VoiceTypingHooks.quote(heard) + " out=" + VoiceTypingHooks.quote(text));
        if (field.getText() != null && text.contentEquals(field.getText())) return;
        field.setText(text);
        field.setSelection(field.getText().length());
    }

    /** The text so far and the next words; a mark goes directly after the previous word. */
    static String join(String before, String words) {
        if (!VoiceMarks.startsWithMark(words)) return before + words;
        int end = before.length();
        while (end > 0 && before.charAt(end - 1) == ' ') end--;
        return before.substring(0, end) + words;
    }

    @Override public void onPartialResults(Bundle partialResults) {
        if (listening) show(partialResults, false);
    }

    @Override public void onResults(Bundle results) {
        if (!listening) return;
        show(results, true);
        // Keep listening for the next sentence, as Gboard does, until the microphone is tapped.
        heardSomething = false;
        listen();
    }

    @Override public void onError(int error) {
        Log.i(TAG, "translator microphone error " + error);
        if (!listening) return;
        boolean silence = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT;
        if (silence && heardSomething) {
            heardSomething = false;
            listen();
        } else {
            stop();
        }
    }

    @Override public void onReadyForSpeech(Bundle params) {}
    @Override public void onBeginningOfSpeech() { speaking = true; }
    @Override public void onRmsChanged(float rmsdB) {}
    @Override public void onBufferReceived(byte[] buffer) {}
    @Override public void onEndOfSpeech() { speaking = false; }
    @Override public void onEvent(int eventType, Bundle params) {}
}
