package app.morphe.extension.swiftkey;

import android.content.Context;
import android.content.SharedPreferences;
import android.icu.util.ULocale;
import android.util.Log;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Long-press characters of the letter keys (mc0.h1.d builds each key from the layout file):
 * <ul>
 *   <li>Letter keys of the English and Vietnamese QWERTY layouts that hold one character get a second
 *   one, so { } [ ] \ | ` ~ are all reachable and every key shows two small characters.</li>
 *   <li>Optionally, the Vietnamese tone marks on G H J K L become the second choice, after - + = ( ),
 *   or are left out so the keys match the English layout.</li>
 *   <li>The currency key follows the keyboard's language, not the phone's (đ for Vietnamese, $ for
 *   English).</li>
 * </ul>
 */
public final class KeyHints {
    private static final String TAG = "MorpheKeys";
    static final String PREFS = "morphe_keys";
    static final String KEY_SYMBOLS_FIRST = "symbols_before_tones";
    static final String KEY_NO_TONES = "no_tone_marks";
    /** Written to SwiftKey's own settings to make the keyboard rebuild its keys, see {@link #preferenceKey}. */
    static final String KEY_REBUILD = "morphe_keys_rebuild";
    /** Put between a symbol and a tone mark on the key, so the mark stands alone as it does at the start. */
    static final String TONE_SPACER = "\u2004\u200A";

    /** The single long-press character each letter has in the stock English and Vietnamese layouts. */
    private static final String STOCK = "q1w2e3r4t5y6u7i8o9p0a@s#d&f*g-h+j=k(l)z_c\"v'b:n;m/";
    /** The character added after it. */
    private static final String ADDED = "q`w^e~r|t[y]u<i>o{p}a`s\\d%f?g_h×j÷k[l]z-m\\";
    private static final Map<String, String> stock = pairs(STOCK), added = pairs(ADDED);

    private static final Map<Object, Locale> layoutLocales = new HashMap<>();
    /** Bumped when an option changes; SwiftKey's built keyboards from before are dropped. */
    private static int generation;
    private static final Map<Object, Integer> seenGeneration = new WeakHashMap<>();
    private static Context application;

    private KeyHints() {}

    private static Map<String, String> pairs(String spec) {
        Map<String, String> map = new HashMap<>();
        for (int i = 0; i + 1 < spec.length(); i += 2) map.put(spec.substring(i, i + 1), spec.substring(i + 1, i + 2));
        return map;
    }

    // ---- Currency ----

    /**
     * mb0.d1.b passes the phone's locale (l50.h.c) to the key builder, which puts that country's currency
     * on the currency key. Use the layout's language instead, with the phone's country when it speaks that
     * language, else the language's usual country.
     */
    public static Locale currencyLocale(Locale system, Object layout) {
        try {
            Locale language = layoutLocale(layout);
            if (language == null || language.getLanguage().isEmpty()) return system;
            return withCountry(language, system);
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not pick the currency", error);
            return system;
        }
    }

    static Locale withCountry(Locale language, Locale system) {
        if (!language.getCountry().isEmpty()) return language;
        if (system != null && language.getLanguage().equals(system.getLanguage()) && !system.getCountry().isEmpty()) {
            return new Locale(language.getLanguage(), system.getCountry());
        }
        String country = likelyCountry(language.getLanguage());
        return country.isEmpty() ? language : new Locale(language.getLanguage(), country);
    }

    private static String likelyCountry(String language) {
        switch (language) {
            case "vi": return "VN";
            case "en": return "US";
            default:
                try {
                    return ULocale.addLikelySubtags(new ULocale(language)).getCountry();
                } catch (RuntimeException | NoClassDefFoundError error) {
                    return "";
                }
        }
    }

    /** xj0.a.d() is an Optional of the layout's locale; or(Locale.ROOT) gives ROOT when it has none. */
    private static synchronized Locale layoutLocale(Object layout) {
        if (layout == null) return null;
        if (layoutLocales.containsKey(layout)) return layoutLocales.get(layout);
        Locale locale = null;
        try {
            Object optional = layout.getClass().getMethod("d").invoke(layout);
            if (optional != null) {
                Method or = null;
                for (Method method : optional.getClass().getMethods()) {
                    if (method.getName().equals("g") && method.getParameterTypes().length == 1
                        && method.getParameterTypes()[0] == Object.class) { or = method; break; }
                }
                if (or != null) {
                    Object value = or.invoke(optional, Locale.ROOT);
                    if (value instanceof Locale && !Locale.ROOT.equals(value)) locale = (Locale) value;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Could not read the layout's language", error);
        }
        if (locale == null && layout instanceof Enum && ((Enum<?>) layout).name().contains("VIETNAMESE")) {
            locale = new Locale("vi");
        }
        layoutLocales.put(layout, locale);
        return locale;
    }

    // ---- Long-press characters ----

    private static boolean option(String key) {
        try {
            if (application == null) {
                application = (Context) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            }
            if (application == null) return false;
            SharedPreferences prefs = application.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            return prefs.getBoolean(key, false);
        } catch (ReflectiveOperationException | RuntimeException error) {
            return false;
        }
    }

    // ---- Applying a changed option without restarting the keyboard ----

    /** Called by the settings screen after it changed an option: the keyboard rebuilds its keys. */
    static void rebuild(Context context) {
        synchronized (KeyHints.class) {
            generation++;
        }
        // SwiftKey's settings listener (mb0.f0) rebuilds the keyboard for a known key; see preferenceKey.
        context.getSharedPreferences(context.getPackageName() + "_preferences", Context.MODE_PRIVATE)
            .edit().putLong(KEY_REBUILD, System.currentTimeMillis()).apply();
    }

    /** mb0.f0.onSharedPreferenceChanged: treat our key as one of the keyboard settings it rebuilds for. */
    public static String preferenceKey(String key) {
        return KEY_REBUILD.equals(key) ? "pref_keyboard_show_all_accents" : key;
    }

    /** cb0.m1, before it looks up a built keyboard: forget the ones built before an option changed. */
    public static synchronized void forgetKeyboards(Object cache) {
        try {
            if (!(cache instanceof Map)) return;
            Integer seen = seenGeneration.get(cache);
            if ((seen == null ? 0 : seen) == generation) return;
            ((Map<?, ?>) cache).clear();
            seenGeneration.put(cache, generation);
            Log.i(TAG, "dropped the built keyboards");
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not drop the built keyboards", error);
        }
    }

    // ---- Keys ----

    /** mc0.h1.d, before it returns: the key's layout label, currency flag and built popup and hint. */
    public static List<String> popups(String label, boolean currency, List<?> built) {
        try {
            return popups(label, currency, built, option(KEY_SYMBOLS_FIRST), option(KEY_NO_TONES));
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not change the long-press characters", error);
            return copy(built);
        }
    }

    /**
     * The small characters shown on the key: the first two long-press characters, when changed. SwiftKey
     * leaves the hint out (null) when its "Long-press symbols" setting is off; keep it out then.
     */
    public static String hint(String label, boolean currency, String hint, List<?> popups, List<?> built) {
        if (hint == null) return null;
        try {
            List<String> changed = copy(popups);
            if (!currency && changed.equals(copy(built))) return hint;
            return hint(changed, hint);
        } catch (RuntimeException error) {
            return hint;
        }
    }

    static List<String> popups(String label, boolean currency, List<?> built, boolean symbolsFirst, boolean noTones) {
        List<String> result = copy(built);
        if (label == null || currency) return result;
        if (noTones) {
            List<String> symbols = new ArrayList<>();
            for (String item : result) if (!isMark(item)) symbols.add(item);
            if (!symbols.isEmpty()) result = symbols;
        }
        if (result.size() == 1 && result.get(0).equals(stock.get(label)) && added.containsKey(label)) {
            if (!result.contains(added.get(label))) result.add(added.get(label));
        } else if (symbolsFirst && result.size() >= 2 && isMark(result.get(0)) && !isMark(result.get(1))) {
            String tone = result.remove(0);
            result.add(1, tone);
        }
        return result;
    }

    static String hint(List<String> popups, String fallback) {
        if (popups.isEmpty()) return fallback;
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < Math.min(2, popups.size()); i++) {
            String item = popups.get(i);
            // A tone mark right after a symbol would sit on it; after a space it stands alone, as it does
            // at the start of the stock hint, so it looks the same.
            if (i > 0 && isMark(item)) text.append(TONE_SPACER);
            text.append(item);
        }
        return text.toString();
    }

    static boolean isMark(String text) {
        if (text == null || text.isEmpty()) return false;
        int type = Character.getType(text.codePointAt(0));
        return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK;
    }

    private static List<String> copy(List<?> list) {
        List<String> result = new ArrayList<>();
        if (list != null) for (Object item : list) result.add(String.valueOf(item));
        return result;
    }
}
