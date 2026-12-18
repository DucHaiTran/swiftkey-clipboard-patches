package app.morphe.extension.swiftkey;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TextFieldTypeTest {
    @Test public void textBoxWithoutClassBecomesText() {
        // Shopee search: TYPE_NULL with multi-line and conversion flags, search action.
        assertEquals(0x220001, TextFieldType.fixedType(0x220000, 0x3));
        assertEquals(0x1, TextFieldType.fixedType(0x0, 0x3));
    }

    @Test public void multiLineAloneDoesNotCapitalise() {
        // Termix terminal: text, auto-correct, multi-line, no CAP flag.
        assertEquals(1, TextFieldType.capsMode(4, 0x28001));
        assertEquals(1, TextFieldType.capsMode(4, 0xa0001));
    }

    @Test public void askedForCapitalsStay() {
        assertEquals(4, TextFieldType.capsMode(4, 0x24001)); // CAP_SENTENCES, multi-line
        assertEquals(4, TextFieldType.capsMode(4, 0x20051)); // long message
        assertEquals(4, TextFieldType.capsMode(4, 0x22c0a1)); // web edit text with CAP_SENTENCES (Orca chat)
        assertEquals(1, TextFieldType.capsMode(4, 0x2a00a1)); // web edit text, capitals off (xterm.js)
        assertEquals(3, TextFieldType.capsMode(3, 0x2001));  // CAP_WORDS
        assertEquals(2, TextFieldType.capsMode(2, 0x1001));  // CAP_CHARACTERS
        assertEquals(1, TextFieldType.capsMode(1, 0x1));
    }

    @Test public void rawKeyFieldsAndTextFieldsStay() {
        assertEquals(0x0, TextFieldType.fixedType(0x0, 0x0));
        assertEquals(0x0, TextFieldType.fixedType(0x0, 0x1));
        assertEquals(0x2c0a1, TextFieldType.fixedType(0x2c0a1, 0x12000001));
        assertEquals(0x3, TextFieldType.fixedType(0x3, 0x0));
    }
}
