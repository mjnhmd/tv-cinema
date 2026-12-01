package com.fongmi.android.tv.ui.activity;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class LibrarySearchFocusTest {

    @Test
    public void toolbarDownPrefersContainedThenVisibleInsteadOfJumpingToTop() {
        assertEquals(15, LibrarySearchActivity.chooseToolbarDownPosition(15, 10, 10, 1));
        assertEquals(10, LibrarySearchActivity.chooseToolbarDownPosition(-1, 10, 10, 1));
        assertEquals(10, LibrarySearchActivity.chooseToolbarDownPosition(-1, -1, 10, 1));
        assertEquals(1, LibrarySearchActivity.chooseToolbarDownPosition(-1, -1, 0, 1));
        assertEquals(1, LibrarySearchActivity.chooseToolbarDownPosition(-1, -1, -1, 1));
    }

    @Test
    public void verticalFocusPreservesColumnAcrossVariableSpanRows() {
        // Row 3 (group 3, cols 0..4) followed by Row 4 (group 4, cols 0..4)
        int[] groups = {3, 3, 3, 3, 3, 4, 4, 4, 4, 4};
        int[] starts = {0, 1, 2, 3, 4, 0, 1, 2, 3, 4};
        int[] ends = {1, 2, 3, 4, 5, 1, 2, 3, 4, 5};
        boolean[] focusable = {false, true, true, true, true, true, true, true, true, true};

        assertEquals(5, LibrarySearchActivity.chooseVerticalFocusIndex(3, 0, 1, true, groups, starts, ends, focusable));
        assertEquals(8, LibrarySearchActivity.chooseVerticalFocusIndex(3, 3, 4, true, groups, starts, ends, focusable));
    }

    @Test
    public void verticalFocusSkipsUnfocusableHeaderAndClampsToShortRow() {
        // Group 4 (cols 0..4), Group 5 (unfocusable full-span header), Group 6 (only cols 0..1)
        int[] groups = {4, 5, 6, 6};
        int[] starts = {4, 0, 0, 1};
        int[] ends = {5, 5, 1, 2};
        boolean[] focusable = {false, false, true, true};

        assertEquals(3, LibrarySearchActivity.chooseVerticalFocusIndex(4, 4, 5, true, groups, starts, ends, focusable));
    }

    @Test
    public void verticalFocusMovesUpFromFullSpanFolderToClosestRow() {
        int[] groups = {1, 1, 1, 2};
        int[] starts = {0, 1, 2, 0};
        int[] ends = {1, 2, 3, 5};
        boolean[] focusable = {true, true, true, false};

        assertEquals(0, LibrarySearchActivity.chooseVerticalFocusIndex(2, 0, 5, false, groups, starts, ends, focusable));
    }
}
