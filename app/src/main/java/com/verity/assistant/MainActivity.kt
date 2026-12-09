package com.verity.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#12141A"))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(48, 72, 48, 48)
        }

        val mascot = ImageView(this).apply {
            setImageResource(R.drawable.verity_mascot)
            layoutParams = LinearLayout.LayoutParams(240, 240).apply {
                bottomMargin = 24
            }
        }

        val title = TextView(this).apply {
            text = "Помощник Верити"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }

        val subtitle = TextView(this).apply {
            text = "Живой экранный помощник поверх всех приложений"
            textSize = 14f
            setTextColor(Color.parseColor("#9AA3B2"))
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 32)
        }

        statusText = TextView(this).apply {
            text = ""
            textSize = 14f
            setTextColor(Color.parseColor("#FFD60A"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 24)
        }

        val btnPermissions = makeButton("🔐  Дать разрешения", "#2A3142", "#FFFFFF") {
            openPermissionsFlow()
        }

        val btnAddOverlay = makeButton("✨  Добавить Верити на экран", "#FFD60A", "#12141A") {
            startVerityOverlay()
        }

        val btnDeveloper = makeButton("🛠️  Для разработчика", "#1E222D", "#9AA3B2") {
            openDeveloperPasswordDialog()
        }

        container.addView(mascot)
        container.addView(title)
        container.addView(subtitle)
        container.addView(statusText)
        container.addView(btnPermissions)
        container.addView(btnAddOverlay)
        container.addView(btnDeveloper)

        root.addView(container)
        setContentView(root)
        refreshPermissionStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStatus()
    }

    private fun refreshPermissionStatus() {
        val overlayOk = Settings.canDrawOverlays(this)
        val cameraOk = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
        statusText.text = "Поверх окон: ${if (overlayOk) "✅" else "❌"}  •  Камера: ${if (cameraOk) "✅" else "❌"}  •  Уведомления: ${if (notifOk) "✅" else "❌"}"
    }

    private fun makeButton(label: String, bgHex: String, fgHex: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(fgHex))
            setBackgroundColor(Color.parseColor(bgHex))
            setPadding(32, 36, 32, 36)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 20
            }
            setOnClickListener { onClick() }
        }
    }

    private fun openPermissionsFlow() {
        val items = arrayOf(
            "1. Поверх других окон (для Верити на экране)",
            "2. Камера и Уведомления (фонарик и сервис)",
            "3. Все настройки приложения Верити"
        )
        AlertDialog.Builder(this)
            .setTitle("Выдать настоящие разрешения")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                        startActivity(intent)
                    }
                    1 -> {
                        val perms = mutableListOf(Manifest.permission.CAMERA)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            perms.add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        ActivityCompat.requestPermissions(this, perms.toTypedArray(), 101)
                    }
                    2 -> {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.parse("package:$packageName")
                        }
                        startActivity(intent)
                    }
                }
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun startVerityOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Сначала выдайте разрешение «Поверх других окон»", Toast.LENGTH_LONG).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            return
        }
        val intent = Intent(this, FloatingVerityService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        Toast.makeText(this, "Верити добавлена на экран!", Toast.LENGTH_SHORT).show()
        moveTaskToBack(true)
    }

    private fun openDeveloperPasswordDialog() {
        val input = EditText(this).apply {
            hint = "Введите пароль"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("Режим разработчика")
            .setView(input)
            .setPositiveButton("Войти") { _, _ ->
                if (input.text.toString() == "gg1234567890gg") {
                    openDeveloperBuildDialog()
                } else {
                    Toast.makeText(this, "Неверный пароль", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun openDeveloperBuildDialog() {
        val prefs = getSharedPreferences("verity_dev", MODE_PRIVATE)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 20, 40, 10)
        }
        val repoInput = EditText(this).apply {
            hint = "Репозиторий (owner/repo)"
            setText(prefs.getString("repo", ""))
        }
        val tokenInput = EditText(this).apply {
            hint = "GitHub Token (ghp_...)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString("token", ""))
        }
        box.addView(repoInput)
        box.addView(tokenInput)

        AlertDialog.Builder(this)
            .setTitle("Сборка APK через GitHub")
            .setMessage("Запустит GitHub Actions workflow build-apk.yml для сборки свежего APK.")
            .setView(box)
            .setPositiveButton("Сделать приложение APK") { _, _ ->
                val repo = repoInput.text.toString().trim()
                val token = tokenInput.text.toString().trim()
                prefs.edit().putString("repo", repo).putString("token", token).apply()
                triggerGitHubApkBuild(repo, token)
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun triggerGitHubApkBuild(repo: String, token: String) {
        if (repo.isEmpty() || token.isEmpty()) {
            Toast.makeText(this, "Укажите репозиторий и токен GitHub", Toast.LENGTH_SHORT).show()
            return
        }
        thread {
            try {
                val url = URL("https://api.github.com/repos/$repo/actions/workflows/build-apk.yml/dispatches")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Authorization", "Bearer $token")
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                }
                val body = JSONObject().put("ref", "main").toString()
                conn.outputStream.use { it.write(body.toByteArray()) }
                val code = conn.responseCode
                runOnUiThread {
                    if (code in 200..299) {
                        Toast.makeText(this, "Сборка APK запущена на GitHub!", Toast.LENGTH_LONG).show()
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/$repo/actions")))
                    } else {
                        Toast.makeText(this, "Ошибка GitHub API: HTTP $code", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Ошибка: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
