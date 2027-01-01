package com.jisrstudio.edgearc

data class Prefs(
    val setup: Boolean = false,
    val enabled: Boolean = false,
    val swipe: Boolean = true,
    val circle: Boolean = true,
    val panel: Boolean = true,
    val line: Boolean = true,
    val names: Boolean = true,
    val left: Boolean = false,
    val height: Float = .56f,
    val pins: List<String> = emptyList(),
    val startAfterRestart: Boolean = false,
    val hideBanking: Boolean = true,
    val blurPercent: Int = 50,
    val windowBlur: Boolean = false
)

/** A drop inserts at the destination index without rearranging other shortcuts. */
internal object PinOrder {
    const val LIMIT = 6

    fun valid(list: List<String>): Boolean =
        list.size <= LIMIT && list.none { it.isBlank() } && list.distinct().size == list.size

    fun move(list: List<String>, from: Int, to: Int): List<String> {
        if (from !in list.indices || to !in list.indices || from == to) return list
        return list.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun remove(list: List<String>, index: Int): List<String> =
        if (index in list.indices) list.toMutableList().apply { removeAt(index) } else list
}
