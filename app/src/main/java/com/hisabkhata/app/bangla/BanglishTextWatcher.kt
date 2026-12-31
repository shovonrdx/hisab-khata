package com.hisabkhata.app.bangla

import android.text.Editable
import android.text.Selection
import android.text.Spannable
import android.text.TextWatcher

/**
 * Live "Banglish -> Bangla" transliteration for an EditText, like Avro phonetic.
 *
 * While the user types Latin letters the current word is converted with
 * [AvroPhoneticEngine]; a delimiter (space, punctuation) commits the word.
 * Digits and already-Bangla text pass through untouched.
 *
 * @param isEnabled returns true when transliteration should currently be active.
 */
class BanglishTextWatcher(private val isEnabled: () -> Boolean) : TextWatcher {

    private var committed: String = ""
    private var rawWord: String = ""
    private var lastShown: String = ""
    private var updating: Boolean = false

    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}

    override fun afterTextChanged(s: Editable) {
        if (updating) return
        if (!isEnabled()) {
            committed = s.toString()
            rawWord = ""
            lastShown = committed
            return
        }
        val shown = lastShown
        val now = s.toString()
        if (now == shown) return

        if (now.length > shown.length && now.startsWith(shown)) {
            val inserted = now.substring(shown.length)
            for (ch in inserted) {
                when {
                    isDelimiter(ch) -> {
                        committed += AvroPhoneticEngine.parseIfLatin(rawWord) + ch
                        rawWord = ""
                    }
                    isBangla(ch) -> {
                        if (rawWord.isNotEmpty()) {
                            committed += AvroPhoneticEngine.parseIfLatin(rawWord)
                            rawWord = ""
                        }
                        committed += ch
                    }
                    else -> rawWord += ch
                }
            }
        } else if (now.length < shown.length && shown.startsWith(now)) {
            var toDelete = shown.length - now.length
            while (toDelete > 0) {
                if (rawWord.isNotEmpty()) {
                    rawWord = rawWord.substring(0, rawWord.length - 1)
                } else if (committed.isNotEmpty()) {
                    committed = committed.substring(0, committed.length - 1)
                }
                toDelete--
            }
        } else {
            // Arbitrary edit (cursor moved / replacement): keep text as-is and continue from there.
            committed = now
            rawWord = ""
        }
        rebuild(s)
    }

    private fun rebuild(s: Editable) {
        val out = committed + if (rawWord.isEmpty()) "" else AvroPhoneticEngine.parseIfLatin(rawWord)
        lastShown = out
        if (out != s.toString()) {
            updating = true
            s.replace(0, s.length, out)
            updating = false
        }
        if (s is Spannable) {
            Selection.setSelection(s, s.length)
        }
    }

    private fun isDelimiter(c: Char): Boolean {
        return c == ' ' || c == '\n' || c == '\t' || c == ',' || c == '.' || c == ';' ||
            c == ':' || c == '!' || c == '?' || c == '(' || c == ')' || c == '/' || c == '|'
    }

    private fun isBangla(c: Char): Boolean = c.code in 0x0980..0x09FF
}
