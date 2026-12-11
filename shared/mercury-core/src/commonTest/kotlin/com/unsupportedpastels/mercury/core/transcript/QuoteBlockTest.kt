package com.unsupportedpastels.mercury.core.transcript

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class QuoteBlockTest {
    @Test
    fun a_whole_quote_keeps_every_line_prefixed_once() {
        val quote = QuoteBlock.format(QuoteReference("첫 줄\n둘째 줄"))

        assertEquals("> 첫 줄\n> 둘째 줄", quote)
    }

    @Test
    fun a_picked_stretch_is_named_after_the_message() {
        val text = "재연결이 계속 걸립니다. 앱에서 끊었는데도 다시 붙어요."
        val start = text.indexOf("앱에서")

        val quote = QuoteBlock.format(QuoteReference(text, start, text.length))

        assertTrue(quote.startsWith("> 재연결이 계속 걸립니다."))
        assertTrue(quote.endsWith("[인용된 부분] 앱에서 끊었는데도 다시 붙어요."))
    }

    @Test
    fun a_long_message_is_cut_and_says_so() {
        val long = (1..400).joinToString(" ") { "문장$it" }

        val quote = QuoteBlock.format(QuoteReference(long))

        assertTrue(quote.contains("(메시지가 길어 일부만 인용)"))
        assertTrue(quote.length < QuoteBlock.MaxWholeCharacters * 2)
    }

    @Test
    fun a_long_message_keeps_the_paragraph_the_pick_sits_in() {
        val first = "앞 문단입니다."
        val picked = "표시한 문단입니다."
        val tail = (1..400).joinToString(" ") { "뒤$it" }
        val text = "$first\n\n$picked\n\n$tail"
        val start = text.indexOf(picked)

        val quote = QuoteBlock.format(QuoteReference(text, start, start + picked.length))

        assertTrue(quote.contains("> $picked"))
        assertTrue(quote.contains("[인용된 부분] $picked"))
    }
}
