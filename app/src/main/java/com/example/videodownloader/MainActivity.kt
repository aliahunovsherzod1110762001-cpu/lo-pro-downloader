package com.example.videodownloader

import androidx.compose.runtime.LaunchedEffect
import androidx.core.content.ContextCompat
import android.os.Build
import android.content.pm.PackageManager
import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Downloader.init(this)
        if (savedInstanceState == null) handleShare(intent)
        setContent {
            AppTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    DownloaderScreen()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        Downloader.appVisible = true
    }

    override fun onStop() {
        super.onStop()
        Downloader.appVisible = false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    /** Picks the link out of text shared from YouTube, Instagram, a browser, etc. */
    private fun handleShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        val link = Regex("https?://\\S+").find(text)?.value ?: return
        if (!Downloader.busy) Downloader.url = link
    }
}

@Composable
fun DownloaderScreen() {
    val context = LocalContext.current
    val busy = Downloader.busy
    val ready = Downloader.ready
    var folder by remember { mutableStateOf(Downloader.savedFolder(context)) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) PlayerActivity.open(context, uri, context.contentResolver.getType(uri), null)
    }
    // Android 13+: notifications must be allowed to see background download progress
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                Downloader.setFolder(context, uri)
                folder = uri
            } catch (_: Exception) {
            }
        }
    }

    fun pasteFromClipboard() {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val text = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(context)?.toString()
        if (!text.isNullOrBlank()) {
            Downloader.url = Regex("https?://\\S+").find(text)?.value ?: text.trim()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        Header()

        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .padding(top = 16.dp, bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ---- Link + download ----
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Ссылка на видео", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = Downloader.url,
                        onValueChange = { Downloader.url = it },
                        placeholder = { Text("https://…") },
                        singleLine = true,
                        enabled = !busy,
                        shape = RoundedCornerShape(16.dp),
                        leadingIcon = { Icon(painterResource(R.drawable.ic_link), contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { pasteFromClipboard() }, enabled = !busy) {
                                Icon(painterResource(R.drawable.ic_paste), contentDescription = "Вставить из буфера")
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (busy) {
                        OutlinedButton(
                            onClick = { Downloader.cancel() },
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth().height(54.dp)
                        ) { Text("Отмена", style = MaterialTheme.typography.titleSmall) }
                    } else {
                        GradientButton(
                            text = "Скачать",
                            icon = R.drawable.ic_download,
                            enabled = ready && Downloader.url.isNotBlank(),
                            onClick = { Downloader.fetchInfo(context, Downloader.url) }
                        )
                    }
                }
            }

            // ---- Status / progress ----
            StatusCard(busy = busy)

            // ---- Result: share / open ----
            val saved = Downloader.lastSaved
            if (!busy && saved.isNotEmpty()) {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painterResource(R.drawable.ic_check),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (saved.size > 1) "Сохранено файлов: ${saved.size}" else "Файл сохранён",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        saved.forEach {
                            Text(
                                it.where,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = { openFile(context, saved.first()) }, shape = RoundedCornerShape(14.dp)) {
                                Icon(painterResource(R.drawable.ic_play), contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Открыть")
                            }
                            FilledTonalButton(onClick = { shareFiles(context, saved) }, shape = RoundedCornerShape(14.dp)) {
                                Icon(painterResource(R.drawable.ic_share), contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Поделиться")
                            }
                        }
                    }
                }
            }

            // ---- Instagram sign-in (Instagram shows most videos only to logged-in users) ----
            var signedIn by remember { mutableStateOf(Cookies.isInstagramSignedIn(context)) }
            val loginLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                signedIn = Cookies.isInstagramSignedIn(context)
                if (signedIn) {
                    Downloader.needsInstagramLogin = false
                    if (Downloader.url.isNotBlank() && ready && !busy) Downloader.fetchInfo(context, Downloader.url)
                }
            }
            if (signedIn) {
                ToolTile(
                    icon = R.drawable.ic_account,
                    title = "Instagram: вход выполнен",
                    subtitle = if (Downloader.needsInstagramLogin) "Нажмите, чтобы войти заново" else "Нажмите, чтобы выйти",
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (Downloader.needsInstagramLogin) {
                            Cookies.signOutInstagram(context)
                            loginLauncher.launch(Intent(context, LoginActivity::class.java))
                        } else {
                            Cookies.signOutInstagram(context)
                            signedIn = false
                        }
                    }
                )
            } else if (Downloader.needsInstagramLogin) {
                // shown only when a post really can't be fetched without an account (e.g. a private one)
                ToolTile(
                    icon = R.drawable.ic_account,
                    title = "Войти в Instagram",
                    subtitle = "Не обязательно. Нужно только для закрытых аккаунтов",
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { loginLauncher.launch(Intent(context, LoginActivity::class.java)) }
                )
            }

            // ---- Tools ----
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ToolTile(
                    icon = R.drawable.ic_play_circle,
                    title = "Плеер",
                    subtitle = "Открыть файл",
                    modifier = Modifier.weight(1f),
                    onClick = { filePicker.launch(arrayOf("video/*", "audio/*")) }
                )
                ToolTile(
                    icon = R.drawable.ic_refresh,
                    title = "yt-dlp",
                    subtitle = "Обновить",
                    enabled = ready && !busy,
                    modifier = Modifier.weight(1f),
                    onClick = { Downloader.updateEngine(context) }
                )
            }

            Text(
                "Совет: в YouTube или Instagram нажмите «Поделиться» и выберите Lo Pro Downloader — ссылка подставится сама. Загрузка продолжится, даже если свернуть приложение.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Скачивайте только свои видео или те, на которые у вас есть права.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (Downloader.showResult && Downloader.lastSaved.isNotEmpty()) {
        ResultDialog(files = Downloader.lastSaved, onDismiss = { Downloader.showResult = false })
    }

    val media = Downloader.info
    if (media != null) {
        DownloadSheet(
            media = media,
            folderLabel = Downloader.folderLabel(folder),
            onPickFolder = { folderPicker.launch(folder) },
            onResetFolder = if (folder != null) fun() {
                Downloader.setFolder(context, null)
                folder = null
            } else null,
            onDismiss = { Downloader.info = null },
            onConfirm = { option -> Downloader.download(context, media, option, folder) }
        )
    }
}

