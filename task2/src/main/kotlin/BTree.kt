import kotlin.math.ceil

class BTree<V>(private val order: Int) {
    init {
        require(order >= 3) { "order (макс. число потомков) должен быть >= 3" }
    }

    private val maxChildren = order
    private val maxKeys = maxChildren - 1
    private val minChildrenInternal = ceil(maxChildren / 2.0).toInt()
    private val minKeysInternal = minChildrenInternal - 1

    private val minKeysLeaf = ceil(maxKeys / 2.0).toInt()

    private sealed class Node<V> {
        abstract val keys: MutableList<Int>
        abstract fun isLeaf(): Boolean
    }

    private class InternalNode<V>(
        override val keys: MutableList<Int> = mutableListOf(),
        val children: MutableList<Node<V>> = mutableListOf()
    ) : Node<V>() {
        override fun isLeaf() = false
    }

    private class LeafNode<V>(
        override val keys: MutableList<Int> = mutableListOf(),
        val values: MutableList<V> = mutableListOf(),
        var next: LeafNode<V>? = null,
        var prev: LeafNode<V>? = null
    ) : Node<V>() {
        override fun isLeaf() = true
    }

    private var root: Node<V> = LeafNode()

    fun get(key: Int): V? {
        val leaf = findLeaf(root, key)
        val idx = leaf.keys.indexOf(key)
        return if (idx >= 0) leaf.values[idx] else null
    }


    fun put(key: Int, value: V) {
        val split = insert(root, key, value)

        if (split != null) {
            val (promotedKey, rightNode) = split
            val newRoot = InternalNode<V>(
                keys = mutableListOf(promotedKey),
                children = mutableListOf(root, rightNode)
            )
            root = newRoot
        }
    }

    fun remove(key: Int): Boolean {
        val removed = delete(root, key)

        val r = root
        if (r is InternalNode<V> && r.keys.isEmpty() && r.children.size == 1) {
            root = r.children[0]
        }
        return removed
    }

    fun range(fromKey: Int, toKey: Int): List<Pair<Int, V>> {
        require(fromKey <= toKey) { "fromKey должен быть <= toKey" }

        val res = mutableListOf<Pair<Int, V>>()
        var leaf: LeafNode<V>? = findLeaf(root, fromKey)

        while (leaf != null) {
            var i = lowerBound(leaf.keys, fromKey)

            while (i < leaf.keys.size) {
                val k = leaf.keys[i]
                if (k > toKey) return res
                res += k to leaf.values[i]
                i++
            }
            leaf = leaf.next
        }
        return res
    }

    private fun insert(node: Node<V>, key: Int, value: V): Pair<Int, Node<V>>? {
        return if (node is LeafNode<V>) {
            val idx = node.keys.binarySearch(key)

            if (idx >= 0) {
                // ключ уже есть — обновляем значение
                node.values[idx] = value
                null
            } else {
                // ключа нет — вставляем в отсортированное место
                val ins = -idx - 1
                node.keys.add(ins, key)
                node.values.add(ins, value)

                // если переполнения нет — всё
                if (node.keys.size <= maxKeys) return null

                // переполнение => split листа
                splitLeaf(node)
            }
        } else {
            // --- Вставка во ВНУТРЕННИЙ узел ---
            val internal = node as InternalNode<V>

            // выбираем ребёнка, куда идти дальше
            val ci = childIndex(internal.keys, key)

            // рекурсивно вставляем в ребёнка
            val childSplit = insert(internal.children[ci], key, value)

            // если ребёнок разделился — нужно вставить promotedKey и ссылку на rightNode
            if (childSplit != null) {
                val (promoted, rightNode) = childSplit
                internal.keys.add(ci, promoted)
                internal.children.add(ci + 1, rightNode)
            }

            // если внутренний узел не переполнен — всё
            if (internal.keys.size <= maxKeys) return null

            // иначе split внутреннего узла
            splitInternal(internal)
        }
    }

    /**
     * Разделение ЛИСТА (leaf split).
     * Лист переполнен: например при maxKeys=5 после вставки стало 6 ключей.
     * Делим на два листа, связываем next/prev, в родителя поднимаем ПЕРВЫЙ ключ правого листа.
     */
    private fun splitLeaf(left: LeafNode<V>): Pair<Int, Node<V>> {
        val right = LeafNode<V>()

        // mid — место разреза (пример: 6 элементов -> mid=3 => 3 слева и 3 справа)
        val mid = left.keys.size / 2

        // переносим правую часть в right
        right.keys.addAll(left.keys.subList(mid, left.keys.size))
        right.values.addAll(left.values.subList(mid, left.values.size))

        // удаляем перенесённое из left
        left.keys.subList(mid, left.keys.size).clear()
        left.values.subList(mid, left.values.size).clear()

        // чинит связный список листьев
        right.next = left.next
        if (right.next != null) right.next!!.prev = right
        right.prev = left
        left.next = right

        // В B+ дереве в родителя поднимаем первый ключ правого листа
        return right.keys.first() to right
    }

