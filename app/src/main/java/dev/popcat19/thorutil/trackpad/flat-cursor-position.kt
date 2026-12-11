package dev.popcat19.thorutil.trackpad

internal class FlatCursorPosition(val width: Int, val height: Int) {
    data class Snapshot(val point: AbsoluteAimMap.Point, val width: Int, val height: Int, val rotation: Int)

    var x = width / 2
        private set
    var y = height / 2
        private set

    fun place(point: AbsoluteAimMap.Point) {
        x = point.x.coerceIn(0, width - 1)
        y = point.y.coerceIn(0, height - 1)
    }

    fun move(dx: Int, dy: Int) {
        x = (x.toLong() + dx).coerceIn(0L, width - 1L).toInt()
        y = (y.toLong() + dy).coerceIn(0L, height - 1L).toInt()
    }
}
