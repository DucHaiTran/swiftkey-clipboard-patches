package app.morphe.extension.swiftkey;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SpokenPunctuationTest {
    /** Hears the texts in turn; "|" at the end of one is a long enough pause. */
    private static void check(String expected, String... heard) {
        PauseMarks marks = new PauseMarks();
        String text = "";
        for (String part : heard) {
            boolean pause = part.endsWith("|");
            text = pause ? part.substring(0, part.length() - 1) : part;
            marks.update(text);
            if (pause) marks.confirm();
        }
        assertEquals(expected, marks.write(text));
    }

    @Test public void marksNeedAPause() {
        check("xong rồi.", "xong rồi chấm|");
        check("chào bạn,", "chào bạn phẩy|");
        check("xong rồi chấm", "xong rồi chấm");
        check("xong rồi chấm mai gặp", "xong rồi chấm", "xong rồi chấm mai gặp");
        check(".", "chấm|");
        check(",", "Phẩy|");
        check("chào bạn, mai gặp.", "chào bạn phẩy|", "chào bạn phẩy mai", "chào bạn phẩy mai gặp chấm|");
        check("xong. Đi", "xong chấm|", "xong chấm đi");
        check(", rồi đi", "phẩy|", "phẩy rồi đi");
    }

    @Test public void otherWordsStayWordsWithOrWithoutAPause() {
        check("nhớ chấm công nhé", "nhớ chấm", "nhớ chấm công nhé|");
        check("chấm điểm chưa.", "chấm", "chấm điểm chưa chấm|");
        check("xin  chào", "xin  chào|");
    }

    @Test public void marksKeepTheirPlaceWhenEarlierWordsChange() {
        check("xong rồi nhé. Mai chấm", "song chấm|", "xong rồi nhé chấm mai chấm");
    }

    @Test public void twoWordMarks() {
        check("khỏe không?", "khỏe không chấm", "khỏe không chấm hỏi|");
        check("tôi khỏe!", "tôi khỏe chấm than|");
        check("một; hai", "một chấm phẩy|", "một chấm phẩy hai");
        check("xong. Hỏi ai", "xong chấm|", "xong chấm hỏi ai");
        check("xong chấm hỏi ai", "xong chấm", "xong chấm hỏi", "xong chấm hỏi ai");
    }

    @Test public void dauNeedsNoPause() {
        check("được, đi.", "được dấu phẩy đi dấu chấm");
        check("gồm: một; hai", "gồm dấu hai chấm một dấu chấm phẩy hai");
        check("khỏe? Có", "khỏe dấu chấm hỏi có");
        check("dấu vân tay", "dấu vân tay");
        PauseMarks marks = new PauseMarks();
        for (String text : new String[] {"xong dấu chấm", "gồm dấu hai chấm", "một dấu chấm phẩy"}) {
            assertFalse(text, marks.update(text));
            assertFalse(text, marks.waiting());
        }
    }

    @Test public void joinsNumbersAndAddresses() {
        check("giá 3,5 triệu", "giá 3 phẩy 5 triệu");
        check("vào google.com xem", "vào google chấm com xem");
    }

    @Test public void doesNotDoubleTheRecognisersOwnMarks() {
        check("xong, đi", "xong, phẩy|", "xong, phẩy đi");
        check("xong. Đi", "xong chấm.|", "xong chấm. đi");
    }

    @Test public void theWaitStartsAgainOnlyWhenTheWordsChange() {
        PauseMarks marks = new PauseMarks();
        assertTrue(marks.update("xong chấm"));
        assertFalse(marks.update("Xong chấm."));
        assertTrue(marks.waiting());
        assertFalse(marks.update("xong chấm đi"));
        assertFalse(marks.waiting());
        assertTrue(marks.update("xong chấm đi phẩy"));
    }

    @Test public void acceptsDecomposedAccents() {
        check("xong.", "xong " + java.text.Normalizer.normalize("chấm", java.text.Normalizer.Form.NFD) + "|");
    }

    @Test public void handlesNothing() {
        assertNull(SpokenPunctuation.apply(null, Collections.emptySet()));
        check("", "|");
    }

    @Test public void theVoiceBarGoesBelowTheToolbar() {
        List<Integer> all = Arrays.asList(1, 2, 3, 4, 5);
        assertEquals(Arrays.asList(1, 3, 4, 2, 5), KeyboardRows.arrange(all, Arrays.asList(2, 4, 5), 4, 2));
        assertSame(all, KeyboardRows.arrange(all, Arrays.asList(2, 5), 4, 2));
        assertEquals(Arrays.asList(4, 2, 5), KeyboardRows.arrange(Arrays.asList(4, 5), all, 4, 2));
        assertEquals(Arrays.asList(1, 3), KeyboardRows.arrange(Arrays.asList(1, 2, 3), all, 4, 2));
    }
}
