package com.dualview.camera;

/** Bounds the camera grid to selected feeds and readable cell sizes. Zero means auto. */
final class GridSizing {
    static final class Plan {
        final int columns, rows, totalRows, maxColumns, maxRows, tileWidth, tileHeight;
        Plan(int columns, int rows, int totalRows, int maxColumns, int maxRows, int tileWidth, int tileHeight) {
            this.columns = columns; this.rows = rows; this.totalRows = totalRows; this.maxColumns = maxColumns; this.maxRows = maxRows; this.tileWidth = tileWidth; this.tileHeight = tileHeight;
        }
    }
    static Plan calculate(int cameras, int width, int height, int minWidth, int minHeight, int gap, int requestedRows, int requestedColumns) {
        int count = Math.max(1, cameras); width = Math.max(1, width); height = Math.max(1, height); gap = Math.max(0, gap);
        int maxColumns = Math.min(count, Math.max(1, (width + gap) / (Math.max(1, minWidth) + gap)));
        int columns = Math.max(1, Math.min(maxColumns, requestedColumns > 0 ? requestedColumns : (int) Math.ceil(Math.sqrt(count))));
        int totalRows = 1 + (count - 1) / columns;
        int maxRows = Math.min(totalRows, Math.max(1, (height + gap) / (Math.max(1, minHeight) + gap)));
        int rows = Math.max(1, Math.min(maxRows, requestedRows > 0 ? requestedRows : totalRows));
        return new Plan(columns, rows, totalRows, maxColumns, maxRows,
            Math.max(1, (width - gap * columns) / columns), Math.max(1, (height - gap * rows) / rows));
    }
}
