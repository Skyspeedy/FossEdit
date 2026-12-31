// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossedit.app.domain

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

enum class Section { EDITOR, PROJECTS, CLIPS, HISTORY, PREVIEW, MISSING, LEGAL, SOURCES, OUTPUT, RECOVERY, FRAMING, TIMING, TRANSITIONS }
enum class ResultOrder { ALPHABETICAL, RECENT }

/** Only action keys and generated IDs go into recents; never persist a query, title or URI. */
data class Usage(val keys: List<String> = emptyList()) {
    fun touch(vararg ids: String): Usage {
        val clean = ids.filter { safe.matches(it) }
        return Usage((clean + keys).distinct().take(MAX_USAGE))
    }

    companion object {
        private val safe = Regex("[a-z][a-z0-9_]{0,20}\\.(?:[a-z][a-z0-9_]{0,32}|[a-f0-9-]{36})")
        private const val MAX_USAGE = 512
        fun parse(text: String) = Usage().touch(*text.split(' ').take(MAX_USAGE).toTypedArray())
    }
}

data class SearchItem(val key: String, val section: Section, val title: String, val detail: String = "",
                      val aliases: String = "", val sourceIndex: Int = -1) {
    internal val words = words("$title $detail $aliases ${key.substringBefore('.')}")
}

private val marks = Regex("\\p{Mn}+")
private val separators = Regex("[^\\p{L}\\p{N}]+")
private fun words(text: String) = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
    .replace(marks, "").split(separators).filter(String::isNotEmpty)

/** One substitution, insertion, deletion or adjacent transposition, in linear time. */
private fun near(a: String, b: String): Boolean {
    if (a.length < 3 || kotlin.math.abs(a.length - b.length) > 1) return false
    val shorter = minOf(a.length, b.length)
    var i = 0
    while (i < shorter && a[i] == b[i]) i++
    if (i == shorter) return true
    if (a.length != b.length) return a.regionMatches(i + (a.length - shorter), b, i + (b.length - shorter), shorter - i)
    return a.regionMatches(i + 1, b, i + 1, shorter - i - 1) ||
        (i + 1 < shorter && a[i] == b[i + 1] && a[i + 1] == b[i] && a.regionMatches(i + 2, b, i + 2, shorter - i - 2))
}

fun search(items: List<SearchItem>, query: String, sections: Set<Section>, order: ResultOrder,
           usage: Usage, locale: Locale = Locale.getDefault()): List<SearchItem> {
    val terms = words(query.take(120))
    val collator = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
    val ranks = usage.keys.withIndex().associate { it.value to it.index }
    val byTitle = Comparator<SearchItem> { a, b -> collator.compare(a.title, b.title) }
    val sort = if (order == ResultOrder.ALPHABETICAL) byTitle
        else compareBy<SearchItem> { ranks[it.key] ?: Int.MAX_VALUE }.then(byTitle)
    return items.filter { item -> item.section in sections && terms.all { term ->
        item.words.any { it.contains(term) || near(term, it) }
    } }.sortedWith(sort)
}
