package com.example.data

enum class MdCategory(val label: String, val shortDesc: String) {
    GENERAL("Executive", "General guidance & quick answers"),
    BUSINESS("Business", "Strategy, SOPs, proposals, pricing"),
    WRITING("Writing", "Emails, letters, copy, social drafts"),
    ANALYSIS("Analysis", "Comparisons, pros & cons, calculations"),
    CODING("Coding", "Write, debug & improve code"),
    LEARNING("Learning", "Clear explanations at your level"),
    PRODUCTIVITY("Productivity", "Checklists, schedules & next steps"),
    TRANSLATION("Translate", "English, Gujarati & Hindi rewriting");

    companion object {
        fun fromRaw(raw: String?): MdCategory =
            entries.firstOrNull { it.name == raw } ?: GENERAL
    }
}

enum class MdLanguageStyle(val label: String, val hint: String) {
    AUTO("Auto-detect", "Matches your message language automatically"),
    ENGLISH("English", "Clear, simple professional English"),
    GUJARATI("ગુજરાતી", "Gujarati script with English technical terms"),
    GUJLISH("Gujlish", "Roman Gujarati with English technical terms"),
    HINDI("हिन्दी", "Hindi / Hinglish with English technical terms"),
    HINGLISH("Hinglish", "Natural Roman Hindi with English terms");

    companion object {
        fun fromRaw(raw: String?): MdLanguageStyle =
            entries.firstOrNull { it.name == raw } ?: AUTO
    }
}

data class ExecutiveProfile(
    val displayName: String = "",
    val businessName: String = "",
    val goals: String = "",
    val preferences: String = "",
    val languageStyle: String = MdLanguageStyle.AUTO.name,
    val updatedAtMillis: Long = 0L
) {
    val resolvedLanguageStyle: MdLanguageStyle
        get() = MdLanguageStyle.fromRaw(languageStyle)

    val hasAnyContext: Boolean
        get() = displayName.isNotBlank() ||
            businessName.isNotBlank() ||
            goals.isNotBlank() ||
            preferences.isNotBlank()
}

data class Conversation(
    val id: String = "",
    val title: String = "",
    val category: String = MdCategory.GENERAL.name,
    val lastPreview: String = "",
    val messageCount: Long = 0L,
    val pinned: Boolean = false,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
) {
    val resolvedCategory: MdCategory
        get() = MdCategory.fromRaw(category)
}

data class ChatMessage(
    val id: String = "",
    val conversationId: String = "",
    val role: String = "user",
    val content: String = "",
    val hasImageAttachment: Boolean = false,
    val createdAtMillis: Long = 0L
) {
    val isUserMessage: Boolean
        get() = role == "user"
}

data class SavedDraft(
    val id: String = "",
    val title: String = "",
    val category: String = MdCategory.GENERAL.name,
    val content: String = "",
    val sourceConversationId: String = "",
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
) {
    val resolvedCategory: MdCategory
        get() = MdCategory.fromRaw(category)
}

data class ExecutiveStarter(
    val title: String,
    val subtitle: String,
    val category: MdCategory,
    val languageBadge: String,
    val prompt: String
)

object MdExecutiveStarters {
    val items: List<ExecutiveStarter> = listOf(
        ExecutiveStarter(
            title = "Payment Reminder Email",
            subtitle = "Polite yet firm overdue follow-up + WhatsApp draft",
            category = MdCategory.WRITING,
            languageBadge = "Gujlish",
            prompt = "Mane client ne payment reminder email lakhi aapo, 15 divas late chhe."
        ),
        ExecutiveStarter(
            title = "Platform Comparison Matrix",
            subtitle = "Cost, setup, payments & scalability table",
            category = MdCategory.ANALYSIS,
            languageBadge = "English",
            prompt = "Compare Shopify vs WooCommerce for a small clothing brand in India."
        ),
        ExecutiveStarter(
            title = "Client Proposal & Pricing",
            subtitle = "Structured 3-tier scope, timeline & next steps",
            category = MdCategory.BUSINESS,
            languageBadge = "English",
            prompt = "Draft a 3-tier monthly retainer proposal for managing social media and performance ads for a mid-size retail business, including deliverables, pricing structure, and next steps."
        ),
        ExecutiveStarter(
            title = "Meeting Agenda & Action Plan",
            subtitle = "Quarterly review structure in Hinglish",
            category = MdCategory.PRODUCTIVITY,
            languageBadge = "Hinglish",
            prompt = "Kal sales team ke saath 45-minute Q2 review meeting hai. Ek crisp agenda, key metrics checklist aur action-item tracker bana do."
        ),
        ExecutiveStarter(
            title = "Translate & Refine Tone",
            subtitle = "Gujarati to executive English with nuance intact",
            category = MdCategory.TRANSLATION,
            languageBadge = "ગુજરાતી",
            prompt = "આ મેસેજને પ્રોફેશનલ English email માં translate કરી આપો: 'અમારી નવી પ્રોડક્ટ લાઇન આવતા સોમવારથી ડિસ્પેચ માટે તૈયાર છે. કૃપા કરીને તમારો અંતિમ ઓર્ડર શુક્રવાર સાંજ સુધીમાં કન્ફર્મ કરો.'"
        ),
        ExecutiveStarter(
            title = "Debug & Refactor Code",
            subtitle = "Clean, runnable code with brief comments",
            category = MdCategory.CODING,
            languageBadge = "English",
            prompt = "Write a clean Python script that reads an invoices CSV, flags invoices overdue by more than 15 days, and outputs a summary table grouped by client."
        )
    )
}