    /**
     * Разделение ВНУТРЕННЕГО узла (internal split).
     * Средний ключ "выпадает наверх" как promotedKey,
     * левый узел оставляет ключи слева от него, правый получает ключи справа.
     */
    private fun splitInternal(left: InternalNode<V>): Pair<Int, Node<V>> {
        val right = InternalNode<V>()

        val midKeyIndex = left.keys.size / 2
        val promoted = left.keys[midKeyIndex]

        // right получает ключи ПОСЛЕ promoted
        right.keys.addAll(left.keys.subList(midKeyIndex + 1, left.keys.size))
        // left оставляет ключи ДО promoted
        left.keys.subList(midKeyIndex, left.keys.size).clear()

        // children делятся так, чтобы у left было midKeyIndex+1 детей, у right — остальные
        right.children.addAll(left.children.subList(midKeyIndex + 1, left.children.size))
        left.children.subList(midKeyIndex + 1, left.children.size).clear()

        return promoted to right
    }

    // ---------------------- DELETE (удаление) ----------------------

    /**
     * Удаляет key из поддерева node.
     * Возвращает true, если ключ был найден и удалён.
     */
    private fun delete(node: Node<V>, key: Int): Boolean {
        return if (node is LeafNode<V>) {
            // --- Удаление из ЛИСТА ---
            val idx = node.keys.binarySearch(key)
            if (idx < 0) return false

            node.keys.removeAt(idx)
            node.values.removeAt(idx)
            true
        } else {
            // --- Удаление во ВНУТРЕННЕМ узле ---
            val internal = node as InternalNode<V>
            val ci = childIndex(internal.keys, key)

            val removed = delete(internal.children[ci], key)
            if (!removed) return false

            // после удаления ребёнок мог стать "слишком пустым" => borrow/merge
            fixChildIfUnderflow(parent = internal, idx = ci)

            // обновим ключи-разделители (они должны отражать первые ключи в правых поддеревьях)
            refreshSeparators(internal)
            true
        }
    }

    /**
     * Если ребёнок parent.children[idx] стал меньше минимума — пытаемся:
     * 1) занять (borrow) у соседа слева
     * 2) занять у соседа справа
     * 3) иначе слить (merge) с соседом
     */
    private fun fixChildIfUnderflow(parent: InternalNode<V>, idx: Int) {
        val child = parent.children[idx]
        val isRoot = (parent === root)

        if (child.isLeaf()) {
            val leaf = child as LeafNode<V>
            val min = if (isRoot) 1 else minKeysLeaf
            if (leaf.keys.size >= min) return

            val leftSibling = if (idx > 0) parent.children[idx - 1] as LeafNode<V> else null
            val rightSibling = if (idx + 1 < parent.children.size) parent.children[idx + 1] as LeafNode<V> else null

            // borrow у левого листа
            if (leftSibling != null && leftSibling.keys.size > minKeysLeaf) {
                val k = leftSibling.keys.removeAt(leftSibling.keys.lastIndex)
                val v = leftSibling.values.removeAt(leftSibling.values.lastIndex)
                leaf.keys.add(0, k)
                leaf.values.add(0, v)

                // separator для leaf — это первый ключ leaf
                parent.keys[idx - 1] = leaf.keys.first()
                return
            }

            // borrow у правого листа
            if (rightSibling != null && rightSibling.keys.size > minKeysLeaf) {
                val k = rightSibling.keys.removeAt(0)
                val v = rightSibling.values.removeAt(0)
                leaf.keys.add(k)
                leaf.values.add(v)

                // separator для rightSibling — это первый ключ правого листа
                parent.keys[idx] = rightSibling.keys.first()
                return
            }

            // merge (если borrow невозможен)
            if (leftSibling != null) {
                mergeLeaf(parent, sepIndex = idx - 1, left = leftSibling, right = leaf)
            } else if (rightSibling != null) {
                mergeLeaf(parent, sepIndex = idx, left = leaf, right = rightSibling)
            }
        } else {
            val internalChild = child as InternalNode<V>

            // Для корня допускаем меньшие минимумы (упрощённо), иначе соблюдаем классические min
            val minKeys = if (isRoot) 1 else minKeysInternal
            val minChildren = if (isRoot) 2 else minChildrenInternal

            if (internalChild.keys.size >= minKeys && internalChild.children.size >= minChildren) return

            val leftSibling = if (idx > 0) parent.children[idx - 1] as InternalNode<V> else null
            val rightSibling = if (idx + 1 < parent.children.size) parent.children[idx + 1] as InternalNode<V> else null

            // borrow у левого внутреннего узла
            if (leftSibling != null && leftSibling.children.size > minChildrenInternal) {
                val sepDown = parent.keys[idx - 1]

                val borrowedChild = leftSibling.children.removeAt(leftSibling.children.lastIndex)
                val borrowedKeyUp = leftSibling.keys.removeAt(leftSibling.keys.lastIndex)

                // separator из parent опускаем в ребёнка
                internalChild.keys.add(0, sepDown)
                internalChild.children.add(0, borrowedChild)

                // а из leftSibling поднимаем ключ наверх в parent
                parent.keys[idx - 1] = borrowedKeyUp
                return
            }

            // borrow у правого внутреннего узла
            if (rightSibling != null && rightSibling.children.size > minChildrenInternal) {
                val sepDown = parent.keys[idx]

                val borrowedChild = rightSibling.children.removeAt(0)
                val borrowedKeyUp = rightSibling.keys.removeAt(0)

                internalChild.keys.add(sepDown)
                internalChild.children.add(borrowedChild)

                parent.keys[idx] = borrowedKeyUp
                return
            }

            // merge
            if (leftSibling != null) {
                mergeInternal(parent, sepIndex = idx - 1, left = leftSibling, right = internalChild)
            } else if (rightSibling != null) {
                mergeInternal(parent, sepIndex = idx, left = internalChild, right = rightSibling)
            }
        }
    }

