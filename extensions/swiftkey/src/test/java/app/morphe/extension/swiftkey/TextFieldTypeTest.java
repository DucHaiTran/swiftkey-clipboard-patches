package app.morphe.extension.swiftkey;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TextFieldTypeTest {
    @Test public void textBoxWithoutClassBecomesText() {
        // Shopee search: TYPE_NULL with multi-line and conversion flags, search action.
        assertEquals(0x220001, TextFieldType.fixedType(0x220000, 0x3));
        assertEquals(0x1, TextFieldType.fixedType(0x0, 0x3));
    }

    @Test public void rawKeyFieldsAndTextFieldsStay() {
        assertEquals(0x0, TextFieldType.fixedType(0x0, 0x0));
        assertEquals(0x0, TextFieldType.fixedType(0x0, 0x1));
        assertEquals(0x2c0a1, TextFieldType.fixedType(0x2c0a1, 0x12000001));
        assertEquals(0x3, TextFieldType.fixedType(0x3, 0x0));
    }
}
