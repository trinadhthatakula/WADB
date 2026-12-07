package com.trinadhthatakula.wadb.demo

/** Plain-text PTY transcript. Escape sequences and multibyte characters can span reads. */
internal class TerminalTranscript {
    private val text = StringBuilder()
    private var escape = Escape.NONE
    private var cursor = 0
    private var lineStart = 0

    fun append(chars: String): String {
        for (ch in chars) {
            when (escape) {
                Escape.START -> escape = when (ch) {
                    '[' -> Escape.CSI
                    ']' -> Escape.OSC
                    else -> Escape.NONE
                }
                Escape.CSI -> if (ch in '@'..'~') escape = Escape.NONE
                Escape.OSC -> when (ch) {
                    '\u0007' -> escape = Escape.NONE
                    '\u001b' -> escape = Escape.OSC_END
                }
                Escape.OSC_END -> escape = if (ch == '\\') Escape.NONE else Escape.OSC
                Escape.NONE -> when (ch) {
                    '\u001b' -> escape = Escape.START
                    '\r' -> cursor = lineStart
                    '\b' -> cursor = maxOf(lineStart, cursor - 1)
                    '\n' -> {
                        text.append('\n')
                        cursor = text.length
                        lineStart = cursor
                    }
                    else -> if (ch == '\t' || !ch.isISOControl()) {
                        if (cursor < text.length) text.setCharAt(cursor, ch) else text.append(ch)
                        cursor++
                    }
                }
            }
        }
        val excess = text.length - 32_768
        if (excess > 0) {
            text.delete(0, excess)
            cursor = maxOf(0, cursor - excess)
            lineStart = maxOf(0, lineStart - excess)
        }
        return text.toString()
    }

    private enum class Escape { NONE, START, CSI, OSC, OSC_END }
}
