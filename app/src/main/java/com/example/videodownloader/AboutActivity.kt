package com.example.videodownloader

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import com.yausername.youtubedl_android.YoutubeDL

/** One open-source component used by the app. */
private data class Library(
    val name: String,
    val purpose: String,
    val license: String,
    val url: String
)

private val libraries = listOf(
    Library("yt-dlp", "Движок загрузки видео и аудио с сайтов", "Unlicense", "https://github.com/yt-dlp/yt-dlp"),
    Library(
        "youtubedl-android",
        "Запуск yt-dlp на Android (yausername, JunkFood02)",
        "GPL-3.0",
        "https://github.com/yausername/youtubedl-android"
    ),
    Library("FFmpeg", "Склейка видео и звука, конвертация в MP3", "LGPL-2.1+ / GPL", "https://ffmpeg.org"),
    Library("Python", "Среда, в которой работает yt-dlp", "PSF License", "https://www.python.org"),
    Library("QuickJS", "Выполнение JavaScript при разборе страниц", "MIT", "https://bellard.org/quickjs/"),
    Library(
        "LibVLC (VideoLAN)",
        "Встроенный плеер: почти любые форматы видео и аудио",
        "LGPL-2.1",
        "https://code.videolan.org/videolan/vlc-android"
    ),
    Library(
        "Jetpack Compose и AndroidX",
        "Интерфейс приложения",
        "Apache-2.0",
        "https://developer.android.com/jetpack"
    ),
    Library("Material Design 3", "Компоненты и значки интерфейса", "Apache-2.0", "https://m3.material.io"),
    Library(
        "Kotlin и kotlinx.coroutines",
        "Язык программирования и фоновые задачи",
        "Apache-2.0",
        "https://kotlinlang.org"
    )
)

/** "About" screen: version, developer, yt-dlp version and the open-source libraries used. */
class AboutActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0)
        }
        val appVersion = "${info.versionName} (сборка ${PackageInfoCompat.getLongVersionCode(info)})"
        val ytDlpVersion = try {
            YoutubeDL.getInstance().versionName(applicationContext)
                ?: YoutubeDL.getInstance().version(applicationContext)
        } catch (_: Exception) {
            null
        } ?: "—"

        setContent {
            AppTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AboutScreen(appVersion, ytDlpVersion)
                }
            }
        }
    }

    private fun openLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
        }
    }

    @Composable
    private fun AboutScreen(appVersion: String, ytDlpVersion: String) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            // ---- Header: back, icon, name, version ----
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
                    .background(BrandGradient)
                    .statusBarsPadding()
                    .padding(bottom = 28.dp)
            ) {
                IconButton(onClick = { finish() }, modifier = Modifier.padding(4.dp)) {
                    Icon(painterResource(R.drawable.ic_back), contentDescription = "Назад", tint = Color.White)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(Color.White.copy(alpha = 0.16f))
                            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(28.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painterResource(R.drawable.ic_launcher_foreground),
                            contentDescription = null,
                            modifier = Modifier.size(128.dp)
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        "Версия $appVersion",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // ---- About the app ----
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Загрузка видео и музыки с YouTube, Instagram, TikTok и сотен других сайтов, " +
                                "встроенный плеер на движке VLC и отправка файлов в Telegram и другие приложения.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(12.dp))
                        InfoRow("Разработчик", "Lo Pro")
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        InfoRow("Версия приложения", appVersion)
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        InfoRow("Версия yt-dlp", ytDlpVersion)
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        InfoRow("Поддержка Android", "7.0 и новее (до Android 16+)")
                    }
                }

                // ---- Libraries ----
                Text(
                    "Использованные библиотеки",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                )
                libraries.forEach { lib -> LibraryCard(lib) }

                // ---- License note ----
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Text(
                        "Lo Pro Downloader использует библиотеку youtubedl-android под лицензией GPL-3.0, " +
                            "поэтому само приложение распространяется под GPL-3.0 вместе с исходным кодом. " +
                            "Все названия сайтов и сервисов принадлежат их владельцам. " +
                            "Скачивайте только свои видео или те, на которые у вас есть права.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }

                Text(
                    "© 2026 Lo Pro",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp, bottom = 8.dp)
                )
            }
        }
    }

    @Composable
    private fun InfoRow(label: String, value: String) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
    }

    @Composable
    private fun LibraryCard(lib: Library) {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { openLink(lib.url) }
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(lib.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        lib.purpose,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        lib.url.removePrefix("https://"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    lib.license,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}
