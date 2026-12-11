package app.morphe.extension.swiftkey;

import android.content.Context;
import android.os.LocaleList;
import java.util.Locale;

/** Picks the patches' own UI text from the app's language, which follows the system unless set per app. */
final class Texts {
    private Texts() {}

    static boolean vietnamese(Context context) {
        Locale locale;
        try {
            LocaleList locales = context.getResources().getConfiguration().getLocales();
            locale = locales.isEmpty() ? Locale.getDefault() : locales.get(0);
        } catch (RuntimeException error) {
            locale = Locale.getDefault();
        }
        return "vi".equals(locale.getLanguage());
    }

    static String tr(Context context, String english, String vietnamese) {
        return vietnamese(context) ? vietnamese : english;
    }
}
