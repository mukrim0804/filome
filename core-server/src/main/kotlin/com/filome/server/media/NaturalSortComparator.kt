package com.filome.server.media

object NaturalSortComparator : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        var ia = 0
        var ib = 0
        val lenA = a.length
        val lenB = b.length

        while (ia < lenA && ib < lenB) {
            val ca = a[ia]
            val cb = b[ib]

            if (ca.isAsciiDigit() && cb.isAsciiDigit()) {
                val endA = scanDigitsEnd(a, ia)
                val endB = scanDigitsEnd(b, ib)
                val cmp = compareDigitRuns(a, ia, endA, b, ib, endB)
                if (cmp != 0) return cmp
                ia = endA
                ib = endB
            } else {
                val lowerCmp = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (lowerCmp != 0) return lowerCmp
                ia++
                ib++
            }
        }

        val lengthCmp = (lenA - ia).compareTo(lenB - ib)
        if (lengthCmp != 0) return lengthCmp

        // Final deterministic tie-breaker for strict total ordering (e.g., "ep 1" vs "Ep 1")
        return a.compareTo(b)
    }

    private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'

    private fun scanDigitsEnd(s: String, start: Int): Int {
        var i = start
        while (i < s.length && s[i].isAsciiDigit()) {
            i++
        }
        return i
    }

    private fun compareDigitRuns(
        a: String,
        startA: Int,
        endA: Int,
        b: String,
        startB: Int,
        endB: Int,
    ): Int {
        var sigA = startA
        while (sigA < endA && a[sigA] == '0') sigA++

        var sigB = startB
        while (sigB < endB && b[sigB] == '0') sigB++

        val sigLenA = endA - sigA
        val sigLenB = endB - sigB
        if (sigLenA != sigLenB) return sigLenA.compareTo(sigLenB)

        for (offset in 0 until sigLenA) {
            val diff = a[sigA + offset].compareTo(b[sigB + offset])
            if (diff != 0) return diff
        }

        // Numerically equal (e.g., "2" vs "02"): shorter raw digit run orders first.
        return (endA - startA).compareTo(endB - startB)
    }
}
