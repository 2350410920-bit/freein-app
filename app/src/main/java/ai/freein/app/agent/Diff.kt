package ai.freein.app.agent

/** Small line diff used to show exactly what a write will change before it happens. */
object Diff {

    private sealed interface Op {
        data class Same(val line: String) : Op
        data class Del(val line: String) : Op
        data class Add(val line: String) : Op
    }

    fun unified(path: String, oldText: String?, newText: String, maxLines: Int = 400): String {
        val newLines = newText.split("\n")
        if (oldText == null) {
            val builder = StringBuilder("--- /dev/null\n+++ b/$path\n")
            for (line in newLines.take(maxLines)) builder.append("+").append(line).append("\n")
            if (newLines.size > maxLines) builder.append("… diff truncated\n")
            return builder.toString()
        }
        val oldLines = oldText.split("\n")
        val builder = StringBuilder("--- a/$path\n+++ b/$path\n")
        val ops = if (oldLines.size.toLong() * newLines.size > 4_000_000L) {
            oldLines.map { Op.Del(it) } + newLines.map { Op.Add(it) }
        } else {
            diff(oldLines, newLines)
        }
        var written = 0
        for (op in ops) {
            if (written >= maxLines) {
                builder.append("… diff truncated\n")
                break
            }
            when (op) {
                is Op.Same -> builder.append(" ").append(op.line)
                is Op.Del -> builder.append("-").append(op.line)
                is Op.Add -> builder.append("+").append(op.line)
            }
            builder.append("\n")
            written++
        }
        return builder.toString()
    }

    private fun diff(a: List<String>, b: List<String>): List<Op> {
        val n = a.size
        val m = b.size
        val lcs = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                lcs[i][j] = if (a[i] == b[j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
            }
        }
        val ops = mutableListOf<Op>()
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                a[i] == b[j] -> { ops.add(Op.Same(a[i])); i++; j++ }
                lcs[i + 1][j] >= lcs[i][j + 1] -> { ops.add(Op.Del(a[i])); i++ }
                else -> { ops.add(Op.Add(b[j])); j++ }
            }
        }
        while (i < n) { ops.add(Op.Del(a[i])); i++ }
        while (j < m) { ops.add(Op.Add(b[j])); j++ }
        return ops
    }
}
