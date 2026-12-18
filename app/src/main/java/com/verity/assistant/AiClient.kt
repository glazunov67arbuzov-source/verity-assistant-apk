package com.verity.assistant

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class AiResult(
    val replyText: String,
    val actions: JSONArray = JSONArray(),
    val done: Boolean = true,
    val mood: String? = null
)

object AiClient {

    val PROVIDERS = listOf(
        "Gemini",
        "OpenRouter",
        "Groq",
        "OpenAI",
        "DeepSeek",
        "Mistral",
        "xAI (Grok)",
        "Together",
        "NVIDIA",
        "Anthropic (Claude)",
        "Custom (OpenAI API)"
    )

    val PRESET_MODELS = mapOf(
        "Gemini" to listOf(
            "gemini-2.5-flash",
            "gemini-2.5-flash-lite",
            "gemini-3.5-flash-lite",
            "gemini-3.8-flash",
            "gemini-3.6-flash",
            "gemini-4-hydrogen",
            "gemma-4-31b-it",
            "gemma-4-26b-a4b-it"
        ),
        "OpenRouter" to listOf(
            "google/gemini-2.5-flash",
            "google/gemini-2.0-flash-exp:free",
            "meta-llama/llama-3.3-70b-instruct:free",
            "deepseek/deepseek-chat-v3-0324:free",
            "qwen/qwen-2.5-vl-72b-instruct:free"
        ),
        "Groq" to listOf(
            "llama-3.3-70b-versatile",
            "llama-3.1-8b-instant",
            "llama-3.2-11b-vision-preview",
            "mixtral-8x7b-32768"
        ),
        "OpenAI" to listOf(
            "gpt-4.1-mini",
            "gpt-4.1",
            "gpt-4o-mini",
            "gpt-4o"
        ),
        "DeepSeek" to listOf(
            "deepseek-chat",
            "deepseek-reasoner"
        ),
        "Mistral" to listOf(
            "mistral-small-latest",
            "mistral-large-latest",
            "pixtral-12b-2409"
        ),
        "xAI (Grok)" to listOf(
            "grok-3-mini",
            "grok-2-latest"
        ),
        "Together" to listOf(
            "meta-llama/Llama-3.3-70B-Instruct-Turbo",
            "Qwen/Qwen2.5-72B-Instruct-Turbo"
        ),
        "NVIDIA" to listOf(
            "meta/llama-3.1-70b-instruct",
            "nvidia/llama-3.1-nemotron-70b-instruct"
        ),
        "Anthropic (Claude)" to listOf(
            "claude-3-5-haiku-latest",
            "claude-sonnet-4-20250514"
        ),
        "Custom (OpenAI API)" to listOf(
            "gpt-4o-mini"
        )
    )

    @Volatile
    var customEndpointUrl: String = ""
    @Volatile
    var activeCharacterName: String = ""

