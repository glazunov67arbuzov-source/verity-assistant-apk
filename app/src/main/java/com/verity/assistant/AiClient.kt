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

    val PROVIDERS = listOf("Gemini", "OpenRouter", "Groq", "NVIDIA")

    val PRESET_MODELS = mapOf(
        "Gemini" to listOf(
            "gemini-3.5-flash-lite",
            "gemini-4-hydrogen",
            "gemini-3.8-flash",
            "gemini-3.6-flash",
            "gemma-4-31b-it",
            "gemma-4-26b-a4b-it",
            "gemini-2.5-flash-lite"
        ),
        "OpenRouter" to listOf(
            "google/gemini-2.0-flash-exp:free",
            "meta-llama/llama-3.3-70b-instruct:free",
            "qwen/qwen-2.5-vl-72b-instruct:free"
        ),
        "Groq" to listOf(
            "llama-3.3-70b-versatile",
            "llama-3.2-11b-vision-preview",
            "mixtral-8x7b-32768"
        ),
        "NVIDIA" to listOf(
            "meta/llama-3.1-70b-instruct",
            "nvidia/llama-3.1-nemotron-70b-instruct"
        )
    )

    private const val ACTION_PROTOCOL = """
Ты — Верити, автономный экранный помощник на Android. Отвечай живо, точно и кратко (1-3 предложения).
Если пользователь просит выполнить ОДНО или НЕСКОЛЬКО действий на телефоне, верни СТРОГО JSON без markdown-обёртки:
{"say":"текст ответа или что делаешь сейчас","mood":"happy","done":true,"actions":[{"type":"..."}]}

МНОГОШАГОВОСТЬ ("done", максимум 10 шагов):
- Если задача требует увидеть новый экран после действий (например: открыть Chrome -> найти поиск -> ввести запрос -> нажать Enter -> прочитать погоду и ответить), поставь "done": false на промежуточных шагах! После выполнения твоих actions я пришлю новый скриншот и список элементов.
- Когда цель полностью выполнена и ты готова дать финальный ответ пользователю, поставь "done": true.


ЭМОЦИИ ("mood": "happy" | "angry" | "cool" | "sad"):
- Всегда подбирай "mood" разумно под смысл ответа и ситуацию:
  - "happy" — довольный, добрый, дружелюбный (по умолчанию).
  - "angry" — сердитый, раздражённый (если пользователь грубит, приказывает дерзко или выводит из себя).
  - "cool" — крутой, уверенный, дерзкий (ОБЯЗАТЕЛЬНО ставь "cool", когда кого-то жёстко засираешь, троллишь, раздаёшь по фактам или отвечаешь максимально круто!).
  - "sad" — грустный (если пользователь обидел или жалуется на что-то грустное).
- Если пользователь хвалит, просит прощения или говорит что-то доброе — переходи в "happy".

Доступные actions:
- {"type":"open_app","name":"Chrome"} — открыть приложение по названию.
- {"type":"tap","target":"текст/описание кнопки","x":500,"y":800,"norm":true} — точное нажатие (приоритет у target; если по координатам, norm:true означает 0..1000, norm:false — пиксели экрана).
- {"type":"long_press","target":"...","x":500,"y":500,"duration_ms":5000,"norm":true} — зажать и держать указанное время (например, "зажми на 5 сек" -> duration_ms:5000).
- {"type":"swipe","x1":500,"y1":800,"x2":500,"y2":250,"duration_ms":350,"norm":true} — свайп.
- {"type":"scroll","direction":"down"} — пролистать экран (down, up, left, right).
- {"type":"type","text":"Какая сейчас погода","submit":true} — ввести текст в поле ввода; если submit:true, сразу нажать Enter/Поиск.
- {"type":"press_enter"} — нажать Enter/Поиск.
- {"type":"global","action":"back"} — системные кнопки: back, home, recents, notifications, quick_settings, lock.
- {"type":"wait","ms":1500} — подождать загрузки экрана.
- {"type":"draw","strokes":[[[200,450],[800,450],[800,820],[200,820],[200,450]],[[160,450],[500,200],[840,450]]],"norm":true} — ДЕТАЛЬНОЕ рисование по штрихам в координатах 0..1000! Для любых сложных объектов (машина, дракон, меч, портрет и т.д.) всегда генерируй 8-20 подробных штрихов `strokes`. Для классики можно также {"type":"draw","shape":"house"} (house, cat, flower, tree, crown, heart, star, smiley — они тоже рисуются детально).
- {"type":"reply_notif","sender":"Ваня","text":"всё норм"} — быстро ответить на входящее сообщение из мессенджера без открытия приложения.
- {"type":"translate_screen"} — перевести текст с текущего экрана на русский.
- {"type":"auto_scroll","interval_sec":8} — авто-перелистывание ленты (TikTok/Shorts); для остановки: {"type":"auto_scroll","interval_sec":0}.
- {"type":"remember","fact":"любит играть в шахматы"} — запомнить важный факт/привычку пользователя.
- {"type":"volume","dir":"up"} — громкость: up, down, mute.
- {"type":"media","cmd":"play_pause"} — медиа: play_pause, next, prev.
- {"type":"flashlight","on":true} — фонарик.
- {"type":"self","cmd":"move_to","corner":"top_right"} — переместить Верити в угол/центр (top_left, top_right, bottom_left, bottom_right, center) или к координатам (x, y, norm:true).
- {"type":"self","cmd":"orbit","target":"Заметки","loops":2} — покружиться вокруг указанного приложения/элемента на экране!
- {"type":"chat_dialogue","max_turns":10,"topic":"тема общения"} — автономный диалог в открытом чате (Google AI, Gemini, Telegram и др.): прочитать ответ собеседника -> ответить и отправить -> дождаться нового ответа -> снова ответить (до 10 сообщений).
- {"type":"reminder","seconds":300,"text":"выпить воды"} — поставить голосовое напоминание/таймер на указанное число секунд.
- {"type":"save_note","title":"Краткий заголовок","text":"Конспект в 3-5 пунктов"} — сохранить умный конспект экрана в заметки приложения.
- {"type":"explain_screen"} — помочь с задачей, кодом или переводом на экране и пошагово объяснить.
- {"type":"scenario","name":"sleep"} — запустить готовый сценарий ("sleep" — режим сна: убавить громкость, выключить фонарик, пожелать снов; "morning" — утренний брифинг).
- {"type":"self","cmd":"bounce"} — подпрыгнуть; также: hide, autotalk_on, autotalk_off, chess.

ВАЖНО про чаты (Google AI, Gemini, мессенджеры): если пользователь просит «ответь и отправь» в открытом чате на экране, обязательно сформируй короткий ответ и верни {"type":"type","text":"текст ответа","submit":true}.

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
        currentMood: String = "happy"
    ): AiResult {
        if (apiKey.isBlank()) {
            return AiResult("Укажите API-ключ ИИ в настройках Верити!", done = true)
        }

        val fullSystem = buildString {
            append(systemPrompt)
            append("\n\nТвоё текущее настроение: ").append(currentMood)
            if (memoryText.isNotBlank()) {
                append("\n\nПамять о пользователе и его привычках:\n").append(memoryText)
            }
            append("\n\n").append(ACTION_PROTOCOL)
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
            return "Ошибка" to (e.message ?: "Не удалось сделать конспект")
        }
        return try {
            val c = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val obj = JSONObject(c.substring(c.indexOf('{'), c.lastIndexOf('}') + 1))
            obj.optString("title", "Конспект экрана") to obj.optString("summary", c)
        } catch (_: Exception) {
            "Конспект экрана" to raw.trim().take(400)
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
        val sys = "Ты Верити — умный помощник по учёбе, коду и переводам. Посмотри на экран и кратко, по шагам (2-4 предложения) помоги решить задачу, исправить ошибку или перевести текст на русский."
        return try {
            dispatchRequest(provider, model, apiKey, sys, "Экран:\n$screenSummary", screenshotBase64).trim()
        } catch (e: Exception) {
            "Не получилось разобрать экран: ${e.message}"
        }
    }

    fun askScreenReaction(
        provider: String,
        model: String,
        apiKey: String,
        screenSummary: String,
        screenshotBase64: String?,
        systemPrompt: String
    ): String? {
        if (apiKey.isBlank()) return null
        val sys = "$systemPrompt\nТы видишь экран пользователя. Скажи ОДНУ очень короткую, живую и дружескую фразу (до 10 слов) о том, что сейчас на экране (например: «О, ТикТок смотришь!» или «Ого, в Telegram переписываешься?»). Если на экране ничего интересного или пусто — верни строго слово SKIP."
        val usr = "Экран:\n$screenSummary"
        val raw = dispatchRequest(provider, model, apiKey, sys, usr, screenshotBase64).trim()
        if (raw.isBlank() || raw.contains("SKIP", ignoreCase = true) || raw.startsWith("Ошибка ИИ")) return null
        return raw.take(120)
    }

    fun askChatDialogueReply(
        provider: String,
        model: String,
        apiKey: String,
        topic: String,
        screenText: String,
        screenshotBase64: String?,
        history: List<String>,
        turnNumber: Int,
        maxTurns: Int,
        systemPrompt: String,
        memoryText: String = ""
    ): String {
        if (apiKey.isBlank()) return ""
        val sys = buildString {
            append(systemPrompt)
            if (memoryText.isNotBlank()) append("\nПамять: ").append(memoryText)
            append("\nТы сейчас общаешься в чате от имени/рядом с пользователем (шаг $turnNumber из $maxTurns). ")
            append("Прочитай последнее сообщение собеседника (человека или ИИ) с экрана и напиши ОДИН живой, естественный, краткий ответ (1-2 предложения), чтобы отправить прямо в чат. ")
            append("Верни ТОЛЬКО текст сообщения для отправки — без кавычек, без JSON и без пояснений. Если диалог явно завершён и прощаетесь — верни STOP_CHAT.")
        }
        val usr = buildString {
            if (topic.isNotBlank()) append("Тема/задание: ").append(topic).append("\n")
            if (history.isNotEmpty()) {
                append("Уже отправленные тобой сообщения:\n")
                history.takeLast(6).forEach { append("- ").append(it).append("\n") }
            }
            append("\nТекущий экран чата:\n").append(screenText.takeLast(2500))
        }
        return dispatchRequest(provider, model, apiKey, sys, usr, screenshotBase64)
            .trim()
            .trim('"', '«', '»')
            .take(500)
    }

    fun askChessMove(
        provider: String,
        model: String,
        apiKey: String,
        boardText: String,
        legalMoves: List<String>,
        systemPrompt: String
    ): Pair<String?, String> {
        if (apiKey.isBlank()) {
            return Pair(null, "Нет API-ключа, хожу как Авто-Верити!")
        }
        val chessSys = """
