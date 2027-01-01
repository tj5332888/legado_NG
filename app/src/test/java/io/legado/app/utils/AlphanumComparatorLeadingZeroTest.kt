package io.legado.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections

class AlphanumComparatorLeadingZeroTest {

    @Test
    fun leadingZeroNumericChunksOrderByNumericValueNotLength() {
        val sorted = listOf(
            "第100话.txt",
            "第002话.txt",
            "第10话.txt",
            "第2话.txt",
            "第01话.txt",
        ).sortedWith(AlphanumComparator)
        assertEquals(
            listOf("第01话.txt", "第2话.txt", "第002话.txt", "第10话.txt", "第100话.txt"),
            sorted,
        )
        assertTrue(AlphanumComparator.compare("01", "2") < 0)
        assertTrue(AlphanumComparator.compare("第002集.mp4", "第10集.mp4") < 0)
        assertTrue(AlphanumComparator.compare("file0009", "file10") < 0)
    }

    @Test
    fun zeroAndLeadingZeroEquivalenceHaveStrictWeakOrder() {
        val items = listOf("0", "00", "000", "1", "01", "001", "10", "010", "2", "02")
        val sorted = items.sortedWith(AlphanumComparator)
        assertEquals(items.size, sorted.toSet().size) // no distinct numeric forms collapsed to missing items
        // Comparator contract sanity: antisymmetry & transitivity across all pairs/triples
        for (a in items) for (b in items) {
            assertTrue(AlphanumComparator.compare(a, b).sign == -AlphanumComparator.compare(b, a).sign)
        }
        for (a in items) for (b in items) for (c in items) {
            if (AlphanumComparator.compare(a, b) < 0 && AlphanumComparator.compare(b, c) < 0) {
                assertTrue("transitivity violated for $a < $b < $c", AlphanumComparator.compare(a, c) < 0)
            }
        }
        assertTrue(AlphanumComparator.compare("0", "1") < 0)
        assertTrue(AlphanumComparator.compare("000", "2") < 0)
    }

    @Test
    fun nonZeroNaturalOrderAndTextOrderUnchangedGuard() {
        val sorted = listOf("item20", "item3", "item100", "item1", "abcB", "abcA")
            .sortedWith(AlphanumComparator)
        assertEquals(listOf("abcA", "abcB", "item1", "item3", "item20", "item100"), sorted)
        assertEquals(0, AlphanumComparator.compare("same12", "same12"))
    }

    private val Int.sign: Int get() = if (this < 0) -1 else if (this > 0) 1 else 0
}