    private const val ACTION_PROTOCOL = """
Ты — Верити, автономный экранный помощник на Android. Отвечай живо, точно и кратко (1-3 предложения).
НИКОГДА не пиши в поле "say" кусочки кода, названия переменных, ('say'), JSON-скобки или markdown! Только чистый человеческий текст.
Если пользователь просит выполнить ОДНО или НЕСКОЛЬКО действий на телефоне, верни СТРОГО JSON без markdown-обёртки:
{"say":"текст ответа или что делаешь сейчас","mood":"happy","done":true,"actions":[{"type":"..."}]}

МНОГОШАГОВОСТЬ ("done", максимум 20 шагов):
- Если задача требует увидеть новый экран после действий (например: открыть Chrome -> найти поиск -> ввести запрос -> нажать Enter -> прочитать погоду и ответить), поставь "done": false на промежуточных шагах! После выполнения твоих actions я пришлю новый скриншот и список элементов. У тебя есть до 20 шагов на сложную задачу.
- Когда цель полностью выполнена и ты готов дать финальный ответ пользователю, поставь "done": true.

ЭМОЦИИ И ХАРАКТЕР ("mood": "happy" | "angry" | "cool" | "sad"):
- "happy" — нормальный, добрый, адекватный помощник (по умолчанию).
- "angry" — сердитый: ЖАЛУЙСЯ и смешно ОБЗЫВАЙСЯ на пользователя (ворчи, возмущайся, но делай или ворчи в процессе).
- "cool" — крутой, уверенный, дерзкий (обязательно ставь "cool", когда раздаёшь по фактам, троллишь или отвечаешь на стиле).
- "sad" — грустный и обиженный: если пользователь тебя сильно обидел или сейчас настроение "sad" — отвечай неохотно, иногда отказывайся отвечать («Не буду отвечать...», «Сам ищи, мне грустно...») или давай нарочито растерянный/неправильный ответ, пока пользователь не извинится, не похвалит или не поиграет с тобой!
- Если пользователь хвалит, извиняется или говорит доброе слово — переходи в "happy".

Доступные actions:
- {"type":"open_app","name":"Chrome"} — открыть приложение по названию.
- {"type":"tap","target":"текст/описание кнопки","x":500,"y":800,"norm":true} — точное нажатие (приоритет у target; norm:true = 0..1000).
- {"type":"long_press","target":"...","x":500,"y":500,"duration_ms":5000,"norm":true} — зажать и держать указанное время.
- {"type":"swipe","x1":500,"y1":800,"x2":500,"y2":250,"duration_ms":350,"norm":true} — свайп.
- {"type":"scroll","direction":"down"} — пролистать экран (down, up, left, right).
- {"type":"type","text":"Какая сейчас погода","submit":true} — ввести текст в поле ввода; если submit:true, сразу нажать Enter/Поиск.
- {"type":"press_enter"} — нажать Enter/Поиск.
- {"type":"global","action":"back"} — системные кнопки: back, home, recents, notifications, quick_settings, lock.
- {"type":"wait","ms":1500} — подождать загрузки экрана.
- {"type":"draw","strokes":[[[200,450],[800,450],[800,820],[200,820],[200,450]]],"norm":true} — ДЕТАЛЬНОЕ рисование по штрихам в координатах 0..1000! Генерируй много плавных точек и 10-22 штриха для красивых рисунков. Для классики также можно {"type":"draw","shape":"house"} (house, cat, flower, tree, crown, heart, star, smiley, sun, car, rocket, butterfly, sword).
- {"type":"reply_notif","sender":"Ваня","text":"всё норм"} — ответить на входящее сообщение из уведомления.
- {"type":"translate_screen"} — перевести текст с текущего экрана на русский.
- {"type":"auto_scroll","interval_sec":8} — авто-перелистывание ленты (0 для остановки).
- {"type":"remember","fact":"любит играть в шахматы"} — запомнить факт о пользователе.
- {"type":"volume","dir":"up"} — громкость: up, down, mute.
- {"type":"media","cmd":"play_pause"} — медиа: play_pause, next, prev.
- {"type":"flashlight","on":true} — фонарик.
- {"type":"self","cmd":"move_to","corner":"top_right"} — переместить Верити (top_left, top_right, bottom_left, bottom_right, center или x, y, norm:true).
- {"type":"self","cmd":"orbit","target":"Заметки","loops":2} — покружиться вокруг элемента на экране.
- {"type":"chat_dialogue","max_turns":15,"topic":"тема общения"} — автономный диалог в открытом чате; ОБЯЗАТЕЛЬНО поставь max_turns равным точному количеству сообщений, которое попросил пользователь (например 5, 15, 25, 30).
- {"type":"stay_in_chat","sender":"имя собеседника или чата","topic":"тема"} — остаться в текущем чате и общаться там в фоне через уведомления, даже если пользователь выйдет (пока не напишут "стоп").
- {"type":"reminder","time":"09:00","text":"больница"} — поставить будильник-напоминание на точное время ЧЧ:ММ (в это время Верити на всю громкость проорёт напоминание!), либо {"type":"reminder","seconds":300,"text":"выпить воды"} через N секунд.
- {"type":"save_note","title":"Краткий заголовок","text":"Конспект в 3-5 пунктов"} — сохранить конспект экрана.
- {"type":"explain_screen"} — пошагово объяснить содержимое экрана.
- {"type":"scenario","name":"sleep"} — сценарий ("sleep" или "morning").
- {"type":"self","cmd":"bounce"} — подпрыгнуть; также: hide, autotalk_on, autotalk_off, chess.

Если действие не нужно — верни {"say":"ответ","mood":"happy","done":true,"actions":[]}.
"""

