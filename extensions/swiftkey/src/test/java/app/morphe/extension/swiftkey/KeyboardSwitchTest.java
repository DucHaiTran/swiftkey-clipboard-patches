package app.morphe.extension.swiftkey;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class KeyboardSwitchTest {
    private static final String GBOARD = KeyboardSwitch.DEFAULT_TARGET;
    private static final String MORPHE_GBOARD = "app.morphe.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME";
    private static final String SAMSUNG = "com.samsung.android.honeyboard/.service.HoneyBoardService";

    private static List<String[]> on(String... ids) {
        String[][] out = new String[ids.length][];
        for (int i = 0; i < ids.length; i++) out[i] = new String[] {ids[i], ids[i]};
        return Arrays.asList(out);
    }

    @Test public void choosesTheWantedKeyboardWhenItIsOn() {
        assertEquals(SAMSUNG, KeyboardSwitch.resolveTarget(SAMSUNG, on(GBOARD, SAMSUNG)));
        assertEquals(GBOARD, KeyboardSwitch.resolveTarget(GBOARD, on(SAMSUNG, GBOARD)));
    }

    @Test public void fallsBackToGboardSamsungThenTheFirstKeyboard() {
        assertEquals(MORPHE_GBOARD, KeyboardSwitch.resolveTarget(GBOARD, on(SAMSUNG, MORPHE_GBOARD)));
        assertEquals(SAMSUNG, KeyboardSwitch.resolveTarget("gone/.Ime", on(SAMSUNG)));
        assertNull(KeyboardSwitch.resolveTarget(GBOARD, Collections.emptyList()));
    }
}
