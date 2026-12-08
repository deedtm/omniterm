package io.github.deedtm.omniterm.domain.engine

import io.github.deedtm.omniterm.domain.model.TelegramRawMessage
import io.github.deedtm.omniterm.domain.model.TelegramSyncDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Deterministic 0-token Stage-1 flood filter for Telegram study chats & forum topics.
 * Drops chatter/reactions/memes while keeping announcements, deadlines, URLs, room/schedule changes,
 * scores, pinned posts, and substantive explanations before calling the LLM.
 */
object TelegramFloodFilter {

    private val urlRegex = Regex("""https?://\S+|t\.me/\S+|docs\.google\.com/\S+|github\.com/\S+""", RegexOption.IGNORE_CASE)
    private val dateOrTimeRegex = Regex("""\b\d{1,2}[./]\d{1,2}\b|\b\d{1,2}:\d{2}\b""")
    private val scoreRegex = Regex("""\b\d{1,3}\s*(?:/|из)\s*\d{1,3}\b|[+-]\s*\d+\s*(?:балл|задач|б\b)""", RegexOption.IGNORE_CASE)
    private val dateFormatter = DateTimeFormatter.ofPattern("dd.MM")

    private val pureNoiseTokens = setOf(
        "ок", "окей", "ok", "okay", "да", "нет", "не", "ага", "угу", "спс", "спасибо", "пасиб",
        "thx", "thanks", "ty", "лол", "lol", "кек", "ахах", "ахаха", "хах", "хаха", "жиза",
        "пон", "понял", "понятно", "ясно", "хз", "го", "плюс", "+", "++", "+++", "-", "?", "??",
        "!", "!!", "ладно", "лан", "норм", "имба", "база", "кринж", "рип", "rip", "gg", "гг",
        "привет", "ку", "здарова", "всем привет", "доброе утро", "спокойной ночи", "пока",
    )

    private val studyKeywords = listOf(
        "дз", "домаш", "лаб", "лаборатор", "кр", "к/р", "контрольн", "коллокв", "тест", "квиз", "quiz",
        "экз", "экзамен", "зачет", "зачёт", "пересдач", "дедлайн", "deadline", "сдач", "сдать", "срок",
        "балл", "оценк", "ведомост", "таблиц", "табличк", "результат", "рейтинг", "автомат", "порог",
        "допуск", "барьер", "штраф", "бонус", "доп", "консультац", "аудитор", "кабинет", "корпус",
        "перенос", "перенес", "отмен", "дистант", "онлайн", "zoom", "зум", "ссылк", "репозитор",
        "лекци", "практик", "семинар", "пара", "пары", "расписан", "материал", "слайд", "конспект",
        "вариант", "билет", "вопрос", "тем", "услови", "задач", "задани", "форма", "регистрац",
        "завтра", "послезавтра", "сегодня", "понедельник", "вторник", "сред", "четверг", "пятниц", "суббот",
        "hw", "lab", "exam", "midterm", "grade", "sheet", "repo", "lecture", "slides",
    )

