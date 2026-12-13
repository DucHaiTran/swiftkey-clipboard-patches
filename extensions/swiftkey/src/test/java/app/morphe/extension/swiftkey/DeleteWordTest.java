package app.morphe.extension.swiftkey;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class DeleteWordTest {
    @Test public void deletesTheWordOrSymbolsBeforeTheCursor() {
        assertEquals(4, ToolbarEditActions.wordDeleteLength("Xin chào"));
        assertEquals(5, ToolbarEditActions.wordDeleteLength("Xin chào "));
        assertEquals(1, ToolbarEditActions.wordDeleteLength("abc."));
        assertEquals(3, ToolbarEditActions.wordDeleteLength("abc..."));
        assertEquals(2, ToolbarEditActions.wordDeleteLength("  "));
        assertEquals(0, ToolbarEditActions.wordDeleteLength(""));
        assertEquals(0, ToolbarEditActions.wordDeleteLength(null));
        String nfd = java.text.Normalizer.normalize("ấm", java.text.Normalizer.Form.NFD);
        assertEquals(nfd.length(), ToolbarEditActions.wordDeleteLength("x " + nfd));
    }
}