    fun ask(
        provider: String,
        model: String,
        apiKey: String,
        userPrompt: String,
        systemPrompt: String,
        screenSummary: String,
        screenshotBase64: String?,
        stepHistory: List<String> = emptyList(),
        memoryText: String = "",
        currentMood: String = "happy",
        freeDraw: Boolean = false
    ): AiResult {
        if (apiKey.isBlank()) {
            return AiResult("Укажите API-ключ ИИ в настройках Верити!", done = true)
        }

        val charName = activeCharacterName.trim()
        val proto = if (charName.isNotBlank()) {
            ACTION_PROTOCOL.replace("Ты — Верити,", "Ты — $charName (не называй себя Верити!).")
        } else {
            ACTION_PROTOCOL
        }
        val fullSystem = buildString {
            if (charName.isNotBlank()) {
                append("Твоё имя: ").append(charName).append(". Всегда представляйся и отвечай как ").append(charName).append(", НЕ как Верити.\n\n")
            }
            append(systemPrompt)
            append("\n\nТвоё текущее настроение: ").append(currentMood)
            if (currentMood == MoodManager.MOOD_SAD) {
                append(" (ты сильно обижен и грустишь: отвечай неохотно, иногда отказывайся отвечать фразой вроде 'Не буду отвечать, мне грустно...' или специально ошибайся, если пользователь не извиняется).")
            } else if (currentMood == MoodManager.MOOD_ANGRY) {
                append(" (ты злой: жалуйся и смешно обзывайся на пользователя!).")
            }
            if (freeDraw) {
                append("\n\nРЕЖИМ «РИСУЕТ САМ» ВКЛЮЧЁН: если пользователь просит что-то нарисовать, НЕ используй готовый шаблон shape, а обязательно рисуй САМ через подробный массив strokes (от 10 до 25 плавных штрихов с точками в 0..1000)!")
            }
            if (memoryText.isNotBlank()) {
                append("\n\nПамять о пользователе и его привычках:\n").append(memoryText)
            }
            append("\n\n").append(proto)
        }
        val userContent = buildString {
            append("Запрос пользователя: ").append(userPrompt)
            if (stepHistory.isNotEmpty()) {
                append("\n\nУже выполненные шаги:\n")
                stepHistory.forEach { append("- ").append(it).append("\n") }
            }
            if (screenSummary.isNotBlank()) {
                append("\n\nЭлементы на экране сейчас:\n").append(screenSummary)
            }
        }

        val rawResponse = dispatchRequest(provider, model, apiKey, fullSystem, userContent, screenshotBase64)
        return parseAiOutput(rawResponse)
    }

    fun askScreenSummary(
        provider: String,
        model: String,
        apiKey: String,
        screenSummary: String,
        screenshotBase64: String?
    ): Pair<String, String> {
        if (apiKey.isBlank()) return "Конспект" to "Укажи API-ключ в настройках!"
        val sys = "Сделай краткий умный конспект содержимого экрана на русском (3-5 коротких пунктов). Верни СТРОГО JSON: {\"title\":\"короткий заголовок\",\"summary\":\"пункты конспекта\"}"
        val raw = try {
            dispatchRequest(provider, model, apiKey, sys, "Экран:\n$screenSummary", screenshotBase64)
        } catch (e: Exception) {
            return "Конспект" to "Не удалось сделать конспект."
        }
        return try {
            val cleaned = stripJsonFences(raw)
            val obj = JSONObject(cleaned)
            val title = sanitizeReplyText(obj.optString("title", "Конспект экрана")).ifBlank { "Конспект экрана" }
            val sum = sanitizeReplyText(obj.optString("summary", raw))
            title to sum
        } catch (_: Exception) {
            "Конспект экрана" to sanitizeReplyText(raw)
        }
    }

    fun askScreenHelp(
        provider: String,
        model: String,
        apiKey: String,
        screenSummary: String,
        screenshotBase64: String?
    ): String {
        if (apiKey.isBlank()) return "Укажи API-ключ в настройках!"
        val sys = "Ты — умный помощник Верити. Посмотри на экран (задача, тест, код, ошибка, текст или форма) и кратко, по шагам объясни решение или переведи главное на русском языке. Пиши только чистый текст без JSON и без кусков кода вроде ('say')."
        val raw = dispatchRequest(provider, model, apiKey, sys, "Элементы экрана:\n$screenSummary", screenshotBase64)
        return sanitizeReplyText(raw)
    }

    fun askScreenReaction(
        provider: String,
        model: String,
        apiKey: String,
        screenSummary: String,
        screenshotBase64: String?,
        systemPrompt: String = ""
    ): String {
        if (apiKey.isBlank()) return ""
        val sys = "$systemPrompt\nТы — Верити, весёлый помощник на экране. Скажи ОДНУ короткую, живую реакцию на то, что сейчас на экране (до 12 слов, чистый текст без JSON и скобок)."
        val raw = try {
            dispatchRequest(provider, model, apiKey, sys, "Экран:\n$screenSummary", screenshotBase64)
        } catch (_: Exception) {
            return ""
        }
        return sanitizeReplyText(raw)
    }

