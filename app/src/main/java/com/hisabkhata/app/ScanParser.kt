package com.hisabkhata.app

import com.hisabkhata.app.model.Transaction
import java.util.Locale

/** One editable row parsed from an OCR scan of a handwritten/printed list. */
data class ScanEntry(
    var note: String = "",
    var amountText: String = "",
    var type: Transaction.Type = Transaction.Type.EXPENSE
)

/**
 * Parses OCR text of a list like
 *
 *   মাল আনা = 20,000/-
 *   বাকি খাতা = 15,000/-
 *   সুমন = 5,000/-
 *
 * into one [ScanEntry] per line (note + amount). Lines without a number are
 * ignored; the user can still add rows manually in the review dialog.
 */
object ScanParser {

    private val numberRegex = Regex("""\d[\d,]*(?:\.\d+)?""")
    private val incomeKeywords = Regex(
        """(আয়|জমা|বেতন|পেলাম|পেয়েছি|আদায়|রিসিভ|income|salary|received|joma|ay)""",
        RegexOption.IGNORE_CASE
    )
    private val totalLine = Regex("""^(মোট|সর্বমোট|total)(\s|=|:|$)""", RegexOption.IGNORE_CASE)
    private val leadingListNumber = Regex("""^\s*\d+\s*[.)।]\s*""")

    /** Convert Bangla digits (০-৯) to ASCII digits. */
    fun toEnglishDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (c in input) {
            sb.append(if (c in '০'..'৯') ('0' + (c - '০')) else c)
        }
        return sb.toString()
    }

    fun parse(text: String): List<ScanEntry> {
        val entries = mutableListOf<ScanEntry>()
        for (rawLine in text.lines()) {
            val line = toEnglishDigits(rawLine).trim()
            if (line.isEmpty()) continue

            val matches = numberRegex.findAll(line).toList()
            if (matches.isEmpty()) continue

            // The amount is the last number on the line (item names may contain numbers too).
            val amountMatch = matches.last()
            val amountValue = amountMatch.value.replace(",", "").toDoubleOrNull() ?: continue
            if (amountValue <= 0.0) continue

            val before = line.substring(0, amountMatch.range.first)
            val after = line.substring(amountMatch.range.last + 1)
            var note = if (before.isNotBlank() || after.isNotBlank()) (before + " " + after).trim() else ""
            note = cleanNote(note)
            note = note.replace(Regex("""\s*(টাকা|taka|tk)\s*$""", RegexOption.IGNORE_CASE), "")
            note = cleanNote(note)
            note = leadingListNumber.replace(note, "").trim()
            note = note.replace(Regex("""\s{2,}"""), " ")

            if (totalLine.containsMatchIn(note)) continue

            val type = if (incomeKeywords.containsMatchIn(note)) {
                Transaction.Type.INCOME
            } else {
                Transaction.Type.EXPENSE
            }
            entries.add(
                ScanEntry(
                    note = note,
                    amountText = amountMatch.value.replace(",", ""),
                    type = type
                )
            )
        }
        return entries
    }

    private fun cleanNote(raw: String): String {
        var note = raw.trim(' ', '=', ':', '-', '–', '—', '.', ',', '৳', '|', '*', '/', '\\', '\t')
        note = note.replace(Regex("""\s{2,}"""), " ").trim()
        // repeated separators at both ends like "= =" or "- -"
        note = note.trimEnd(' ', '=', ':', '-', '–', '—', '.', ',', '৳', '|', '*', '/', '\\').trimStart()
        return note
    }

    /** Format a summary total line like "মোট: ৳ ২,৫০০". */
    fun formatTotal(amount: Double): String {
        val num = if (amount == amount.toLong().toDouble()) {
            String.format(Locale("bn", "BD"), "%,d", amount.toLong())
        } else {
            String.format(Locale("bn", "BD"), "%,.2f", amount)
        }
        return "মোট: ৳ $num"
    }
}
