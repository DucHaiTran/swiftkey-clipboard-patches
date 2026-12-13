package app.morphe.extension.swiftkey;

import org.junit.Test;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import static org.junit.Assert.*;

public class ToolbarSelectionTest {
    private LinkedHashMap<Integer, String> available() {
        LinkedHashMap<Integer, String> result = new LinkedHashMap<>();
        result.put(4, "GIF"); result.put(2, "Clipboard"); result.put(0, "Settings"); result.put(16, "More");
        return result;
    }
    @Test public void respectsOrderAndRemovesDuplicates() {
        assertEquals(Arrays.asList("Clipboard", "GIF", "More"),
            ToolbarSelection.choose(available(), Arrays.asList(2, 2, 4), 7));
    }
    @Test public void keepsOnlySelectedItemsWithoutEmptySlots() {
        assertEquals(Arrays.asList("Clipboard", "More"), ToolbarSelection.choose(available(), List.of(2), 7));
    }
    @Test public void preservesMoreAndLimitsToAvailableWidth() {
        assertEquals(Arrays.asList("Clipboard", "GIF", "More"),
            ToolbarSelection.choose(available(), Arrays.asList(2, 4, 0, 16), 3));
    }
    @Test public void unavailableSelectionFallsBackToSettings() {
        assertEquals(Arrays.asList("Settings", "More"), ToolbarSelection.choose(available(), List.of(999), 7));
    }
    @Test public void unavailableSettingsFallsBackToExistingFeature() {
        LinkedHashMap<Integer, String> items = available(); items.remove(0);
        assertEquals(Arrays.asList("GIF", "More"), ToolbarSelection.choose(items, List.of(), 1));
    }
    @Test public void savedPanelOrderPlacesAddedShortcuts() {
        assertEquals(Arrays.asList(1, 0, 2, 3), ToolbarSelection.sortedPositions(
            Arrays.asList(0, 901, 2, 7), Arrays.asList(901, 0, 902)));
        assertEquals(Arrays.asList(0, 1), ToolbarSelection.sortedPositions(Arrays.asList(5, 6), List.of()));
    }
    @Test public void rightPinnedShortcutIsIncluded() {
        assertEquals(Arrays.asList(1, 2, 7), ToolbarSelection.withPinnedEnd(Arrays.asList(1, 2), 7));
        assertEquals(Arrays.asList(1, 2), ToolbarSelection.withPinnedEnd(Arrays.asList(1, 2), 2));
        assertEquals(Arrays.asList(1, 2), ToolbarSelection.withPinnedEnd(Arrays.asList(1, 2), 16));
        assertEquals(Arrays.asList(1, 2), ToolbarSelection.withPinnedEnd(Arrays.asList(1, 2), -1));
    }
    @Test public void pinnedShortcutComesFirst() {
        assertEquals(Arrays.asList(3, 1, 2), ToolbarSelection.withPinned(Arrays.asList(1, 3, 2), 3));
        assertEquals(Arrays.asList(4, 1), ToolbarSelection.withPinned(Arrays.asList(1), 4));
        assertEquals(Arrays.asList(1, 2), ToolbarSelection.withPinned(Arrays.asList(1, 2), -1));
    }
    @Test public void draggingKeepsTheNumberOfShortcuts() {
        List<Integer> chosen = Arrays.asList(1, 2, 3);
        assertEquals(Arrays.asList(2, 1, 3), ToolbarSelection.afterDrag(chosen, Arrays.asList(2, 1, 3, 4, 5), 6));
        assertEquals(Arrays.asList(1, 5, 2), ToolbarSelection.afterDrag(chosen, Arrays.asList(1, 5, 2, 3, 4), 6));
    }
    @Test public void draggingKeepsChosenItemsThatAreNotShown() {
        assertEquals(Arrays.asList(3, 9, 1), ToolbarSelection.afterDrag(Arrays.asList(1, 9, 3), Arrays.asList(3, 1, 4), 6));
        assertEquals(Arrays.asList(2, 1, 3), ToolbarSelection.afterDrag(Arrays.asList(1, 2, 3), Arrays.asList(2, 1, 3, 4), 2));
    }
    @Test public void parsesDamagedPreferencesWithoutDuplicatesOrMore() {
        assertEquals(Arrays.asList(2, 4), ToolbarSelection.parse("2,garbage,4,2,16,-3,"));
        assertEquals("2,4", ToolbarSelection.encode(Arrays.asList(2, 4, 2, 16, -1)));
    }
}
