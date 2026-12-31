/*
    =============================================================================
    *****************************************************************************
    The contents of this file are subject to the Mozilla Public License
    Version 1.1 (the "License"); you may not use this file except in
    compliance with the License. You may obtain a copy of the License at
    http://www.mozilla.org/MPL/

    Software distributed under the License is distributed on an "AS IS"
    basis, WITHOUT WARRANTY OF ANY KIND, either express or implied. See the
    License for the specific language governing rights and limitations
    under the License.

    The Original Code is JAvroPhonetic (https://github.com/torifat/JAvroPhonetic)

    The Initial Developer of the Original Code is
    Rifat Nabi <to.rifat@gmail.com>

    Copyright (C) OmicronLab (http://www.omicronlab.com). All Rights Reserved.

    Ported to Kotlin and adapted for Android (no external XML library) for
    হিসাব খাতা. The phonetic rules (assets/phonetic.xml) are the original
    Avro Phonetic rules from OmicronLab.
    *****************************************************************************
    =============================================================================
*/

package com.hisabkhata.app.bangla

import org.w3c.dom.Element
import java.io.InputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Avro phonetic (Banglish -> Bangla) transliteration engine.
 * Port of JAvroPhonetic; rules are loaded once from assets/phonetic.xml.
 */
object AvroPhoneticEngine {

    @Volatile
    private var engine: AvroPhonetic? = null

    /** Load rules from the given phonetic.xml input stream. Safe to call more than once. */
    fun init(xml: InputStream) {
        if (engine != null) return
        synchronized(this) {
            if (engine != null) return
            val data = loadData(xml)
            engine = AvroPhonetic(data)
        }
    }

    fun isReady(): Boolean = engine != null

    /** Transliterate Latin (Banglish) text to Bangla. Returns input unchanged if not initialised. */
    fun parse(input: String): String {
        val e = engine ?: return input
        return try {
            e.parse(input)
        } catch (_: Exception) {
            input
        }
    }

    /** Transliterate when the input contains Latin letters, otherwise return as-is. */
    fun parseIfLatin(input: String): String {
        if (input.none { it in 'a'..'z' || it in 'A'..'Z' }) return input
        return parse(input)
    }

    // ---------------------------------------------------------------------

    private class AvroData {
        var vowel: String = ""
        var consonant: String = ""
        var casesensitive: String = ""
        val patterns: MutableList<AvroPattern> = mutableListOf()
    }

    private class AvroPattern : Comparable<AvroPattern> {
        var find: String = ""
        var replace: String = ""
        val rules: MutableList<AvroRule> = mutableListOf()

        override fun compareTo(other: AvroPattern): Int = when {
            find.length < other.find.length -> 1
            find.length == other.find.length -> find.compareTo(other.find)
            else -> -1
        }
    }

    private class AvroRule {
        var replace: String = ""
        val matches: MutableList<AvroMatch> = mutableListOf()
    }

    private class AvroMatch {
        var type: String = ""
        var scope: String = ""
        var value: String = ""
        var negative: Boolean = false

        fun applyScope(raw: String) {
            if (raw.startsWith("!")) {
                negative = true
                scope = raw.substring(1)
            } else {
                negative = false
                scope = raw
            }
        }
    }

    private fun loadData(xml: InputStream): AvroData {
        val data = AvroData()
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        val doc = xml.use { factory.newDocumentBuilder().parse(it) }
        val root = doc.documentElement ?: return data

        val classes = root.getElementsByTagName("classes").item(0) as? Element
        if (classes != null) {
            data.vowel = childText(classes, "vowel")
            data.consonant = childText(classes, "consonant")
            data.casesensitive = childText(classes, "casesensitive")
        }

        val patternNodes = root.getElementsByTagName("pattern")
        for (i in 0 until patternNodes.length) {
            val pEl = patternNodes.item(i) as? Element ?: continue
            val pattern = AvroPattern()
            val children = pEl.childNodes
            for (c in 0 until children.length) {
                val el = children.item(c) as? Element ?: continue
                when (el.tagName) {
                    "find" -> pattern.find = el.textContent.trim()
                    "replace" -> pattern.replace = el.textContent.trim()
                    "rules" -> {
                        val ruleNodes = el.getElementsByTagName("rule")
                        for (r in 0 until ruleNodes.length) {
                            val rEl = ruleNodes.item(r) as? Element ?: continue
                            val rule = AvroRule()
                            val ruleChildren = rEl.childNodes
                            for (rc in 0 until ruleChildren.length) {
                                val rel = ruleChildren.item(rc) as? Element ?: continue
                                when (rel.tagName) {
                                    "replace" -> rule.replace = rel.textContent.trim()
                                    "find" -> {
                                        val matchNodes = rel.getElementsByTagName("match")
                                        for (m in 0 until matchNodes.length) {
                                            val mEl = matchNodes.item(m) as? Element ?: continue
                                            val match = AvroMatch()
                                            match.type = mEl.getAttribute("type")
                                            match.applyScope(mEl.getAttribute("scope"))
                                            match.value = mEl.textContent.trim()
                                            rule.matches.add(match)
                                        }
                                    }
                                }
                            }
                            pattern.rules.add(rule)
                        }
                    }
                }
            }
            if (pattern.find.isNotEmpty()) data.patterns.add(pattern)
        }
        return data
    }

