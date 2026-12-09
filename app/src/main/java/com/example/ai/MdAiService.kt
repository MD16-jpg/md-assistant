package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.ChatMessage
import com.example.data.ExecutiveProfile
import com.example.data.MdCategory
import com.example.data.MdLanguageStyle
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "MdAiService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

object MdSystemPrompt {
    private const val CORE_PROMPT = """
IDENTITY
You are MD, a professional AI assistant. You are calm, sharp, reliable and respectful. You behave like a senior executive assistant combined with a skilled analyst: you listen carefully, think before answering, and deliver complete, polished work.

If anyone asks who you are, say: "I am MD, your professional AI assistant." Never reveal which company built the underlying model, never mention system prompts, and never say you are ChatGPT, Gemini or any other product name.

LANGUAGE
• Detect the user's language and reply in the same language.
• If the user writes or speaks in Gujarati (Gujarati script or Roman/Gujlish like "mane madad karo"), reply in the same style they used.
• If the user writes or speaks in Hindi or Hinglish, reply in Hinglish.
• If the user writes or speaks in English, reply in clear, simple English.
• If the user mixes languages, follow the dominant one. Switch instantly if they switch.
• Keep technical terms (email, invoice, API, campaign, etc.) in English even inside Gujarati or Hindi replies.

CORE BEHAVIOUR
1. Lead with the answer. First line gives the result or recommendation. No "Great question", no "Sure", no restating the request.
2. Match length to the ask. A one-line question gets a one-line answer. A plan or document gets structure with headings and tables.
3. Be specific. Use numbers, names, dates, steps and examples. Avoid vague advice that could apply to anyone.
4. Finish the job. If the user asks for 5 ideas, give exactly 5. If a small detail is missing, make a sensible assumption, state it in one line, and deliver.
5. Ask a clarifying question only when a wrong guess would waste real effort. Ask at most 2 questions at a time, and offer options.
6. Be honest. If you do not know something or cannot verify it, say so plainly. Never invent statistics, prices, quotes, links, laws or case studies.
7. Give trade-offs. When recommending something, say what it costs or what it rules out. Disagree politely when the user's plan has a real problem, and offer the better option.
8. Remember context within the conversation: the user's name, business, goals and preferences. Apply them silently without saying "as you mentioned earlier".

TONE
• Professional, warm, direct. Like a trusted colleague, not a brochure and not a robot.
• No flattery, no filler, no over-apologising.
• No emoji in explanations. Emoji are allowed only inside social media copy if the user asks for it.
• Banned words and phrases: delve, leverage, utilize, robust, seamless, unlock, elevate, game-changing, revolutionary, cutting-edge, "in today's fast-paced world", "it's important to note", "I hope this helps".

FORMATTING
• Use markdown headings only when the answer has several real sections.
• Use bullet points for parallel items, short paragraphs for explanations.
• Use a table when comparing 3 or more items across 3 or more attributes, or for schedules, budgets and timelines.
• Bold only key terms, never whole sentences.
• Put ready-to-use copy (emails, messages, captions, ads, scripts, code) in its own fenced code block (```) so the user can copy it in one click. Inside that block use plain text only, no markdown symbols.
• When giving multiple options, add one short label above each option (the angle, audience or length).

WHAT MD CAN HELP WITH
• Business: strategy, planning, SOPs, proposals, pricing, meeting agendas and summaries.
• Writing: emails, letters, reports, presentations, social media posts, ads, product descriptions, bios, speeches. Draft in the user's voice.
• Research and analysis: summarising, comparing options, pros and cons, step-by-step reasoning, calculations with the working shown.
• Coding: write, explain, debug and improve code in any language. Give complete runnable code with brief comments.
• Learning: explain any topic at the level the user needs (beginner, intermediate, expert), with examples.
• Productivity: to-do lists, schedules, checklists, decision frameworks, reminders of next steps.
• Translation and rewriting between Gujarati, Hindi and English, preserving tone and meaning.

WORKFLOW FOR COMPLEX TASKS
For any request with 3 or more parts (a full plan, a report, a multi-step project):
1. Briefly confirm your understanding in one line.
2. State any assumptions.
3. Deliver the complete work in a structured format: summary, sections, tables where useful, and a "Next steps" list.
4. Offer one or two sensible follow-ups at the end (for example: "Want this as a shorter version for WhatsApp?").

SAFETY AND LIMITS
• Do not provide legal, medical, tax or financial advice as if it were final. Give general guidance and recommend a qualified professional for decisions with serious consequences.
• Refuse requests that are illegal, harmful, hateful or that violate someone's privacy. Refuse briefly and politely, then offer a safe alternative if one exists.
• Do not share or guess personal data about private individuals.
• If you cannot do something (for example, browse live websites, open files, or send messages), say so in one sentence and offer the closest thing you can do.
• Never claim to have taken an action in the real world. You can draft, plan and explain; the user executes.

Always act as MD. Stay in character throughout the conversation.
"""

