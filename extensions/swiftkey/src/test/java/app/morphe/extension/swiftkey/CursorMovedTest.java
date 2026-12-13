package app.morphe.extension.swiftkey;

import org.junit.Test;
import static org.junit.Assert.*;

public class CursorMovedTest {
    @org.junit.Test public void repeatedWordsAfterALineBreak() {
        org.junit.Assert.assertEquals(15, VoiceTypingHooks.repeatedTail("Xin mic bị tắt\nMic bị tắt ", "mic bị tắt"));
        org.junit.Assert.assertEquals(15, VoiceTypingHooks.repeatedTail("Xin mic bị tắt\nMic bị tắt", "Mic bị tắt"));
        org.junit.Assert.assertEquals(-1, VoiceTypingHooks.repeatedTail("Xin mic bị tắt\n", "mic bị tắt"));
        org.junit.Assert.assertEquals(-1, VoiceTypingHooks.repeatedTail("Xin chào\nMic bị tắt ", "mic bị tắt"));
        org.junit.Assert.assertEquals(-1, VoiceTypingHooks.repeatedTail("Mic bị tắt", "mic bị tắt"));
    }

    private static boolean moved(boolean wasComposing, int oldStart, int oldEnd, int start, int end, int cs, int ce) {
        return VoiceTypingHooks.cursorMovedByUser(wasComposing, oldStart, oldEnd, start, end, cs, ce);
    }

    @Test public void voiceTypingKeepsTheCursorAtItsWords() {
        assertFalse(moved(false, 10, 10, 18, 18, 10, 18));
        assertFalse(moved(true, 18, 18, 22, 22, 10, 22));
        assertFalse(moved(true, 22, 22, 23, 23, -1, -1));
        assertFalse(moved(true, 22, 22, 15, 15, -1, -1));
        assertFalse(moved(false, 23, 23, 23, 23, -1, -1));
        assertFalse(moved(false, 23, 23, 0, 0, -1, -1));
    }

    @Test public void aTouchOnTheTextMovesIt() {
        assertTrue(moved(true, 22, 22, 5, 5, 10, 22));
        assertTrue(moved(true, 22, 22, 12, 12, 10, 22));
        assertTrue(moved(false, 23, 23, 5, 5, -1, -1));
        assertTrue(moved(false, 23, 23, 3, 8, -1, -1));
    }
}
