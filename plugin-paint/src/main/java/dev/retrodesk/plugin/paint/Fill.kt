package dev.retrodesk.plugin.paint

/** Bucket fill over a w×h pixel array: replaces the connected area of the colour at (x, y). */
fun floodFill(px: IntArray, w: Int, h: Int, x: Int, y: Int, colour: Int): Boolean {
    if (x !in 0 until w || y !in 0 until h) return false
    val from = px[y * w + x]
    if (from == colour) return false
    var stack = IntArray(1024)
    var n = 0
    fun push(i: Int) {
        if (n == stack.size) stack = stack.copyOf(n * 2)
        stack[n++] = i
    }
    push(y * w + x)
    while (n > 0) {
        val i = stack[--n]
        if (px[i] != from) continue
        val row = i / w
        var l = i
        while (l > row * w && px[l - 1] == from) l--
        var up = false
        var down = false
        var j = l
        while (j < (row + 1) * w && px[j] == from) {
            px[j] = colour
            if (row > 0) { val a = px[j - w] == from; if (a && !up) push(j - w); up = a }
            if (row < h - 1) { val b = px[j + w] == from; if (b && !down) push(j + w); down = b }
            j++
        }
    }
    return true
}
