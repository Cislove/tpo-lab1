import kotlin.test.*
import java.util.TreeMap
import kotlin.random.Random

class BPlusTreeTest {

    @Test
    fun `put and get - single element`() {
        val t = BTree<String>(order = 6)
        assertNull(t.get(10))

        t.put(10, "a")
        assertEquals("a", t.get(10))
    }

    @Test
    fun `put overwrites existing key`() {
        val t = BTree<String>(order = 6)

        t.put(1, "x")
        assertEquals("x", t.get(1))

        t.put(1, "y")
        assertEquals("y", t.get(1))
    }

    @Test
    fun `many inserts - all keys readable`() {
        val t = BTree<Int>(order = 6)

        val n = 1_000
        for (i in 0 until n) t.put(i, i * 10)

        for (i in 0 until n) {
            assertEquals(i * 10, t.get(i), "key=$i")
        }
        assertNull(t.get(n))
        assertNull(t.get(-1))
    }

    @Test
    fun `range - basic inclusive`() {
        val t = BTree<String>(order = 6)
        val keys = listOf(10, 20, 5, 15, 7, 30, 25)
        for (k in keys) t.put(k, "v$k")

        val r = t.range(7, 25)
        val gotKeys = r.map { it.first }

        assertEquals(listOf(7, 10, 15, 20, 25), gotKeys)
        assertEquals(listOf("v7", "v10", "v15", "v20", "v25"), r.map { it.second })
    }

    @Test
    fun `range - empty when no keys in interval`() {
        val t = BTree<Int>(order = 6)
        t.put(1, 1)
        t.put(10, 10)

        assertTrue(t.range(2, 9).isEmpty())
        assertTrue(t.range(-100, 0).isEmpty())
        assertTrue(t.range(11, 100).isEmpty())
    }

    @Test
    fun `range - single point interval`() {
        val t = BTree<String>(order = 6)
        t.put(5, "a")
        t.put(6, "b")

        assertEquals(listOf(5 to "a"), t.range(5, 5))
        assertTrue(t.range(7, 7).isEmpty())
    }

    @Test
    fun `remove - returns false if key does not exist`() {
        val t = BTree<String>(order = 6)
        t.put(1, "a")
        assertFalse(t.remove(2))
        assertEquals("a", t.get(1))
    }

    @Test
    fun `remove - removes existing key`() {
        val t = BTree<String>(order = 6)
        t.put(1, "a")
        t.put(2, "b")

        assertTrue(t.remove(1))
        assertNull(t.get(1))
        assertEquals("b", t.get(2))
    }

    @Test
    fun `remove many - structure remains consistent`() {
        val t = BTree<Int>(order = 6)

        val n = 500
        for (i in 0 until n) t.put(i, i)

        // удаляем все чётные
        for (i in 0 until n step 2) {
            assertTrue(t.remove(i), "expected remove true for key=$i")
        }

        // проверяем: чётных нет, нечётные на месте
        for (i in 0 until n) {
            val expected = if (i % 2 == 0) null else i
            assertEquals(expected, t.get(i), "key=$i")
        }

        // диапазон тоже должен вернуть только нечётные
        val r = t.range(0, n - 1).map { it.first }
        assertEquals((1 until n step 2).toList(), r)
    }

    @Test
    fun `randomized compare with TreeMap`() {
        val t = BTree<Int>(order = 6)
        val ref = TreeMap<Int, Int>()

        val rnd = Random(1234)
        val ops = 5_000
        val keySpace = 200

        repeat(ops) {
            when (rnd.nextInt(3)) {
                0 -> { // put
                    val k = rnd.nextInt(keySpace)
                    val v = rnd.nextInt()
                    t.put(k, v)
                    ref[k] = v
                }
                1 -> { // remove
                    val k = rnd.nextInt(keySpace)
                    val a = t.remove(k)
                    val b = (ref.remove(k) != null)
                    assertEquals(b, a, "remove(k=$k)")
                }
                else -> { // get
                    val k = rnd.nextInt(keySpace)
                    assertEquals(ref[k], t.get(k), "get(k=$k)")
                }
            }

            // периодически сверяем range на случайном интервале
            if (it % 50 == 0) {
                val a = rnd.nextInt(keySpace)
                val b = rnd.nextInt(keySpace)
                val l = minOf(a, b)
                val r = maxOf(a, b)

                val expected = ref.subMap(l, true, r, true).entries
                    .map { it.key to it.value }

                val actual = t.range(l, r)
                assertEquals(expected, actual, "range($l, $r)")
            }
        }
    }

    @Test
    fun `range - returns sorted by key even if inserted in reverse`() {
        val t = BTree<Int>(order = 6)
        for (k in 100 downTo 0) t.put(k, k)

        val r = t.range(0, 100).map { it.first }
        assertEquals((0..100).toList(), r)
    }

