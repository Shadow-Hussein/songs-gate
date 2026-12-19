package com.songsgate.player.player

import kotlin.random.Random

/** Shuffle orders that work like the Windows app's queue (`songsgate-app/src/queue.rs`). */
object ShuffleOrders {
    /**
     * Player indices `0 until count` with `first` first and the rest in random order,
     * so a shuffled queue plays every song once starting from the current one.
     */
    fun currentFirst(count: Int, first: Int, random: Random = Random.Default): IntArray {
        if (count <= 0) return IntArray(0)
        val start = first.coerceIn(0, count - 1)
        val rest = (0 until count).filter { it != start }.shuffled(random)
        return (listOf(start) + rest).toIntArray()
    }

    /**
     * The shuffle order after `count` songs were put into the player's list at index `at`:
     * right after the `current` song in [order] when `next`, else last. The rest keep their order.
     */
    fun inserted(order: IntArray, current: Int, at: Int, count: Int, next: Boolean): IntArray {
        val moved = order.map { if (it >= at) it + count else it }.toMutableList()
        val added = (at until at + count).toList()
        val pos = if (next) moved.indexOf(if (current >= at) current + count else current) + 1 else moved.size
        moved.addAll(pos.coerceIn(0, moved.size), added)
        return moved.toIntArray()
    }
}
