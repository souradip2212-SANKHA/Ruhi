package com.ruhi.assistant.brain

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

data class SpeechLanguage(val label: String, val tag: String?)

enum class AssistantIntentType {
    GREETING,
    HELP,
    TIME_QUERY,
    DATE_QUERY,
    REMINDER,
    ALARM,
    CALLER_ANNOUNCEMENT,
    WHATSAPP_NOTIFICATION,
    YOUTUBE,
    UNKNOWN
}

data class AssistantInterpretation(
    val type: AssistantIntentType,
    val summary: String,
    val requiresConfirmation: Boolean = false
)

/** Replaceable boundary between speech recognition and assistant actions. */
interface AssistantBrain {
    fun understand(transcript: String): AssistantInterpretation
}

/** Free, deterministic, on-device command router. It is not a generative AI. */
class OfflineAssistantBrain : AssistantBrain {
    override fun understand(transcript: String): AssistantInterpretation {
        val text = transcript.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        if (text.isBlank()) return AssistantInterpretation(
            AssistantIntentType.UNKNOWN,
            localized(responseLanguage(text), "I did not hear a command.", "কোনো কথা শুনতে পাইনি।", "मैं आपकी बात नहीं सुन पाया।")
        )

        val language = responseLanguage(text)
        return when {
            matches(text, ENGLISH_HELP, BENGALI_HELP, HINDI_HELP) ->
                AssistantInterpretation(AssistantIntentType.HELP, help(language))

            matches(text, ENGLISH_TIME, BENGALI_TIME, HINDI_TIME) ->
                tellTime(language)

            matches(text, ENGLISH_DATE, BENGALI_DATE, HINDI_DATE) ->
                tellDate(language)

            matches(text, ENGLISH_GREETING, BENGALI_GREETING, HINDI_GREETING) ->
                AssistantInterpretation(AssistantIntentType.GREETING, greeting(language))

            matches(text, ENGLISH_ALARM, BENGALI_ALARM, HINDI_ALARM) ->
                planned(AssistantIntentType.ALARM, language, "Alarm", "অ্যালার্ম", "अलार्म")

            matches(text, ENGLISH_REMINDER, BENGALI_REMINDER, HINDI_REMINDER) ->
                planned(AssistantIntentType.REMINDER, language, "Reminder", "রিমাইন্ডার", "रिमाइंडर")

            matches(text, ENGLISH_CALLER, BENGALI_CALLER, HINDI_CALLER) ->
                planned(AssistantIntentType.CALLER_ANNOUNCEMENT, language, "Caller announcement", "কলার ঘোষণা", "कॉलर की घोषणा")

            matches(text, ENGLISH_WHATSAPP, BENGALI_WHATSAPP, HINDI_WHATSAPP) ->
                planned(AssistantIntentType.WHATSAPP_NOTIFICATION, language, "WhatsApp notification reading", "হোয়াটসঅ্যাপ বিজ্ঞপ্তি পড়া", "व्हाट्सएप सूचना पढ़ना")

            matches(text, ENGLISH_YOUTUBE, BENGALI_YOUTUBE, HINDI_YOUTUBE) ->
                planned(AssistantIntentType.YOUTUBE, language, "YouTube search or playback", "ইউটিউব খোঁজা বা চালানো", "यूट्यूब खोज या प्लेबैक")

            else -> AssistantInterpretation(
                AssistantIntentType.UNKNOWN,
                localized(
                    language,
                    "I am not sure. Say help to hear what I can do offline.",
                    "আমি নিশ্চিত নই। অফলাইনে কী করতে পারি জানতে ‘সাহায্য’ বলুন।",
                    "मैं समझ नहीं पाया। ऑफलाइन मदद के लिए ‘मदद’ कहें।"
                )
            )
        }
    }

    private fun tellTime(language: ResponseLanguage): AssistantInterpretation {
        val locale = language.locale
        val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(ZonedDateTime.now())
        val summary = when (language) {
            ResponseLanguage.BENGALI -> "এখন সময় $time।"
            ResponseLanguage.HINDI -> "अभी समय $time है।"
            ResponseLanguage.ENGLISH -> "The time is $time."
        }
        return AssistantInterpretation(AssistantIntentType.TIME_QUERY, summary)
    }

    private fun tellDate(language: ResponseLanguage): AssistantInterpretation {
        val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
            .withLocale(language.locale).format(ZonedDateTime.now())
        val summary = when (language) {
            ResponseLanguage.BENGALI -> "আজ $date।"
            ResponseLanguage.HINDI -> "आज $date है।"
            ResponseLanguage.ENGLISH -> "Today is $date."
        }
        return AssistantInterpretation(AssistantIntentType.DATE_QUERY, summary)
    }

    private fun planned(
        type: AssistantIntentType,
        language: ResponseLanguage,
        englishName: String,
        bengaliName: String,
        hindiName: String
    ): AssistantInterpretation {
        val feature = when (language) {
            ResponseLanguage.BENGALI -> "$bengaliName এখনো চালু হয়নি; এটি ভবিষ্যতের পরিকল্পনা।"
            ResponseLanguage.HINDI -> "$hindiName अभी चालू नहीं है; यह भविष्य की योजना है।"
            ResponseLanguage.ENGLISH -> "$englishName is recognized, but the feature is not active yet."
        }
        return AssistantInterpretation(type, feature, requiresConfirmation = true)
    }