    @Test
    fun `supports negative keys`() {
        val t = BTree<String>(order = 6)
        t.put(-10, "a")
        t.put(-1, "b")
        t.put(0, "c")
        t.put(5, "d")

        assertEquals("a", t.get(-10))
        assertEquals("b", t.get(-1))
        assertEquals("c", t.get(0))
        assertEquals("d", t.get(5))

        assertEquals(listOf(-10, -1, 0, 5), t.range(-100, 100).map { it.first })
        assertEquals(listOf(-1, 0), t.range(-1, 0).map { it.first })
    }

    @Test
    fun `remove until empty then reuse tree`() {
        val t = BTree<Int>(order = 6)
        for (i in 0 until 200) t.put(i, i)

        for (i in 0 until 200) {
            assertTrue(t.remove(i), "remove should succeed for $i")
        }

        // дерево пустое
        assertTrue(t.range(Int.MIN_VALUE, Int.MAX_VALUE).isEmpty())
        assertNull(t.get(0))
        assertFalse(t.remove(0))

        // повторно используем после полного очищения
        t.put(1, 10)
        t.put(2, 20)
        assertEquals(10, t.get(1))
        assertEquals(listOf(1, 2), t.range(1, 2).map { it.first })
    }

    @Test
    fun `remove - idempotent for same key`() {
        val t = BTree<String>(order = 6)
        t.put(42, "x")

        assertTrue(t.remove(42))
        assertFalse(t.remove(42))
        assertNull(t.get(42))
    }

    @Test
    fun `range - big interval equals TreeMap`() {
        val t = BTree<Int>(order = 6)
        val ref = TreeMap<Int, Int>()

        for (i in -300..300) {
            val v = i * i
            t.put(i, v)
            ref[i] = v
        }

        val expected = ref.subMap(-123, true, 234, true).entries.map { it.key to it.value }
        val actual = t.range(-123, 234)
        assertEquals(expected, actual)
    }

    @Test
    fun `mass inserts and deletes - compare to TreeMap after every phase`() {
        val t = BTree<Int>(order = 6)
        val ref = TreeMap<Int, Int>()

        // 1) вставка 0..999
        for (i in 0 until 1000) {
            t.put(i, i + 1)
            ref[i] = i + 1
        }
        assertEquals(ref.entries.map { it.key to it.value }, t.range(Int.MIN_VALUE, Int.MAX_VALUE))

        // 2) удалить часть ключей (каждый 3-й)
        for (i in 0 until 1000 step 3) {
            assertEquals(ref.remove(i) != null, t.remove(i), "remove($i)")
        }
        assertEquals(ref.entries.map { it.key to it.value }, t.range(Int.MIN_VALUE, Int.MAX_VALUE))

        // 3) обновить оставшиеся значения
        for (i in 0 until 1000) {
            if (ref.containsKey(i)) {
                t.put(i, -i)
                ref[i] = -i
            }
        }
        assertEquals(ref.entries.map { it.key to it.value }, t.range(Int.MIN_VALUE, Int.MAX_VALUE))

        // 4) удалить всё
        for (i in 0 until 1000) {
            val a = t.remove(i)
            val b = (ref.remove(i) != null)
            assertEquals(b, a, "remove($i)")
        }
        assertTrue(t.range(Int.MIN_VALUE, Int.MAX_VALUE).isEmpty())
        assertTrue(ref.isEmpty())
    }

    @Test
    fun `randomized - heavier range checking`() {
        val t = BTree<Int>(order = 6)
        val ref = TreeMap<Int, Int>()
        val rnd = Random(2026)

        val ops = 10_000
        val keySpace = 500

        repeat(ops) {
            val k = rnd.nextInt(-keySpace, keySpace + 1)
            when (rnd.nextInt(4)) {
                0, 1 -> { // put (чаще)
                    val v = rnd.nextInt()
                    t.put(k, v)
                    ref[k] = v
                }
                2 -> { // remove
                    assertEquals(ref.remove(k) != null, t.remove(k), "remove($k)")
                }
                else -> { // get
                    assertEquals(ref[k], t.get(k), "get($k)")
                }
            }

            // часто проверяем range на случайных интервалах
            if (it % 20 == 0) {
                val a = rnd.nextInt(-keySpace, keySpace + 1)
                val b = rnd.nextInt(-keySpace, keySpace + 1)
                val l = minOf(a, b)
                val r = maxOf(a, b)

                val expected = ref.subMap(l, true, r, true).entries.map { e -> e.key to e.value }
                val actual = t.range(l, r)
                assertEquals(expected, actual, "range($l,$r)")
            }
        }
    }

    @Test
    fun `range - throws when fromKey greater than toKey`() {
        val t = BTree<Int>(order = 6)
        t.put(1, 1)

        assertFailsWith<IllegalArgumentException> {
            t.range(10, 9)
        }
    }

    @Test
    fun `constructor - rejects too small order`() {
        assertFailsWith<IllegalArgumentException> {
            BTree<Int>(order = 2)
        }
    }
}