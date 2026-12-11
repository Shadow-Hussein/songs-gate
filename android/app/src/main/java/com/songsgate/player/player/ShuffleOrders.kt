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
}
