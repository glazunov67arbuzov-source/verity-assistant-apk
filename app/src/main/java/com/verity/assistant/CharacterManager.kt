package com.verity.assistant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class CustomCharacter(
    val id: String,
    val name: String,
    val systemPrompt: String,
    val dir: File,
    val json: JSONObject,
    val fishApiKey: String,
    val fishVoiceId: String,
    val fishModel: String,
    val blinkIntervalMs: Long,
    val blinkDurationMs: Long,
    val talkFrameMs: Long,
    val walkFrameMs: Long,
    val wallBump: Boolean = false,
    val canWalk: Boolean = false
) {
    private val bitmapCache = HashMap<String, Bitmap?>()

    fun getAnimFrames(animKey: String): List<String> {
        val anims = json.optJSONObject("animations") ?: return emptyList()
        val raw = anims.opt(animKey) ?: return emptyList()
        return when (raw) {
            is JSONArray -> {
                val out = mutableListOf<String>()
                for (i in 0 until raw.length()) {
                    val v = raw.optString(i, "").trim()
                    if (v.isNotEmpty()) out.add(v)
                }
                out
            }
            is String -> if (raw.isNotBlank()) listOf(raw.trim()) else emptyList()
            else -> emptyList()
        }
    }

    fun hasAnim(animKey: String): Boolean = getAnimFrames(animKey).isNotEmpty()

    fun getBitmap(frameName: String): Bitmap? {
        if (frameName.isBlank()) return null
        if (bitmapCache.containsKey(frameName)) return bitmapCache[frameName]

        var bmp: Bitmap? = null
        // 1. Check PNG file inside sprite/ folder or character root
        val cleanName = frameName.removePrefix("sprite/").removePrefix("./")
        val f1 = File(File(dir, "sprite"), cleanName)
        val f2 = File(dir, cleanName)
        val fileToLoad = when {
            f1.exists() && f1.isFile -> f1
            f2.exists() && f2.isFile -> f2
            else -> null
        }
        if (fileToLoad != null) {
            try {
                bmp = BitmapFactory.decodeFile(fileToLoad.absolutePath)
            } catch (_: Exception) {}
        }

        // 2. Check pixel_sprites directly inside chr.json
        if (bmp == null) {
            val pixelSprites = json.optJSONObject("pixel_sprites")
            val spObj = pixelSprites?.optJSONObject(frameName)
                ?: pixelSprites?.optJSONObject(cleanName)
                ?: pixelSprites?.optJSONObject(cleanName.substringBeforeLast('.'))
            if (spObj != null) {
                bmp = decodePixelSprite(spObj)
            }
        }

        bitmapCache[frameName] = bmp
        return bmp
    }

    private fun decodePixelSprite(spObj: JSONObject): Bitmap? {
        return try {
            val grid = spObj.optJSONArray("grid") ?: return null
            if (grid.length() == 0) return null
            val paletteObj = spObj.optJSONObject("palette") ?: JSONObject()
            val palette = HashMap<Char, Int>()
            val keys = paletteObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                if (k.isNotEmpty()) {
                    val colStr = paletteObj.optString(k, "transparent").trim()
                    if (colStr.equals("transparent", true) || colStr.equals("none", true) || colStr.isEmpty()) {
                        palette[k[0]] = Color.TRANSPARENT
                    } else {
                        try {
                            palette[k[0]] = Color.parseColor(colStr)
                        } catch (_: Exception) {
                            palette[k[0]] = Color.TRANSPARENT
                        }
                    }
                }
            }
            val h = grid.length()
            var w = 0
            for (y in 0 until h) {
                val row = grid.optString(y, "")
                if (row.length > w) w = row.length
            }
            if (w <= 0 || h <= 0) return null
            val rawBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            for (y in 0 until h) {
                val row = grid.optString(y, "")
                for (x in 0 until w) {
                    val ch = if (x < row.length) row[x] else '.'
                    val color = palette[ch] ?: if (ch == '.' || ch == ' ') Color.TRANSPARENT else Color.TRANSPARENT
                    rawBmp.setPixel(x, y, color)
                }
            }
            val scale = spObj.optInt("scale", 0).takeIf { it > 0 } ?: (192 / maxOf(w, h)).coerceIn(2, 24)
            Bitmap.createScaledBitmap(rawBmp, w * scale, h * scale, false).also {
                if (it !== rawBmp) rawBmp.recycle()
            }
        } catch (_: Exception) {
            null
        }
    }
}