    private fun help(language: ResponseLanguage): String = when (language) {
        ResponseLanguage.BENGALI -> "এখন আমি শুভেচ্ছা, সময় ও তারিখ বলতে পারি। রিমাইন্ডার, অ্যালার্ম, কলার ঘোষণা, হোয়াটসঅ্যাপ ও ইউটিউব এখনো পরিকল্পনায় আছে।"
        ResponseLanguage.HINDI -> "अभी मैं अभिवादन, समय और तारीख बता सकता हूँ। रिमाइंडर, अलार्म, कॉलर घोषणा, व्हाट्सएप और यूट्यूब अभी योजना में हैं।"
        ResponseLanguage.ENGLISH -> "I can greet you and tell the local time or date. Reminders, alarms, caller announcements, WhatsApp, and YouTube are planned but not active."
    }

    private fun greeting(language: ResponseLanguage): String = when (language) {
        ResponseLanguage.BENGALI -> "নমস্কার! আমি রুমি। কীভাবে সাহায্য করতে পারি?"
        ResponseLanguage.HINDI -> "नमस्ते! मैं रूमी हूँ। मैं आपकी कैसे मदद करूँ?"
        ResponseLanguage.ENGLISH -> "Hello! I am Rumi. How can I help?"
    }

    private fun responseLanguage(text: String): ResponseLanguage = when {
        text.any { it in '\u0980'..'\u09FF' } -> ResponseLanguage.BENGALI
        text.any { it in '\u0900'..'\u097F' } -> ResponseLanguage.HINDI
        containsAny(text, "namaste", "kaisa", "kaise", "kya", "batao", "samay", "tarikh", "madad", "yaad dilao", "jagao") -> ResponseLanguage.HINDI
        else -> ResponseLanguage.ENGLISH
    }

    private fun matches(text: String, english: Set<String>, bengali: Set<String>, hindi: Set<String>): Boolean =
        english.any { hasPhrase(text, it) } || bengali.any(text::contains) || hindi.any(text::contains)

    private fun hasPhrase(text: String, phrase: String): Boolean =
        Regex("(?<![\\p{L}\\p{N}])${Regex.escape(phrase)}(?![\\p{L}\\p{N}])").containsMatchIn(text)

    private fun localized(language: ResponseLanguage, english: String, bengali: String, hindi: String): String =
        when (language) {
            ResponseLanguage.BENGALI -> bengali
            ResponseLanguage.HINDI -> hindi
            ResponseLanguage.ENGLISH -> english
        }

    private fun containsAny(text: String, vararg phrases: String): Boolean = phrases.any { hasPhrase(text, it) }

    private enum class ResponseLanguage(val locale: Locale) {
        ENGLISH(Locale.forLanguageTag("en-IN")),
        BENGALI(Locale.forLanguageTag("bn-IN")),
        HINDI(Locale.forLanguageTag("hi-IN"))
    }

    private companion object {
        val ENGLISH_HELP = setOf("help", "what can you do", "commands", "kya kar sakte ho", "madad")
        val BENGALI_HELP = setOf("সাহায্য", "কি করতে পারো", "কী করতে পারো", "কমান্ড")
        val HINDI_HELP = setOf("मदद", "क्या कर सकते हो", "कमांड")
        val ENGLISH_TIME = setOf("time", "what time is it", "tell me the time", "samay batao", "kitne baje", "time kya hua hai")
        val BENGALI_TIME = setOf("সময়", "কটা বাজে", "সময়")
        val HINDI_TIME = setOf("समय", "कितने बजे", "समय बताओ")
        val ENGLISH_DATE = setOf("date", "what is the date", "today's date", "today date", "aaj ki date", "aaj ki tareekh")
        val BENGALI_DATE = setOf("তারিখ", "আজ কত তারিখ")
        val HINDI_DATE = setOf("तारीख", "आज की तारीख")
        val ENGLISH_GREETING = setOf("hello", "hi", "good morning", "good evening", "hey rumi", "namaste")
        val BENGALI_GREETING = setOf("হ্যালো", "নমস্কার", "আসসালামু আলাইকুম")
        val HINDI_GREETING = setOf("नमस्ते", "हैलो", "सुप्रभात")
        val ENGLISH_REMINDER = setOf("remind", "reminder", "remember to", "yaad dilana", "yaad dilao", "mujhe yaad dilana")
        val BENGALI_REMINDER = setOf("মনে করিয়ে", "রিমাইন্ডার", "মনে করিও")
        val HINDI_REMINDER = setOf("याद दिलाना", "रिमाइंडर", "याद दिलाओ")
        val ENGLISH_ALARM = setOf("alarm", "wake me", "set an alarm", "alarm laga do", "mujhe jaga dena", "jaga dena")
        val BENGALI_ALARM = setOf("অ্যালার্ম", "জাগিয়ে দিও", "ঘুম থেকে ওঠাও")
        val HINDI_ALARM = setOf("अलार्म", "जगा देना", "उठा देना")
        val ENGLISH_CALLER = setOf("who is calling", "caller announcement", "announce caller", "kaun call kar raha", "kaun phone kar raha")
        val BENGALI_CALLER = setOf("কে ফোন করেছে", "কলার ঘোষণা")
        val HINDI_CALLER = setOf("कौन कॉल कर रहा", "कॉलर की घोषणा")
        val ENGLISH_WHATSAPP = setOf("whatsapp", "read my messages")
        val BENGALI_WHATSAPP = setOf("হোয়াটসঅ্যাপ", "হোয়াটসঅ্যাপ")
        val HINDI_WHATSAPP = setOf("व्हाट्सएप", "व्हाट्सऐप")
        val ENGLISH_YOUTUBE = setOf("youtube", "play a video", "search youtube")
        val BENGALI_YOUTUBE = setOf("ইউটিউব")
        val HINDI_YOUTUBE = setOf("यूट्यूब")
    }
}
