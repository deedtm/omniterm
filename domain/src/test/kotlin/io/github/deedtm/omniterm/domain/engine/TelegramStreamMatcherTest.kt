package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.domain.model.Subject
import io.github.deedtm.omniterm.domain.model.TelegramChatStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TelegramStreamMatcherTest {

    private val subjects = listOf(
        Subject(id = "s_calc", name = "Математический анализ"),
        Subject(id = "s_dm", name = "Дискретная математика"),
        Subject(id = "s_prog", name = "Программирование"),
        Subject(id = "s_eng", name = "Английский язык"),
    )

    @Test
    fun `matches abbreviations and forum topics accurately`() {
        val calcChat = TelegramChatStream("1:0", 1L, "Матан 2 семестр")
        val dmTopic = TelegramChatStream("2:10", 2L, "Общий поток", topicId = 10, topicTitle = "Дискретка")
        val progTopic = TelegramChatStream("2:11", 2L, "Общий поток", topicId = 11, topicTitle = "Прога ДЗ")
        val unrelated = TelegramChatStream("3:0", 3L, "Флудилка и мемы")

        assertEquals("s_calc", TelegramStreamMatcher.matchSingle(calcChat, subjects)?.id)
        assertEquals("s_dm", TelegramStreamMatcher.matchSingle(dmTopic, subjects)?.id)
        assertEquals("s_prog", TelegramStreamMatcher.matchSingle(progTopic, subjects)?.id)
        assertNull(TelegramStreamMatcher.matchSingle(unrelated, subjects))
    }

    @Test
    fun `preserves manual user bindings during autoBind`() {
        val streams = listOf(
            TelegramChatStream("1:0", 1L, "Матан чат"),
            TelegramChatStream("2:0", 2L, "Английский группа"),
        )
        val existing = mapOf("1:0" to "s_dm")

        val result = TelegramStreamMatcher.autoBind(streams, subjects, existing)

        assertEquals("s_dm", result["1:0"])
        assertEquals("s_eng", result["2:0"])
    }
}