/** Gradient header with the app icon and name. */
@Composable
private fun Header() {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
            .background(BrandGradient)
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 22.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White.copy(alpha = 0.16f))
                    .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = null,
                    modifier = Modifier.size(84.dp)
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    "YouTube, Instagram, TikTok и сотни других сайтов",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
            // "About": version, developer, libraries
            IconButton(onClick = { context.startActivity(Intent(context, AboutActivity::class.java)) }) {
                Icon(painterResource(R.drawable.ic_info), contentDescription = "О программе", tint = Color.White)
            }
        }
    }
}

/** Big rounded button filled with the brand gradient. */
@Composable
private fun GradientButton(text: String, icon: Int, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .background(
                if (enabled) BrandGradient
                else androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.surfaceVariant)
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        val color = if (enabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), contentDescription = null, tint = color)
            Spacer(Modifier.width(10.dp))
            Text(text, color = color, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Current status text, with a progress bar while something is running. */
@Composable
private fun StatusCard(busy: Boolean) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (busy) {
                val p = Downloader.progress
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Работаю…", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    if (p > 0f) {
                        Text(
                            "${(p * 100).toInt()}%",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (p > 0f) {
                    LinearProgressIndicator(
                        progress = { p },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)))
                }
            }
            Text(
                Downloader.status,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ToolTile(
    icon: Int,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier.clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painterResource(icon),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Bottom sheet: pick quality / audio-only and the save folder. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadSheet(
    media: MediaInfo,
    folderLabel: String,
    onPickFolder: () -> Unit,
    onResetFolder: (() -> Unit)?,
    onDismiss: () -> Unit,
    onConfirm: (QualityOption) -> Unit
) {
    var selected by remember(media) { mutableStateOf(media.defaultOption) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                media.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            val postOptions = media.options.filter { it.kind == QualityOption.Kind.POST }
            if (postOptions.isNotEmpty()) {
                Text("Пост", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                postOptions.forEach { option ->
                    OptionRow(option, option == selected, R.drawable.ic_image) { selected = option }
                }
                media.post?.let { post ->
                    Text(
                        if (post.items.size > 1) "Все ${post.items.size} файлов поста сохранятся по порядку: фото в JPG, видео в MP4."
                        else "Фото сохранится в исходном качестве.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            val videoOptions = media.options.filter { it.kind == QualityOption.Kind.VIDEO }
            if (videoOptions.isNotEmpty()) {
                Text("Видео", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                videoOptions.forEach { option ->
                    OptionRow(option, option == selected, R.drawable.ic_play_circle) { selected = option }
                }
            }
            val audioOptions = media.options.filter { it.kind == QualityOption.Kind.AUDIO_MP3 || it.kind == QualityOption.Kind.AUDIO_ORIGINAL }
            if (audioOptions.isNotEmpty()) {
                Text("Только звук", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                audioOptions.forEach { option ->
                    OptionRow(option, option == selected, R.drawable.ic_music) { selected = option }
                }
            }

            Text("Куда сохранить", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_folder), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text(folderLabel, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                }
            }
            Row {
                TextButton(onClick = onPickFolder) { Text("Выбрать папку…") }
                if (onResetFolder != null) TextButton(onClick = onResetFolder) { Text("По умолчанию") }
            }
            Text(
                "Саму папку «Download» Android выбрать не даёт: для неё оставьте «По умолчанию» или выберите папку внутри неё.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(4.dp))
            GradientButton(text = "Скачать", icon = R.drawable.ic_download, enabled = true) { onConfirm(selected) }
        }
    }
}

@Composable
private fun OptionRow(option: QualityOption, isSelected: Boolean, icon: Int, onClick: () -> Unit) {
    val border = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val bg = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            option.label.removePrefix("Только звук — ").replaceFirstChar { it.uppercase() },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        RadioButton(selected = isSelected, onClick = null)
    }
}

/** Shown right after a download: share the file (Telegram etc.), open it, or close. */
@Composable
fun ResultDialog(files: List<SavedFile>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(R.drawable.ic_check), contentDescription = null) },
        title = { Text("Готово!") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (files.size > 1) "Сохранено файлов: ${files.size}" else "Файл сохранён:", style = MaterialTheme.typography.bodyMedium)
                files.forEach { Text(it.where, style = MaterialTheme.typography.bodySmall) }
                Text(
                    "Можно сразу отправить его в Telegram, WhatsApp или другое приложение.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                onDismiss()
                shareFiles(context, files)
            }) {
                Icon(painterResource(R.drawable.ic_share), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Поделиться")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    onDismiss()
                    openFile(context, files.first())
                }) { Text("Открыть") }
                TextButton(onClick = onDismiss) { Text("Закрыть") }
            }
        }
    )
}