    /** Слияние двух листьев: left <- left + right. */
    private fun mergeLeaf(parent: InternalNode<V>, sepIndex: Int, left: LeafNode<V>, right: LeafNode<V>) {
        left.keys.addAll(right.keys)
        left.values.addAll(right.values)

        // чинит связность листьев
        left.next = right.next
        if (left.next != null) left.next!!.prev = left

        // удаляем separator и ребёнка right из parent
        parent.keys.removeAt(sepIndex)
        parent.children.removeAt(sepIndex + 1)
    }

    /**
     * Слияние двух внутренних узлов:
     * separator из parent "опускается" между ними, затем right целиком приклеивается к left.
     */
    private fun mergeInternal(parent: InternalNode<V>, sepIndex: Int, left: InternalNode<V>, right: InternalNode<V>) {
        val sep = parent.keys[sepIndex]
        left.keys.add(sep)
        left.keys.addAll(right.keys)
        left.children.addAll(right.children)

        parent.keys.removeAt(sepIndex)
        parent.children.removeAt(sepIndex + 1)
    }

    /**
     * Обновление разделителей:
     * parent.keys[i] должен быть равен "первому ключу" в поддереве parent.children[i+1].
     */
    private fun refreshSeparators(parent: InternalNode<V>) {
        for (i in 0 until parent.keys.size) {
            parent.keys[i] = firstKey(parent.children[i + 1])
        }
    }

    /** Находим самый левый (минимальный) ключ в поддереве node. */
    private fun firstKey(node: Node<V>): Int {
        var cur: Node<V> = node
        while (cur is InternalNode<V>) cur = cur.children[0]
        return (cur as LeafNode<V>).keys.first()
    }

    // ---------------------- Навигация / бинарный поиск ----------------------

    /** Спускаемся по дереву до листа, в котором должен находиться key. */
    private fun findLeaf(node: Node<V>, key: Int): LeafNode<V> {
        var cur: Node<V> = node
        while (cur is InternalNode<V>) {
            val i = childIndex(cur.keys, key)
            cur = cur.children[i]
        }
        return cur as LeafNode<V>
    }

    /**
     * Выбор индекса ребёнка по ключам-разделителям:
     * - keys.size = количество разделителей
     * - children.size = keys.size + 1
     *
     * Возвращаем i: 0..keys.size
     */
    private fun childIndex(keys: List<Int>, key: Int): Int {
        // первый индекс i, где key < keys[i], иначе идём в последний ребёнок
        var l = 0
        var r = keys.size
        while (l < r) {
            val m = (l + r) ushr 1
            if (key < keys[m]) r = m else l = m + 1
        }
        return l
    }

    /** lowerBound: первый индекс i, где keys[i] >= key. */
    private fun lowerBound(keys: List<Int>, key: Int): Int {
        var l = 0
        var r = keys.size
        while (l < r) {
            val m = (l + r) ushr 1
            if (keys[m] < key) l = m + 1 else r = m
        }
        return l
    }
}