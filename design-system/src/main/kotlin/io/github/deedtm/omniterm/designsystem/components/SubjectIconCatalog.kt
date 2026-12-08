package io.github.deedtm.omniterm.designsystem.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Biotech
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Engineering
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.HistoryEdu
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.deedtm.omniterm.domain.model.Subject

data class SubjectIconOption(
    val key: String,
    val labelRu: String,
    val icon: ImageVector,
    val keywords: List<String>,
)

object SubjectIconCatalog {

    val options: List<SubjectIconOption> = listOf(
        SubjectIconOption(
            key = "math",
            labelRu = "Математика",
            icon = Icons.Outlined.Functions,
            keywords = listOf("матан", "матем", "алгебр", "геометр", "дискрет", "линал", "линейн", "диффур", "анализ", "теорвер", "вероятн", "статист", "логик", "math", "calc", "algebra"),
        ),
        SubjectIconOption(
            key = "code",
            labelRu = "Код / ИТ",
            icon = Icons.Outlined.Code,
            keywords = listOf("прог", "алгоритм", "структур", "c++", "java", "python", "kotlin", "rust", "веб", "web", "информат", "софт", "разраб", "code", "cs", "ооп", "функционал", "парадигм"),
        ),
        SubjectIconOption(
            key = "hardware",
            labelRu = "Железо / ОС",
            icon = Icons.Outlined.Memory,
            keywords = listOf("архитектур", "эвм", "операцион", "ос ", "сети", "сеть", "микроконтрол", "схемотех", "электрон", "ассембл", "компьютерн", "hardware", "network", "system"),
        ),
        SubjectIconOption(
            key = "database",
            labelRu = "Данные / БД",
            icon = Icons.Outlined.Storage,
            keywords = listOf("баз", "бд", "sql", "data", "хранилищ", "аналитик", "таблиц"),
        ),
        SubjectIconOption(
            key = "ai",
            labelRu = "ИИ / Психол.",
            icon = Icons.Outlined.Psychology,
            keywords = listOf("машинн", "нейро", "интеллект", "ml", "ai", "психолог", "когнитив"),
        ),
        SubjectIconOption(
            key = "physics",
            labelRu = "Физика",
            icon = Icons.Outlined.Science,
            keywords = listOf("физик", "механик", "оптик", "квант", "термодин", "электр", "астроном", "physics"),
        ),
        SubjectIconOption(
            key = "chemistry",
            labelRu = "Химия / Био",
            icon = Icons.Outlined.Biotech,
            keywords = listOf("хими", "биолог", "генетик", "медиц", "анатом", "органик", "chem", "bio"),
        ),
        SubjectIconOption(
            key = "language",
            labelRu = "Языки",
            icon = Icons.Outlined.Translate,
            keywords = listOf("англ", "english", "немец", "франц", "китай", "русск", "язык", "лингв", "перевод", "речь", "коммуникац"),
        ),
        SubjectIconOption(
            key = "history",
            labelRu = "История / Фил.",
            icon = Icons.Outlined.HistoryEdu,
            keywords = listOf("истор", "философ", "культур", "общество", "социолог", "политолог", "history"),
        ),
        SubjectIconOption(
            key = "economics",
            labelRu = "Экономика",
            icon = Icons.Outlined.AccountBalance,
            keywords = listOf("эконом", "финанс", "менеджмент", "маркетинг", "бухуч", "бизнес", "предприним", "econ"),
        ),
        SubjectIconOption(
            key = "law",
            labelRu = "Право",
            icon = Icons.Outlined.Gavel,
            keywords = listOf("прав", "юрис", "закон", "конституц", "law"),
        ),
        SubjectIconOption(
            key = "sports",
            labelRu = "Спорт / БЖД",
            icon = Icons.Outlined.FitnessCenter,
            keywords = listOf("физр", "физкульт", "физическая", "спорт", "бжд", "безопасност", "здоров", "pe", "sport"),
        ),
        SubjectIconOption(
            key = "design",
            labelRu = "Дизайн / Граф.",
            icon = Icons.Outlined.Palette,
            keywords = listOf("дизайн", "график", "черчен", "искусств", "рисун", "3d", "ui", "ux", "design"),
        ),
        SubjectIconOption(
            key = "engineering",
            labelRu = "Инженерия",
            icon = Icons.Outlined.Engineering,
            keywords = listOf("инженер", "робот", "сопромат", "моделир", "мехатрон", "технолог", "сапр"),
        ),
        SubjectIconOption(
            key = "globe",
            labelRu = "Гео / Экол.",
            icon = Icons.Outlined.Public,
            keywords = listOf("географ", "эколог", "международ", "регион", "туризм"),
        ),
        SubjectIconOption(
            key = "music",
            labelRu = "Музыка",
            icon = Icons.Outlined.MusicNote,
            keywords = listOf("музык", "звук", "акустик", "вокал"),
        ),
        SubjectIconOption(
            key = "project",
            labelRu = "Проект / НИР",
            icon = Icons.Outlined.RocketLaunch,
            keywords = listOf("проект", "практик", "курсов", "диплом", "нир", "стажиров", "стартап"),
        ),
        SubjectIconOption(
            key = "book",
            labelRu = "Учёба",
            icon = Icons.AutoMirrored.Outlined.MenuBook,
            keywords = listOf("литератур", "чтен", "введен", "семинар", "курс"),
        ),
    )

    fun byKey(key: String?): SubjectIconOption? {
        val clean = key?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return options.firstOrNull { it.key == clean }
    }

    fun resolveIcon(subject: Subject): ImageVector {
        byKey(subject.rules.iconKey)?.let { return it.icon }
        val corpus = buildString {
            append(subject.name.lowercase())
            append(' ')
            append(subject.rules.freeformNotes.lowercase())
            append(' ')
            append(subject.rules.blueprint?.gradingSummary.orEmpty().lowercase())
        }
        return resolveFromText(corpus)
    }

    fun resolveFromText(text: String): ImageVector {
        val low = text.lowercase()
        val matched = options.firstOrNull { opt ->
            opt.key != "book" && opt.keywords.any { kw -> low.contains(kw) }
        }
        return matched?.icon ?: Icons.AutoMirrored.Outlined.MenuBook
    }
}