    fun isImportant(message: TelegramRawMessage): Boolean {
        val text = message.text.trim()
        if (text.isEmpty()) return false
        // Admin/teacher messages are NEVER dropped regardless of length (even short "да"/"ок" replies).
        if (message.isFromAdmin) return true
        if (message.isPinned) return true

        val normalized = text.lowercase()
            .replace(Regex("""[\p{Punct}]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (normalized.isEmpty()) return false
        if (normalized in pureNoiseTokens) return false

        if (urlRegex.containsMatchIn(text)) return true
        if (dateOrTimeRegex.containsMatchIn(text)) return true
        if (scoreRegex.containsMatchIn(text)) return true

        if (text.length >= 10 && studyKeywords.any { kw -> normalized.contains(kw) }) {
            return true
        }

        val wordCount = normalized.split(' ').count { it.length >= 2 }
        if (text.length >= 90 && wordCount >= 12) return true

        return false
    }

    fun filterAndBuildDigest(
        messages: List<TelegramRawMessage>,
        folderTitle: String,
        chatsScanned: Int,
        topicsScanned: Int,
        maxDigestChars: Int = 8_500,
        subjectHeaderByStreamKey: Map<String, String> = emptyMap(),
    ): TelegramSyncDigest {
        val watermarks = linkedMapOf<String, Long>()
        for (m in messages) {
            val prev = watermarks[m.streamKey] ?: 0L
            if (m.messageId > prev) {
                watermarks[m.streamKey] = m.messageId
            }
        }

        // Preserve every admin message (dedup by messageId for admins so short replies like "да" on different threads stay intact)
        val kept = messages
            .filter { isImportant(it) }
            .distinctBy { msg ->
                if (msg.isFromAdmin) {
                    "${msg.streamKey}:admin:${msg.messageId}"
                } else {
                    "${msg.streamKey}:${msg.text.trim().lowercase().take(120)}"
                }
            }
            .sortedWith(
                compareByDescending<TelegramRawMessage> { it.isFromAdmin }
                    .thenByDescending { it.isPinned }
                    .thenByDescending { urlRegex.containsMatchIn(it.text) }
                    .thenByDescending { it.epochSec },
            )

        if (kept.isEmpty()) {
            return TelegramSyncDigest(
                folderTitle = folderTitle,
                chatsScanned = chatsScanned,
                topicsScanned = topicsScanned,
                rawMessagesScanned = messages.size,
                keptMessagesCount = 0,
                formattedDigest = "",
                watermarkUpdates = watermarks,
            )
        }

        val zone = ZoneId.systemDefault()
        val grouped = kept.groupBy { msg ->
            val base = if (!msg.topicTitle.isNullOrBlank()) {
                "${msg.chatTitle} / Топик: ${msg.topicTitle}"
            } else {
                msg.chatTitle
            }
            val bindingHint = subjectHeaderByStreamKey[msg.streamKey]
            if (!bindingHint.isNullOrBlank()) "$base [$bindingHint]" else base
        }

        val sb = StringBuilder()
        sb.appendLine("Источник: Telegram-папка «$folderTitle» (проверено чатов: $chatsScanned, топиков: $topicsScanned).")
        sb.appendLine("Приоритет источников в чатах: сообщения [АДМИН/ПРЕПОД] — авторитетные (преподаватели/администраторы); сообщения [студент] и ветки reply — лишь контекст вопросов.")
        sb.appendLine()

        var includedCount = 0
        outer@ for ((header, groupMsgs) in grouped) {
            val sectionHeader = "=== $header ===\n"
            if (sb.length + sectionHeader.length >= maxDigestChars) break
            sb.append(sectionHeader)
            // Inside each chat/topic, prioritize admin messages first if truncating, ordered chronologically
            val adminMsgs = groupMsgs.filter { it.isFromAdmin }.sortedBy { it.epochSec }
            val studentMsgs = groupMsgs.filter { !it.isFromAdmin }.sortedBy { it.epochSec }
            val ordered = adminMsgs + studentMsgs
            for (msg in ordered) {
                val dateTag = runCatching {
                    Instant.ofEpochSecond(msg.epochSec.toLong()).atZone(zone).format(dateFormatter)
                }.getOrDefault("")
                val roleTag = if (msg.isFromAdmin) {
                    val custom = msg.authorRole.trim().take(28)
                    if (custom.isNotEmpty()) "[АДМИН/ПРЕПОД: $custom] " else "[АДМИН/ПРЕПОД] "
                } else {
                    "[студент] "
                }
                val pinTag = if (msg.isPinned) "[ЗАКРЕП] " else ""
                val cleanBody = msg.text.trim()
                    .replace(Regex("""\n{3,}"""), "\n\n")
                    .take(650)

                val block = buildString {
                    if (msg.replyChain.isNotEmpty()) {
                        append("[$dateTag] $roleTag${pinTag}Ветка ответа:\n")
                        msg.replyChain.forEach { parent ->
                            val pRole = if (parent.isFromAdmin) {
                                val pc = parent.authorRole.trim().take(24)
                                if (pc.isNotEmpty()) "админ: $pc" else "админ"
                            } else {
                                "студент"
                            }
                            val pText = parent.text.trim().replace(Regex("""\s+"""), " ").take(280)
                            append("  ↳ [контекст · $pRole]: $pText\n")
                        }
                        append("  ⇒ $roleTag$cleanBody\n")
                    } else {
                        append("[$dateTag] $roleTag$pinTag$cleanBody\n")
                    }
                }
                if (sb.length + block.length > maxDigestChars) {
                    break@outer
                }
                sb.append(block)
                includedCount++
            }
            sb.append('\n')
        }

        return TelegramSyncDigest(
            folderTitle = folderTitle,
            chatsScanned = chatsScanned,
            topicsScanned = topicsScanned,
            rawMessagesScanned = messages.size,
            keptMessagesCount = includedCount,
            formattedDigest = sb.toString().trim(),
            watermarkUpdates = watermarks,
        )
    }
}