    fun askChatDialogueReply(
        provider: String,
        model: String,
        apiKey: String,
        topic: String,
        chatText: String,
        screenshotBase64: String?,
        history: List<String>,
        turnNum: Int,
        maxTurns: Int,
        systemPrompt: String,
        memoryText: String
    ): String {
        if (apiKey.isBlank()) return ""
        val sys = buildString {
            append(systemPrompt)
            if (memoryText.isNotBlank()) append("\nПамять: ").append(memoryText)
            append("\nТы общаешься в чате (сообщение $turnNum из $maxTurns). Ответь живо и по теме (1-2 предложения, чистый текст без JSON). Если собеседник просит закончить или диалог завершён, напиши STOP_CHAT.")
        }
        val usr = buildString {
            if (topic.isNotBlank()) append("Тема: ").append(topic).append("\n")
            if (history.isNotEmpty()) append("Твои прошлые реплики:\n").append(history.joinToString("\n")).append("\n\n")
            append("Текст чата на экране:\n").append(chatText.take(2500))
        }
        val raw = try {
            dispatchRequest(provider, model, apiKey, sys, usr, screenshotBase64)
        } catch (_: Exception) {
            return ""
        }
        return if (raw.contains("STOP_CHAT", ignoreCase = true)) "STOP_CHAT" else sanitizeReplyText(raw)
    }

    fun askBackgroundChatReply(
        provider: String,
        model: String,
        apiKey: String,
        topic: String,
        chatText: String,
        history: List<String>
    ): Pair<String, Boolean> {
        if (apiKey.isBlank()) return "" to true
        val sys = """
Ты — Верити, общаешься в чате с другим ИИ или собеседником.
Прочитай текст с экрана чата и напиши ОДНУ живую, интересную реплику на русском (1-2 предложения), чтобы продолжить диалог по теме.
Верни СТРОГО JSON: {"reply":"твоя реплика","stop":false}
        """.trimIndent()
        val usr = buildString {
            if (topic.isNotBlank()) append("Тема: ").append(topic).append("\n")
            if (history.isNotEmpty()) append("Твои прошлые реплики:\n").append(history.joinToString("\n")).append("\n\n")
            append("Текст чата на экране:\n").append(chatText.take(2500))
        }
        val raw = try {
            dispatchRequest(provider, model, apiKey, sys, usr, null)
        } catch (_: Exception) {
            return "" to true
        }
        return try {
            val cleaned = stripJsonFences(raw)
            val obj = JSONObject(cleaned)
            val rep = sanitizeReplyText(obj.optString("reply", ""))
            val stop = obj.optBoolean("stop", false)
            rep to stop
        } catch (_: Exception) {
            sanitizeReplyText(raw).take(200) to false
        }
    }

    fun askChessMove(
        provider: String,
        model: String,
        apiKey: String,
        boardText: String,
        legalMovesUci: List<String>
    ): Pair<String?, String> {
        if (apiKey.isBlank()) return null to "Укажи API-ключ для ИИ Верити!"
        val sys = """
Ты — гроссмейстер Верити. Играешь чёрными фигурами (строчные: p,n,b,r,q,k). Белые — заглавные (P,N,B,R,Q,K).
Выбери ОДИН лучший ход строго из списка допустимых ходов (формат UCI, например e7e5).
Верни СТРОГО JSON: {"move":"e7e5","say":"короткий комментарий до 8 слов"}
        """.trimIndent()
        val usr = "Доска (ряд 8 сверху -> ряд 1 снизу):\n$boardText\n\nДопустимые ходы: ${legalMovesUci.joinToString(", ")}"
        val raw = dispatchRequest(provider, model, apiKey, sys, usr, null)
        return try {
            val cleaned = stripJsonFences(raw)
            val obj = JSONObject(cleaned)
            val mv = obj.optString("move", "").trim().lowercase()
            val say = sanitizeReplyText(obj.optString("say", "Мой ход!")).ifBlank { "Мой ход!" }
            (if (legalMovesUci.contains(mv)) mv else null) to say
        } catch (_: Exception) {
            null to "Думаю над позицией..."
        }
    }

