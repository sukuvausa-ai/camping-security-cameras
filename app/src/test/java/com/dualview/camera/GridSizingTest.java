package com.dualview.camera;

import org.junit.Test;
import static org.junit.Assert.*;

public class GridSizingTest {
    @Test public void threeVisibleRowsAndFiveColumnsLeaveOverflowScrollable() {
        GridSizing.Plan p = GridSizing.calculate(25, 1000, 600, 100, 72, 8, 3, 5);
        assertEquals(5, p.columns); assertEquals(3, p.rows); assertEquals(5, p.totalRows);
        assertEquals(192, p.tileWidth); assertEquals(192, p.tileHeight); assertTrue(p.totalRows > p.rows);
    }
    @Test public void columnsCannotExceedSelectedFeeds() {
        GridSizing.Plan p = GridSizing.calculate(2, 1000, 600, 100, 72, 8, 99, 99);
        assertEquals(2, p.maxColumns); assertEquals(2, p.columns); assertEquals(1, p.rows); assertEquals(1, p.maxRows);
    }
    @Test public void screenBoundsLimitBothSliders() {
        GridSizing.Plan p = GridSizing.calculate(20, 300, 200, 100, 72, 8, 5, 5);
        assertEquals(2, p.maxColumns); assertEquals(2, p.maxRows); assertEquals(2, p.rows); assertEquals(2, p.columns);
        assertTrue(p.tileWidth >= 100); assertTrue(p.tileHeight >= 72);
    }
    @Test public void emptyAndUnmeasuredScreenAlwaysHavePositiveDimensions() {
        GridSizing.Plan p = GridSizing.calculate(0, 0, 0, 100, 72, 8, 0, 0);
        assertEquals(1, p.maxColumns); assertEquals(1, p.maxRows); assertTrue(p.tileWidth > 0); assertTrue(p.tileHeight > 0);
    }
    @Test public void automaticGridFitsFourFeedsInTwoByTwo() {
        GridSizing.Plan p = GridSizing.calculate(4, 800, 600, 100, 72, 8, 0, 0);
        assertEquals(2, p.columns); assertEquals(2, p.rows); assertEquals(2, p.totalRows);
    }
    @Test public void columnChangeRecalculatesTheMaximumVisibleRows() {
        GridSizing.Plan before = GridSizing.calculate(12, 1000, 600, 100, 72, 8, 5, 1);
        GridSizing.Plan after = GridSizing.calculate(12, 1000, 600, 100, 72, 8, 5, 5);
        assertEquals(5, before.rows); assertEquals(3, after.maxRows); assertEquals(3, after.rows);
    }
}