object CharacterManager {
    private const val PREF_ACTIVE_CHAR = "active_custom_char_id"
    private const val DIR_NAME = "custom_characters"

    @Volatile
    private var cachedChar: CustomCharacter? = null
    @Volatile
    private var cachedId: String = ""

    fun baseDir(ctx: Context): File = File(ctx.filesDir, DIR_NAME).apply { mkdirs() }

    fun getActiveCharacterId(ctx: Context): String {
        val prefs = ctx.getSharedPreferences("verity_prefs", Context.MODE_PRIVATE)
        return prefs.getString(PREF_ACTIVE_CHAR, "") ?: ""
    }

    fun setActiveCharacterId(ctx: Context, id: String) {
        ctx.getSharedPreferences("verity_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString(PREF_ACTIVE_CHAR, id)
            .apply()
        cachedChar = null
        cachedId = ""
    }

    fun getActiveCharacter(ctx: Context): CustomCharacter? {
        val id = getActiveCharacterId(ctx)
        if (id.isBlank()) return null
        if (cachedChar != null && cachedId == id) return cachedChar
        val dir = File(baseDir(ctx), id)
        val jsonFile = File(dir, "chr.json")
        if (!jsonFile.exists()) return null
        val loaded = loadFromDir(id, dir)
        cachedChar = loaded
        cachedId = id
        return loaded
    }

    fun listCharacters(ctx: Context): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        val dirs = baseDir(ctx).listFiles() ?: return out
        for (d in dirs) {
            if (!d.isDirectory) continue
            val jf = File(d, "chr.json")
            if (!jf.exists()) continue
            val name = try {
                JSONObject(jf.readText(Charsets.UTF_8)).optString("name", d.name).ifBlank { d.name }
            } catch (_: Exception) {
                d.name
            }
            out.add(d.name to name)
        }
        return out.sortedBy { it.second.lowercase() }
    }

    fun deleteCharacter(ctx: Context, id: String) {
        val dir = File(baseDir(ctx), id)
        if (dir.exists()) dir.deleteRecursively()
        if (getActiveCharacterId(ctx) == id) {
            setActiveCharacterId(ctx, "")
        }
    }