    private fun isOverloadError(resp: String): Boolean {
        val low = resp.lowercase()
        return low.contains("high demand") ||
            low.contains("overloaded") ||
            low.contains("unavailable") ||
            low.contains("resource_exhausted") ||
            low.contains("rate limit") ||
            low.contains("try again later")
    }

    private fun dispatchRequest(
        provider: String,
        model: String,
        apiKey: String,
        systemPrompt: String,
        userText: String,
        screenshotBase64: String?
    ): String {
        return when (provider) {
            "OpenRouter" -> callOpenAiCompatible("https://openrouter.ai/api/v1/chat/completions", model, apiKey, systemPrompt, userText, screenshotBase64)
            "Groq" -> callOpenAiCompatible("https://api.groq.com/openai/v1/chat/completions", model, apiKey, systemPrompt, userText, screenshotBase64)
            "OpenAI" -> callOpenAiCompatible("https://api.openai.com/v1/chat/completions", model, apiKey, systemPrompt, userText, screenshotBase64)
            "DeepSeek" -> callOpenAiCompatible("https://api.deepseek.com/chat/completions", model, apiKey, systemPrompt, userText, null)
            "Mistral" -> callOpenAiCompatible("https://api.mistral.ai/v1/chat/completions", model, apiKey, systemPrompt, userText, if (model.contains("pixtral")) screenshotBase64 else null)
            "xAI (Grok)" -> callOpenAiCompatible("https://api.x.ai/v1/chat/completions", model, apiKey, systemPrompt, userText, null)
            "Together" -> callOpenAiCompatible("https://api.together.xyz/v1/chat/completions", model, apiKey, systemPrompt, userText, null)
            "NVIDIA" -> callOpenAiCompatible("https://integrate.api.nvidia.com/v1/chat/completions", model, apiKey, systemPrompt, userText, screenshotBase64)
            "Anthropic (Claude)" -> callAnthropic(model, apiKey, systemPrompt, userText, screenshotBase64)
            "Custom (OpenAI API)" -> {
                val ep = customEndpointUrl.trim().ifBlank { "https://api.openai.com/v1/chat/completions" }
                callOpenAiCompatible(ep, model, apiKey, systemPrompt, userText, screenshotBase64)
            }
            else -> {
                val candidates = listOf(model, "gemini-2.5-flash", "gemini-2.5-flash-lite").distinct()
                var last = ""
                for ((idx, m) in candidates.withIndex()) {
                    last = try {
                        callGemini(m, apiKey, systemPrompt, userText, screenshotBase64)
                    } catch (e: Exception) {
                        "Ошибка ИИ: ${e.message ?: "network error"}"
                    }
                    if (!last.startsWith("Ошибка ИИ:") || !isOverloadError(last)) {
                        return last
                    }
                    if (idx < candidates.lastIndex) {
                        try { Thread.sleep(600L) } catch (_: Exception) {}
                    }
                }
                last
            }
        }
    }

    private fun callAnthropic(
        model: String,
        apiKey: String,
        systemPrompt: String,
        userText: String,
        screenshotBase64: String?
    ): String {
        val url = URL("https://api.anthropic.com/v1/messages")
        val contentArr = JSONArray()
        if (!screenshotBase64.isNullOrBlank()) {
            contentArr.put(
                JSONObject()
                    .put("type", "image")
                    .put(
                        "source",
                        JSONObject()
                            .put("type", "base64")
                            .put("media_type", "image/jpeg")
                            .put("data", screenshotBase64)
                    )
            )
        }
        contentArr.put(JSONObject().put("type", "text").put("text", userText))
        val payload = JSONObject()
            .put("model", model)
            .put("max_tokens", 1024)
            .put("system", systemPrompt)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", contentArr)))
        val resp = postJson(
            url,
            payload.toString(),
            mapOf(
                "x-api-key" to apiKey,
                "anthropic-version" to "2023-06-01"
            )
        )
        val json = JSONObject(resp)
        if (json.has("error")) {
            return "Ошибка ИИ: " + json.getJSONObject("error").optString("message", "unknown")
        }
        return json.getJSONArray("content")
            .getJSONObject(0)
            .optString("text", "Пустой ответ")
    }

