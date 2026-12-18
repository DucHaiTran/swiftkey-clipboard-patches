package app.morphe.extension.swiftkey;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.Test;

public class KeyHintsTest {
    @Test public void singleSymbolGetsASecond() {
        assertEquals(Arrays.asList("1", "`"), KeyHints.popups("q", false, Arrays.asList("1"), false, false));
        assertEquals(Arrays.asList("&", "%"), KeyHints.popups("d", false, Arrays.asList("&"), false, false));
        assertEquals(Arrays.asList("0", "}"), KeyHints.popups("p", false, Arrays.asList("0"), true, false));
        assertEquals(Arrays.asList("/", "\\"), KeyHints.popups("m", false, Arrays.asList("/"), false, false));
        assertEquals(Arrays.asList("@", "`"), KeyHints.popups("a", false, Arrays.asList("@"), false, false));
    }

    @Test public void cvbnKeepOne() {
        for (String[] key : new String[][] {{"c", "\""}, {"v", "'"}, {"b", ":"}, {"n", ";"}}) {
            assertEquals(Arrays.asList(key[1]), KeyHints.popups(key[0], false, Arrays.asList(key[1]), false, false));
        }
    }

    @Test public void otherLayoutsStay() {
        assertEquals(Arrays.asList("ß"), KeyHints.popups("s", false, Arrays.asList("ß"), false, false));
        assertEquals(Arrays.asList("$", "£"), KeyHints.popups("x", true, Arrays.asList("$", "£"), false, false));
    }

    @Test public void tonesMoveSecondWhenAsked() {
        List<String> stock = Arrays.asList("\u0300", "-");
        assertEquals(stock, KeyHints.popups("g", false, stock, false, false));
        assertEquals(Arrays.asList("-", "\u0300"), KeyHints.popups("g", false, stock, true, false));
    }

    @Test public void noTonesMatchesEnglish() {
        assertEquals(Arrays.asList("-", "_"), KeyHints.popups("g", false, Arrays.asList("\u0300", "-"), false, true));
        assertEquals(Arrays.asList(")", "]"), KeyHints.popups("l", false, Arrays.asList("\u0323", ")"), true, true));
        assertEquals(KeyHints.popups("h", false, Arrays.asList("+"), false, false),
            KeyHints.popups("h", false, Arrays.asList("\u0309", "+"), false, true));
    }

    @Test public void hintStaysOffWhenSwiftKeyHidesIt() {
        assertEquals(null, KeyHints.hint("q", false, null, Arrays.asList("1", "`"), Arrays.asList("1")));
    }

    @Test public void hintShowsTwo() {
        assertEquals("1%", KeyHints.hint(Arrays.asList("1", "%"), "1"));
        assertEquals("-" + KeyHints.TONE_SPACER + "\u0300", KeyHints.hint(Arrays.asList("-", "\u0300"), "x"));
        assertEquals("+" + KeyHints.TONE_SPACER + "\u0309", KeyHints.hint(Arrays.asList("+", "\u0309"), "x"));
        assertEquals("₫$", KeyHints.hint(Arrays.asList("₫", "$", "£"), "₫"));
    }

    @Test public void currencyFollowsTheLayout() {
        Locale phone = new Locale("vi", "VN");
        assertEquals(new Locale("vi", "VN"), KeyHints.withCountry(new Locale("vi"), phone));
        assertEquals(new Locale("en", "US"), KeyHints.withCountry(new Locale("en"), phone));
        assertEquals(new Locale("en", "GB"), KeyHints.withCountry(new Locale("en"), new Locale("en", "GB")));
    }
}