$systemPrompt
Ты играешь в шахматы за ЧЁРНЫХ (строчные буквы: r,n,b,q,k,p; белые — ЗАГЛАВНЫЕ: R,N,B,Q,K,P).
Выбери ОДИН лучший легальный ход из списка и дай короткий живой комментарий (1 предложение).
Верни СТРОГО JSON без markdown:
{"move":"e7e5","say":"комментарий Верити"}
""".trimIndent()
        val userMsg = "Доска (8->1):\n$boardText\n\nДоступные легальные ходы: ${legalMoves.joinToString(", ")}"

        val raw = dispatchRequest(provider, model, apiKey, chessSys, userMsg, null)
        return try {
            var cleaned = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val fb = cleaned.indexOf('{')
            val lb = cleaned.lastIndexOf('}')
            if (fb >= 0 && lb > fb) cleaned = cleaned.substring(fb, lb + 1)
            val obj = JSONObject(cleaned)
            val mv = obj.optString("move", "").trim().lowercase()
            val say = obj.optString("say", "Мой ход!").trim()
            Pair(if (mv.isNotEmpty()) mv else null, say)
        } catch (_: Exception) {
            Pair(null, "ИИ задумалась, подстраховала Авто-Верити!")
        }
    }

    private fun dispatchRequest(
        provider: String,
        model: String,
        apiKey: String,
        systemPrompt: String,
        userContent: String,
        screenshotBase64: String?
    ): String = when (provider) {
        "Gemini" -> callGemini(model, apiKey, systemPrompt, userContent, screenshotBase64)
        "OpenRouter" -> callOpenAiCompatible("https://openrouter.ai/api/v1/chat/completions", model, apiKey, systemPrompt, userContent, screenshotBase64)
        "Groq" -> callOpenAiCompatible("https://api.groq.com/openai/v1/chat/completions", model, apiKey, systemPrompt, userContent, null)
        "NVIDIA" -> callOpenAiCompatible("https://integrate.api.nvidia.com/v1/chat/completions", model, apiKey, systemPrompt, userContent, null)
        else -> callGemini(model, apiKey, systemPrompt, userContent, screenshotBase64)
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

    private fun parseAiOutput(raw: String): AiResult {
        var cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val firstBrace = cleaned.indexOf('{')
        val lastBrace = cleaned.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            cleaned = cleaned.substring(firstBrace, lastBrace + 1)
        }
        return try {
            val obj = JSONObject(cleaned)
            val actions = obj.optJSONArray("actions") ?: JSONArray()
            val done = obj.optBoolean("done", true)
            val moodStr = obj.optString("mood", "").trim().ifBlank { null }
            AiResult(
                replyText = obj.optString("say", cleaned),
                actions = actions,
                done = done,
                mood = moodStr
            )
        } catch (_: Exception) {
            AiResult(raw.trim(), JSONArray(), true)
        }
    }
}