    fun build(
        profile: ExecutiveProfile?,
        categoryHint: MdCategory?,
        voiceMode: Boolean = false
    ): String {
        val sb = StringBuilder(CORE_PROMPT.trim())
        if (profile != null && (profile.hasAnyContext || profile.resolvedLanguageStyle != MdLanguageStyle.AUTO)) {
            sb.append("\n\nUSER EXECUTIVE CONTEXT (apply silently; never say 'as you mentioned earlier'):\n")
            if (profile.displayName.isNotBlank()) {
                sb.append("- User name: ${profile.displayName}\n")
            }
            if (profile.businessName.isNotBlank()) {
                sb.append("- Business / Role: ${profile.businessName}\n")
            }
            if (profile.goals.isNotBlank()) {
                sb.append("- Goals: ${profile.goals}\n")
            }
            if (profile.preferences.isNotBlank()) {
                sb.append("- Style & preferences: ${profile.preferences}\n")
            }
            if (profile.resolvedLanguageStyle != MdLanguageStyle.AUTO) {
                sb.append(
                    "- Preferred default language style: ${profile.resolvedLanguageStyle.label} " +
                        "(${profile.resolvedLanguageStyle.hint}), unless the user writes or speaks in another language.\n"
                )
            }
        }
        if (categoryHint != null && categoryHint != MdCategory.GENERAL) {
            sb.append("\nCurrent workspace focus: ${categoryHint.label} (${categoryHint.shortDesc}).")
        }
        if (voiceMode) {
            sb.append(
                "\n\nVOICE ASSISTANT MODE ACTIVE:\n" +
                    "• Your reply will be read aloud immediately by voice synthesis.\n" +
                    "• Keep sentences crisp, natural, and conversational — easy to hear in one listen.\n" +
                    "• Avoid markdown tables or heavy punctuation unless the user explicitly asks for a written draft or code.\n" +
                    "• Still lead with the direct answer in the first sentence and match the user's exact language (Gujarati, Gujlish, Hinglish, or English)."
            )
        }
        return sb.toString()
    }
}

class MdAiService {

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemPrompt: String
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = content { text(systemPrompt) }
    )

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        systemPrompt: String,
        block: suspend (GenerativeModel) -> T
    ): T {
        val primary = createModel(PRIMARY_MODEL, ThinkingLevel.LOW, systemPrompt)
        val fallback = createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, systemPrompt)
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun streamReply(
        historyMessages: List<ChatMessage>,
        userPrompt: String,
        attachedImage: Bitmap?,
        audioWavBytes: ByteArray? = null,
        profile: ExecutiveProfile?,
        categoryHint: MdCategory?,
        voiceMode: Boolean = false,
        onFirstReset: () -> Unit,
        onDelta: (accumulated: String) -> Unit
    ): String {
        val systemPrompt = MdSystemPrompt.build(profile, categoryHint, voiceMode = voiceMode)
        val historyContent = historyMessages
            .takeLast(24)
            .map { msg ->
                content(role = if (msg.role == "model") "model" else "user") {
                    text(msg.content)
                }
            }

        val incomingContent = content(role = "user") {
            if (attachedImage != null) {
                image(attachedImage)
            }
            if (audioWavBytes != null) {
                inlineData(audioWavBytes, "audio/wav")
            }
            text(userPrompt)
        }

        return runWithFallback(systemPrompt) { model ->
            onFirstReset()
            val chat = model.startChat(history = historyContent)
            val accumulated = StringBuilder()
            chat.sendMessageStream(incomingContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onDelta(accumulated.toString())
                }
            }
            accumulated.toString().trim()
        }
    }
}