    private fun loadFromDir(id: String, dir: File): CustomCharacter? {
        return try {
            val json = JSONObject(File(dir, "chr.json").readText(Charsets.UTF_8))
            val name = json.optString("name", id).ifBlank { id }
            val prompt = json.optString("system_prompt", "").trim()
            val fishObj = json.optJSONObject("fish_audio")
            val fishKey = fishObj?.optString("api_key", "")?.trim().orEmpty()
                .ifBlank { json.optString("fish_api_key", "").trim() }
            val fishVoice = fishObj?.optString("voice_id", "")?.trim().orEmpty()
                .ifBlank { json.optString("fish_voice_id", "").trim() }
            val fishModel = fishObj?.optString("model", "s3-pro-free")?.trim().orEmpty()
                .ifBlank { json.optString("fish_model", "s3-pro-free").trim().ifBlank { "s3-pro-free" } }
            val timings = json.optJSONObject("timings")
            val blinkInterval = (timings?.optLong("blink_interval_ms", 3200L) ?: 3200L).coerceIn(800L, 15000L)
            val blinkDur = (timings?.optLong("blink_duration_ms", 160L) ?: 160L).coerceIn(60L, 800L)
            val talkMs = (timings?.optLong("talk_frame_ms", 140L) ?: 140L).coerceIn(60L, 600L)
            val walkMs = (timings?.optLong("walk_frame_ms", 200L) ?: 200L).coerceIn(80L, 800L)
            val behaviors = json.optJSONObject("behaviors")
            val wallBump = behaviors?.optBoolean("wall_bump", false) ?: json.optBoolean("wall_bump", false)
            val animsObj = json.optJSONObject("animations")
            val hasWalkFrames = (animsObj?.optJSONArray("walk_left")?.length() ?: 0) > 0 ||
                (animsObj?.optJSONArray("walk_right")?.length() ?: 0) > 0 ||
                (animsObj?.optJSONArray("walk")?.length() ?: 0) > 0 ||
                !animsObj?.optString("walk_left", "").isNullOrBlank() ||
                !animsObj?.optString("walk_right", "").isNullOrBlank() ||
                !animsObj?.optString("walk", "").isNullOrBlank()
            val canWalk = when {
                behaviors != null && behaviors.has("walk") -> behaviors.optBoolean("walk", false)
                json.has("walk") -> json.optBoolean("walk", false)
                else -> hasWalkFrames
            }
            CustomCharacter(
                id = id,
                name = name,
                systemPrompt = prompt,
                dir = dir,
                json = json,
                fishApiKey = fishKey,
                fishVoiceId = fishVoice,
                fishModel = fishModel,
                blinkIntervalMs = blinkInterval,
                blinkDurationMs = blinkDur,
                talkFrameMs = talkMs,
                walkFrameMs = walkMs,
                wallBump = wallBump,
                canWalk = canWalk
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Imports either a .zip character pack (chr.json + sprite/) or a standalone .json (pixel_sprites).
     * Returns (success, message).
     */
    fun importFromUri(ctx: Context, uri: Uri): Pair<Boolean, String> {
        return try {
            val mime = ctx.contentResolver.getType(uri).orEmpty().lowercase()
            val rawBytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return false to "Не удалось прочитать файл"

            val isZip = mime.contains("zip") || (rawBytes.size >= 4 && rawBytes[0] == 'P'.code.toByte() && rawBytes[1] == 'K'.code.toByte())
            val charId = "chr_${System.currentTimeMillis()}"
            val targetDir = File(baseDir(ctx), charId).apply { mkdirs() }

            if (isZip) {
                var foundJson = false
                ZipInputStream(rawBytes.inputStream()).use { zis ->
                    var entry: ZipEntry? = zis.nextEntry
                    while (entry != null) {
                        val safeName = entry.name.replace('\\', '/').trimStart('/')
                        if (safeName.contains("..")) {
                            entry = zis.nextEntry
                            continue
                        }
                        if (!entry.isDirectory && safeName.isNotBlank()) {
                            val outFile = File(targetDir, safeName)
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                            if (safeName.equals("chr.json", ignoreCase = true) || safeName.endsWith("/chr.json", ignoreCase = true)) {
                                if (outFile.canonicalPath != File(targetDir, "chr.json").canonicalPath) {
                                    outFile.copyTo(File(targetDir, "chr.json"), overwrite = true)
                                }
                                foundJson = true
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
                if (!foundJson) {
                    // Check nested single root folder (e.g., mychar/sprite/ + mychar/chr.json)
                    val nestedJson = targetDir.walkTopDown().firstOrNull { it.isFile && it.name.equals("chr.json", true) }
                    if (nestedJson != null) {
                        nestedJson.copyTo(File(targetDir, "chr.json"), overwrite = true)
                        val nestedSprite = File(nestedJson.parentFile, "sprite")
                        if (nestedSprite.exists() && nestedSprite.isDirectory) {
                            val destSprite = File(targetDir, "sprite").apply { mkdirs() }
                            nestedSprite.listFiles()?.forEach { f ->
                                if (f.isFile) f.copyTo(File(destSprite, f.name), overwrite = true)
                            }
                        }
                        foundJson = true
                    }
                }
                if (!foundJson) {
                    targetDir.deleteRecursively()
                    return false to "В ZIP не найден файл chr.json!"
                }
            } else {
                val jsonText = String(rawBytes, Charsets.UTF_8)
                val parsed = JSONObject(jsonText) // validate JSON
                File(targetDir, "chr.json").writeText(parsed.toString(2), Charsets.UTF_8)
            }

            val loaded = loadFromDir(charId, targetDir)
            if (loaded == null) {
                targetDir.deleteRecursively()
                return false to "Ошибка в структуре chr.json!"
            }
            setActiveCharacterId(ctx, charId)
            true to "Персонаж «${loaded.name}» импортирован и выбран!"
        } catch (e: Exception) {
            false to "Ошибка импорта: ${e.message}"
        }
    }

    /**
     * Exports the active custom character (or a template ZIP if default Verity is selected) to a Uri.
     */
    fun exportToUri(ctx: Context, uri: Uri): Pair<Boolean, String> {
        return try {
            val active = getActiveCharacter(ctx)
            val baos = ByteArrayOutputStream()
            ZipOutputStream(baos).use { zos ->
                if (active != null) {
                    // Export chr.json
                    zos.putNextEntry(ZipEntry("chr.json"))
                    zos.write(active.json.toString(2).toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                    // Export sprite/ folder if exists
                    val spriteDir = File(active.dir, "sprite")
                    if (spriteDir.exists() && spriteDir.isDirectory) {
                        spriteDir.listFiles()?.forEach { f ->
                            if (f.isFile) {
                                zos.putNextEntry(ZipEntry("sprite/${f.name}"))
                                FileInputStream(f).use { it.copyTo(zos) }
                                zos.closeEntry()
                            }
                        }
                    }
                } else {
                    // Export clean template chr.json
                    val template = JSONObject().apply {
                        put("name", "Мой персонаж")
                        put("system_prompt", "Ты — дружелюбный экранный помощник.")
                        put("animations", JSONObject().apply {
                            put("idle", JSONArray().put("my.png"))
                            put("blink", JSONArray().put("my_black.png"))
                            put("talk", JSONArray().put("voice.png"))
                            put("walk_left", JSONArray().put("left_step.png"))
                            put("walk_right", JSONArray().put("rights_step.png"))
                        })
                        put("timings", JSONObject().apply {
                            put("blink_interval_ms", 3200)
                            put("blink_duration_ms", 160)
                            put("talk_frame_ms", 140)
                            put("walk_frame_ms", 200)
                        })
                        put("fish_audio", JSONObject().apply {
                            put("api_key", "")
                            put("voice_id", "")
                            put("model", "s3-pro-free")
                        })
                    }
                    zos.putNextEntry(ZipEntry("chr.json"))
                    zos.write(template.toString(2).toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                    zos.putNextEntry(ZipEntry("sprite/README.txt"))
                    zos.write("Положите сюда PNG-спрайты: my.png, my_black.png, voice.png, left_step.png, rights_step.png".toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            }
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(baos.toByteArray()) }
                ?: return false to "Не удалось сохранить файл"
            val label = active?.name ?: "Шаблон персонажа"
            true to "Экспортировано: $label (.zip)"
        } catch (e: Exception) {
            false to "Ошибка экспорта: ${e.message}"
        }
    }

    // ==================== AI PROMPT TEMPLATES & EXAMPLES ====================

    const val PROMPT_ADVICE =
        "💡 Совет: для создания персонажа лучше использовать более умную модель ИИ (например, Gemini Pro / Claude / GPT-5), чтобы она не перепутала структуру JSON и точно соблюдала твои инструкции."

    val ZIP_PROMPT_TEMPLATE = """
Сгенерируй ТОЛЬКО чистый валидный JSON для файла `chr.json`, который будет лежать в ZIP-архиве рядом с папкой `sprite/`.
Никакого лишнего текста до или после JSON.

СТРОГИЕ ПРАВИЛА:
1. Используй ТОЛЬКО те анимации и эмоции, которые я укажу ниже.
2. Если я НЕ попросил моргание (blink), ходьбу (walk_left/walk_right) или другую анимацию — НЕ добавляй это поле в JSON вообще.
3. Моргание ("blink") работает ТОЛЬКО когда персонаж просто стоит ("idle"): idle -> blink -> idle -> ...
4. Поле "fish_audio" добавляй только если я укажу данные ниже (модель по умолчанию: "s3-pro-free").
5. Поведение "behaviors": {"wall_bump": true/false, "walk": true/false}.
   - "wall_bump": true ТОЛЬКО если я явно попросил, чтобы персонаж отскакивал от краёв экрана! Иначе ставь false.
   - "walk": true ТОЛЬКО если я попросил, чтобы персонаж сам ходил по экрану (постоит → пойдёт → остановится → снова походит) со сменой спрайтов walk_left/walk_right!
6. Поле "name" — настоящее имя персонажа (например "Юки"): приложение назовёт его именно так вместо "Верити".

Схема ключей (добавляй ТОЛЬКО нужные):
{
  "name": "Имя персонажа",
  "system_prompt": "Характер и стиль общения персонажа",
  "animations": {
    "idle": ["файл.png"],
    "blink": ["файл_закрытых_глаз.png"],
    "talk": ["файл_говорения.png"],
    "walk_left": ["шаг_влево.png"],
    "walk_right": ["шаг_вправо.png"],
    "happy": ["довольный.png"],
    "sad": ["грустный.png"],
    "angry": ["сердитый.png"],
    "cool": ["крутой.png"]
  },
  "behaviors": {
    "wall_bump": false,
    "walk": false
  },
  "timings": {
    "blink_interval_ms": 3200,
    "blink_duration_ms": 160,
    "talk_frame_ms": 140,
    "walk_frame_ms": 200
  },
  "fish_audio": {
    "api_key": "",
    "voice_id": "",
    "model": "s3-pro-free"
  }
}

МОИ ДАННЫЕ (замени строки ниже под своего персонажа):
Имя: [ИМЯ]
Характер: [ОПИСАНИЕ ХАРАКТЕРА]
Анимации (оставь только нужные, лишние удали):
- Просто стоит: [my.png]
- Моргание (только когда стоит): [my_black.png]
- Говорит: [voice.png]
- Ходьба (левая нога): [left_step.png]
- Ходьба (правая нога): [rights_step.png]
- Отскакивать от краёв экрана (wall_bump): [да/нет — если не нужно, пиши нет]
- Самостоятельно ходить по экрану (walk): [да/нет]
- Fish Audio (необязательно): voice_id=[КОД_ГОЛОСА], model=[s3-pro-free]
""".trimIndent()

    val ZIP_PROMPT_EXAMPLE = """
Пример уже заполненного промпта:

Сгенерируй ТОЛЬКО чистый валидный JSON для файла `chr.json` в ZIP рядом с папкой `sprite/`.
Добавляй ТОЛЬКО те анимации, которые я указал ниже (лишнего не придумывай).

Имя: Юки
Характер: Весёлый и немного дерзкий кибер-кот, отвечает кратко.
Анимации:
- Просто стоит: my.png
- Моргание (только когда стоит, цикл my.png -> my_black.png -> my.png): my_black.png
- Говорит: voice.png
- Ходьба (левая нога): left_step.png
- Ходьба (правая нога): rights_step.png
- Самостоятельно ходить по экрану (walk): да
- Отскакивать от краёв экрана (wall_bump): нет
- Fish Audio: voice_id=7f92f8afb8ec43bf81429cc1c9199cb1, model=s3-pro-free
""".trimIndent()

    val PIXEL_JSON_PROMPT_TEMPLATE = """
Сгенерируй ТОЛЬКО чистый валидный JSON (один файл `chr.json`), в котором ВСЕ спрайты персонажа нарисованы из клеточек (pixel-grid) прямо внутри JSON! Папка `sprite/` НЕ нужна.

СТРОГИЕ ПРАВИЛА:
1. Каждый спрайт в "pixel_sprites" — это объект с:
   - "palette": словарь "один символ": "#RRGGBB" (точка "." = прозрачный фон)
   - "grid": массив строк одинаковой длины (например 16x16 или 24x24)
   - "scale": целое число (например 10)
2. Добавляй в "animations" и "pixel_sprites" ТОЛЬКО те анимации, которые я укажу ниже!
3. Если я НЕ попросил моргание, ходьбу или эмоции — НЕ добавляй их вообще!
4. Моргание ("blink") срабатывает ТОЛЬКО когда персонаж просто стоит ("idle").
5. Поведение "behaviors": {"wall_bump": true/false, "walk": true/false} — добавляй отскок от стен (wall_bump) и авто-ходьбу по экрану (walk) ТОЛЬКО если я явно попросил!

Формат JSON:
{
  "name": "Имя персонажа",
  "system_prompt": "Характер персонажа",
  "animations": {
    "idle": ["idle_1"],
    "blink": ["idle_blink"],
    "talk": ["talk_1"]
  },
  "behaviors": {
    "wall_bump": false,
    "walk": false
  },
  "pixel_sprites": {
    "idle_1": {
      "scale": 10,
      "palette": { ".": "transparent", "Y": "#FACC15", "B": "#111827" },
      "grid": ["...YYYY...", "..YBBBBY..", "...YYYY..."]
    }
  },
  "fish_audio": {
    "api_key": "",
    "voice_id": "",
    "model": "s3-pro-free"
  }
}

МОЙ ПЕРСОНАЖ (замени строки ниже):
Имя: [ИМЯ]
Внешность и размер сетки: [например, синий слайм 16x16]
Характер: [ОПИСАНИЕ ХАРАКТЕРА]
Нужные анимации (добавь ТОЛЬКО их):
- [например: просто стоит (idle), говорит (talk). Моргание НЕ нужно!]
""".trimIndent()

    val PIXEL_JSON_PROMPT_EXAMPLE = """
Пример уже заполненного промпта для спрайтов из клеточек:

Сгенерируй ОДИН файл `chr.json` со спрайтами из клеточек 16x16 в "pixel_sprites".
Имя: Пиксельный призрак
Внешность: Белый милый призрак 16x16 с чёрными глазками и голубым свечением по краю.
Характер: Добрый и чуть стеснительный, любит шутить.
Нужные анимации (добавь ТОЛЬКО их, ходьбу и другие эмоции НЕ добавляй):
- Просто стоит (idle): 1 кадр "ghost_idle"
- Моргание (blink, только когда стоит): 1 кадр "ghost_blink" (глаза закрыты горизонтальными чёрточками)
- Говорит (talk): 1 кадр "ghost_talk" (открытый рот)
""".trimIndent()
}