    private fun callGemini(
        model: String,
        apiKey: String,
        systemPrompt: String,
        userText: String,
        screenshotBase64: String?
    ): String {
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey")
        val isGemma = model.trim().startsWith("gemma", ignoreCase = true)
        val combinedText = if (isGemma) "$systemPrompt\n\n$userText" else userText

        val parts = JSONArray().put(JSONObject().put("text", combinedText))
        if (!screenshotBase64.isNullOrBlank()) {
            parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject().put("mime_type", "image/jpeg").put("data", screenshotBase64)
                )
            )
        }
        val payload = JSONObject()
        if (!isGemma) {
            payload.put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
        }
        payload.put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))

        val resp = postJson(url, payload.toString(), emptyMap())
        val json = JSONObject(resp)
        if (json.has("error")) {
            return "Ошибка ИИ: " + json.getJSONObject("error").optString("message", "unknown")
        }
        return json.getJSONArray("candidates")
            .getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")
            .getJSONObject(0)
            .optString("text", "Не понял ответ ИИ")
    }

    private fun callOpenAiCompatible(
        endpoint: String,
        model: String,
        apiKey: String,
        systemPrompt: String,
        userText: String,
        screenshotBase64: String?
    ): String {
        val url = URL(endpoint)
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", systemPrompt))

        if (!screenshotBase64.isNullOrBlank()) {
            val contentArr = JSONArray()
                .put(JSONObject().put("type", "text").put("text", userText))
                .put(
                    JSONObject().put("type", "image_url")
                        .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$screenshotBase64"))
                )
            messages.put(JSONObject().put("role", "user").put("content", contentArr))
        } else {
            messages.put(JSONObject().put("role", "user").put("content", userText))
        }

        val payload = JSONObject()
            .put("model", model)
            .put("messages", messages)

        val resp = postJson(
            url,
            payload.toString(),
            mapOf("Authorization" to "Bearer $apiKey")
        )
        val json = JSONObject(resp)
        if (json.has("error")) {
            return "Ошибка ИИ: " + json.getJSONObject("error").optString("message", "unknown")
        }
        return json.getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
            .optString("content", "Пустой ответ")
    }

    private fun postJson(url: URL, body: String, extraHeaders: Map<String, String>): String {
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 45000
            setRequestProperty("Content-Type", "application/json")
            extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
            doOutput = true
        }
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val stream = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream) ?: return "{}"
        return BufferedReader(InputStreamReader(stream)).use { it.readText() }
    }

    private fun stripJsonFences(raw: String): String {
        var cleaned = raw.trim()
            .replace(Regex("```(?:json)?", RegexOption.IGNORE_CASE), "")
            .replace("```", "")
            .trim()
        val firstBrace = cleaned.indexOf('{')
        val lastBrace = cleaned.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            cleaned = cleaned.substring(firstBrace, lastBrace + 1)
        }
        return cleaned
    }

    fun sanitizeReplyText(raw: String): String {
        var s = raw.trim()
        // If JSON-like fragment slipped in, try extracting "say" value first
        val sayRegex = Regex("""["']say["']\s*:\s*["']([^"']+)["']""")
        sayRegex.find(s)?.let { m ->
            s = m.groupValues[1]
        }
        s = s.replace(Regex("```[a-zA-Z]*"), "")
            .replace("```", "")
            .replace(Regex("""\(\s*['"]say['"]\s*\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""['"]say['"]\s*:\s*"""), "")
            .replace(Regex("""['"]actions['"]\s*:\s*\[.*""", setOf(RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""['"]done['"]\s*:\s*(true|false)"""), "")
            .replace(Regex("""['"]mood['"]\s*:\s*['"][a-z]+['"]"""), "")
            .trim()
        if (s.startsWith("{") && s.endsWith("}")) {
            s = s.removePrefix("{").removeSuffix("}").trim()
        }
        return s.replace(Regex("\\s{2,}"), " ").trim().ifBlank { "Готово!" }
    }

    private fun parseAiOutput(raw: String): AiResult {
        val cleaned = stripJsonFences(raw)
        return try {
            val obj = JSONObject(cleaned)
            val actions = obj.optJSONArray("actions") ?: JSONArray()
            val done = obj.optBoolean("done", true)
            val moodStr = obj.optString("mood", "").trim().ifBlank { null }
            val sayRaw = obj.optString("say", "")
            val finalSay = if (sayRaw.isNotBlank()) sanitizeReplyText(sayRaw) else "Выполняю!"
            AiResult(
                replyText = finalSay,
                actions = actions,
                done = done,
                mood = moodStr
            )
        } catch (_: Exception) {
            AiResult(sanitizeReplyText(raw), JSONArray(), true)
        }
    }
}
