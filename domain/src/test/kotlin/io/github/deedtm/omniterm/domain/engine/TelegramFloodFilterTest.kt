package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.domain.model.TelegramRawMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelegramFloodFilterTest {

    @Test
    fun `drops short chatter and memes while keeping urls dates keywords and pins`() {
        val noise = listOf("ок", "спс", "лол", "+", "жиза", "привет", "   ")
        noise.forEachIndexed { idx, txt ->
            assertFalse(
                "Expected noise '$txt' to be filtered out",
                TelegramFloodFilter.isImportant(
                    TelegramRawMessage(
                        chatId = 1L,
                        chatTitle = "Поток",
                        messageId = idx.toLong() + 1,
                        epochSec = 1_750_000_000,
                        text = txt,
                    ),
                ),
            )
        }

        val important = listOf(
            TelegramRawMessage(1L, "Поток", null, null, 10L, 1_750_000_000, "Ссылка на таблицу: https://docs.google.com/spreadsheets/d/abc123"),
            TelegramRawMessage(1L, "Поток", null, null, 11L, 1_750_000_000, "Перенос пары в аудиторию 405 завтра в 13:30"),
            TelegramRawMessage(1L, "Поток", null, null, 12L, 1_750_000_000, "КР-2 18.05, сдача до 23:59"),
            TelegramRawMessage(1L, "Поток", null, null, 13L, 1_750_000_000, "Важное", isPinned = true),
            TelegramRawMessage(1L, "Поток", null, null, 14L, 1_750_000_000, "+5 баллов за устный ответ"),
        )
        important.forEach { msg ->
            assertTrue("Expected '${msg.text}' to be kept", TelegramFloodFilter.isImportant(msg))
        }
    }

    @Test
    fun `groups forum topics and tracks watermarks even for filtered messages`() {
        val messages = listOf(
            TelegramRawMessage(
                chatId = 100L,
                chatTitle = "Учебный форум",
                topicId = 7,
                topicTitle = "Анализ",
                messageId = 500L,
                epochSec = 1_750_000_100,
                text = "Дедлайн по ДЗ-4 перенесён на 22.05",
            ),
            TelegramRawMessage(
                chatId = 100L,
                chatTitle = "Учебный форум",
                topicId = 7,
                topicTitle = "Анализ",
                messageId = 505L,
                epochSec = 1_750_000_200,
                text = "ок",
            ),
            TelegramRawMessage(
                chatId = 100L,
                chatTitle = "Учебный форум",
                topicId = 12,
                topicTitle = "Объявления",
                messageId = 601L,
                epochSec = 1_750_000_300,
                text = "Консультации по пятницам в 17:00 в ауд. 302",
            ),
        )

        val digest = TelegramFloodFilter.filterAndBuildDigest(
            messages = messages,
            folderTitle = "Учёба",
            chatsScanned = 1,
            topicsScanned = 2,
        )

        assertEquals(3, digest.rawMessagesScanned)
        assertEquals(2, digest.keptMessagesCount)
        assertEquals(505L, digest.watermarkUpdates["100:7"])
        assertEquals(601L, digest.watermarkUpdates["100:12"])
        assertTrue(digest.formattedDigest.contains("Учебный форум / Топик: Анализ"))
        assertTrue(digest.formattedDigest.contains("Учебный форум / Топик: Объявления"))
        assertFalse(digest.formattedDigest.contains("\nok\n"))
    }

    @Test
    fun `keeps short admin messages unconditionally with full reply chain and prioritizes over students`() {
        val adminReply = TelegramRawMessage(
            chatId = 200L,
            chatTitle = "Курс Алгоритмы",
            messageId = 900L,
            epochSec = 1_750_000_500,
            text = "Да",
            isFromAdmin = true,
            authorRole = "Преподаватель",
            replyChain = listOf(
                io.github.deedtm.omniterm.domain.model.TelegramReplyContext(
                    messageId = 890L,
                    epochSec = 1_750_000_100,
                    text = "Дедлайн по 3-й лабе реально сдвинули до пятницы?",
                    isFromAdmin = false,
                ),
                io.github.deedtm.omniterm.domain.model.TelegramReplyContext(
                    messageId = 895L,
                    epochSec = 1_750_000_300,
                    text = "И без штрафа за опоздание?",
                    isFromAdmin = false,
                ),
            ),
        )
        val studentMsg = TelegramRawMessage(
            chatId = 200L,
            chatTitle = "Курс Алгоритмы",
            messageId = 901L,
            epochSec = 1_750_000_600,
            text = "Кто знает, завтра будет контрольная или нет?",
            isFromAdmin = false,
        )

        assertTrue(TelegramFloodFilter.isImportant(adminReply))
        val digest = TelegramFloodFilter.filterAndBuildDigest(
            messages = listOf(studentMsg, adminReply),
            folderTitle = "Учёба",
            chatsScanned = 1,
            topicsScanned = 0,
        )

        assertEquals(2, digest.keptMessagesCount)
        assertTrue(digest.formattedDigest.contains("[АДМИН/ПРЕПОД: Преподаватель]"))
        assertTrue(digest.formattedDigest.contains("Дедлайн по 3-й лабе реально сдвинули"))
        assertTrue(digest.formattedDigest.contains("И без штрафа за опоздание?"))
        assertTrue(digest.formattedDigest.contains("⇒ [АДМИН/ПРЕПОД: Преподаватель] Да"))
        val adminPos = digest.formattedDigest.indexOf("[АДМИН/ПРЕПОД: Преподаватель]")
        val studentPos = digest.formattedDigest.indexOf("[студент] Кто знает")
        assertTrue("Expected admin message before student message", adminPos in 0 until studentPos)
    }
}