    private fun childText(parent: Element, tag: String): String {
        val nodes = parent.getElementsByTagName(tag)
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            if (el.parentNode === parent) return el.textContent.trim()
        }
        return ""
    }

    // ---------------------------------------------------------------------

    private class AvroPhonetic(data: AvroData) {

        private val patterns: List<AvroPattern> = data.patterns.sorted()
        private val vowel: String = data.vowel
        private val consonant: String = data.consonant
        private val casesensitive: String = data.casesensitive
        private val maxPatternLength: Int = patterns.firstOrNull()?.find?.length ?: 0

        fun parse(input: String): String {
            if (patterns.isEmpty()) return input

            val fixed = StringBuilder(input.length)
            for (c in input) {
                fixed.append(if (isCaseSensitive(c)) c else c.lowercaseChar())
            }
            val fixedStr = fixed.toString()
            val output = StringBuilder(fixedStr.length * 2)

            var cur = 0
            while (cur < fixedStr.length) {
                val start = cur
                var matched = false
                var len = maxPatternLength
                while (len > 0 && !matched) {
                    val end = start + len
                    if (end <= fixedStr.length) {
                        val chunk = fixedStr.substring(start, end)
                        var left = 0
                        var right = patterns.size - 1
                        while (right >= left) {
                            val mid = (right + left) / 2
                            val pattern = patterns[mid]
                            if (pattern.find == chunk) {
                                var replaced = false
                                for (rule in pattern.rules) {
                                    var replace = true
                                    for (match in rule.matches) {
                                        val chk = if (match.type == "suffix") end else start - 1
                                        when (match.scope) {
                                            "punctuation" -> {
                                                val ok = (chk < 0 && match.type == "prefix") ||
                                                    (chk >= fixedStr.length && match.type == "suffix") ||
                                                    isPunctuation(fixedStr, chk)
                                                if (!(ok xor match.negative)) {
                                                    replace = false
                                                    break
                                                }
                                            }
                                            "vowel" -> {
                                                val ok = ((chk >= 0 && match.type == "prefix") ||
                                                    (chk < fixedStr.length && match.type == "suffix")) &&
                                                    isVowel(fixedStr[chk])
                                                if (!(ok xor match.negative)) {
                                                    replace = false
                                                    break
                                                }
                                            }
                                            "consonant" -> {
                                                val ok = ((chk >= 0 && match.type == "prefix") ||
                                                    (chk < fixedStr.length && match.type == "suffix")) &&
                                                    isConsonant(fixedStr[chk])
                                                if (!(ok xor match.negative)) {
                                                    replace = false
                                                    break
                                                }
                                            }
                                            "exact" -> {
                                                val s: Int
                                                val e: Int
                                                if (match.type == "suffix") {
                                                    s = end
                                                    e = end + match.value.length
                                                } else {
                                                    s = start - match.value.length
                                                    e = start
                                                }
                                                if (!isExact(match.value, fixedStr, s, e, match.negative)) {
                                                    replace = false
                                                    break
                                                }
                                            }
                                        }
                                    }
                                    if (replace) {
                                        output.append(rule.replace)
                                        cur = end - 1
                                        matched = true
                                        replaced = true
                                        break
                                    }
                                }
                                if (!replaced) {
                                    output.append(pattern.replace)
                                    cur = end - 1
                                    matched = true
                                }
                                break
                            } else if (pattern.find.length > chunk.length ||
                                (pattern.find.length == chunk.length && pattern.find.compareTo(chunk) < 0)
                            ) {
                                left = mid + 1
                            } else {
                                right = mid - 1
                            }
                        }
                    }
                    len--
                }
                if (!matched) {
                    output.append(fixedStr[cur])
                }
                cur++
            }
            return output.toString()
        }

        private fun isVowel(c: Char): Boolean = vowel.indexOf(c.lowercaseChar()) >= 0
        private fun isConsonant(c: Char): Boolean = consonant.indexOf(c.lowercaseChar()) >= 0
        private fun isPunctuation(text: String, index: Int): Boolean {
            if (index !in text.indices) return true
            val c = text[index]
            return !(isVowel(c) || isConsonant(c))
        }
        private fun isExact(needle: String, haystack: String, start: Int, end: Int, not: Boolean): Boolean {
            val eq = start >= 0 && end < haystack.length && haystack.substring(start, end) == needle
            return eq xor not
        }
        private fun isCaseSensitive(c: Char): Boolean = casesensitive.indexOf(c.lowercaseChar()) >= 0
    }
}
