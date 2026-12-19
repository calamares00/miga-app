package org.calamares.miga.data.sync

import org.calamares.miga.data.repository.OnlineCachePolicy
import org.calamares.miga.data.repository.OnlineCachePolicy.Entry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which online recipes kept on the phone are dropped: the oldest opened, never the downloaded ones. */
class OnlineCachePolicyTest {

    @Test
    fun `keeps the most recently opened`() {
        val entries = (1..5).map { Entry("r$it", openedAt = it.toLong(), pinned = false) }
        assertEquals(listOf("r2", "r1"), OnlineCachePolicy.toEvict(entries, keep = 3))
        assertTrue(OnlineCachePolicy.toEvict(entries, keep = 5).isEmpty())
    }

    @Test
    fun `downloaded recipes are never dropped and do not count`() {
        val entries = listOf(
            Entry("old-pinned", 1, pinned = true),
            Entry("a", 2, false),
            Entry("b", 3, false),
            Entry("c", 4, false)
        )
        assertEquals(listOf("a"), OnlineCachePolicy.toEvict(entries, keep = 2))
        assertEquals(listOf("c", "b", "a"), OnlineCachePolicy.toEvict(entries, keep = 0))
    }

    @Test
    fun `the default keeps fifty`() {
        val entries = (1..60).map { Entry("r$it", it.toLong(), pinned = it % 10 == 0) }
        val evicted = OnlineCachePolicy.toEvict(entries)
        // 54 not downloaded, 50 kept.
        assertEquals(4, evicted.size)
        assertEquals(listOf("r4", "r3", "r2", "r1"), evicted)
    }
}
