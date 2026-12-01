package com.example.videodownloader

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale

/** One choice in the "what to download" dialog. */
data class QualityOption(val label: String, val kind: Kind, val height: Int = 0) {
    enum class Kind { VIDEO, AUDIO_MP3, AUDIO_ORIGINAL, POST }
}

/** A finished file: where it lives (content Uri for sharing/opening) and how to show it. */
data class SavedFile(val uri: Uri, val name: String, val mime: String, val where: String)

/** What yt-dlp told us about a link, plus the choices built from it. */
data class MediaInfo(
    val url: String,
    val title: String,
    val options: List<QualityOption>,
    val defaultOption: QualityOption,
    /** yt-dlp's full answer from step 1, reused in step 2 so the page isn't analysed twice. */
    val infoJson: File? = null,
    /** An Instagram post with photos (or several slides): downloaded file by file, without yt-dlp. */
    val post: InstagramDirect.Post? = null,
    /** Direct link to the video file found by our own Instagram method: downloaded without yt-dlp (faster). */
    val directVideo: InstagramDirect.Item? = null
)

/**
 * Holds the download state outside the Activity, so a download keeps going
 * (and the screen keeps showing progress) when the phone is rotated.
 */
object Downloader {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val PROCESS_ID = "video-download"
    private const val FOLDER = "Lo Pro Downloader"
    private const val PREFS = "settings"
    private const val KEY_FOLDER = "save_folder"
    private const val YOUTUBE_ARGS = "youtube:formats=dashy"
    private const val PARALLEL_FRAGMENTS = "8"
    private val SPEED_REGEX = Regex("""at\s+~?\s*([\d.]+)\s*([KMG]i?B)/s""")

    /** Turns yt-dlp's "... at 2.31MiB/s ..." into "2.3 МБ/с" for the status line. */
    private fun speedOf(line: String?): String? {
        val m = SPEED_REGEX.find(line ?: return null) ?: return null
        val value = m.groupValues[1].toDoubleOrNull() ?: return null
        val unit = when (m.groupValues[2].first()) {
            'K' -> "КБ/с"
            'M' -> "МБ/с"
            else -> "ГБ/с"
        }
        return String.format(Locale.US, "%.1f %s", value, unit)
    }

    /** A readable status for yt-dlp lines that carry no percentage yet. */
    private fun stageOf(line: String?): String? {
        val l = line ?: return null
        return when {
            l.contains("Downloading webpage") || l.contains("Downloading JSON") || l.contains("Downloading API") ||
                l.contains("Extracting URL") -> "Получаю данные о видео…"
            l.contains("Downloading m3u8") || l.contains("Downloading MPD") -> "Получаю список фрагментов…"
            l.startsWith("[download] Destination") -> "Начинаю скачивание файла…"
            l.contains("[Merger]") -> "Склеиваю видео и звук…"
            l.contains("[ExtractAudio]") -> "Делаю аудиофайл…"
            l.contains("[VideoConvertor]") || l.contains("[FixupM3u8]") || l.contains("[Fixup") -> "Довожу файл до готовности…"
            l.contains("Retrying") || l.contains("retry") -> "Связь прервалась, пробую ещё раз…"
            else -> null
        }
    }

    var url by mutableStateOf("")
    var ready by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    var status by mutableStateOf("Подготовка… (первый запуск может занять до минуты)")
        private set

    /** Set when the quality list is ready; the screen shows the choice dialog while it is not null. */
    var info by mutableStateOf<MediaInfo?>(null)

    /** Files from the last finished download (for the "Share" / "Open" buttons). */
    var lastSaved by mutableStateOf<List<SavedFile>>(emptyList())
        private set

    /** Set when Instagram refused the video because the user isn't signed in: the screen offers "Sign in". */
    var needsInstagramLogin by mutableStateOf(false)

    /** True right after a download finishes: the screen shows the "Done — share?" dialog. */
    var showResult by mutableStateOf(false)

    /** True while the app's screen is visible; otherwise a "finished" notification is shown. */
    @Volatile var appVisible = false

    @Volatile private var initStarted = false
    @Volatile private var cancelled = false

    fun init(context: Context) {
        if (initStarted) return
        initStarted = true
        val app = context.applicationContext
        scope.launch {
            try {
                YoutubeDL.getInstance().init(app)
                FFmpeg.getInstance().init(app)
                ready = true
                status = "Готово. Вставьте ссылку и нажмите «Скачать»."
            } catch (e: Exception) {
                initStarted = false
                status = "Не удалось запустить загрузчик: ${e.message}"
            }
        }
    }

    // ---------- Step 1: ask yt-dlp which qualities exist ----------

    fun fetchInfo(context: Context, link: String) {
        if (busy || !ready || link.isBlank()) return
        val app = context.applicationContext
        val clean = link.trim()
        busy = true
        cancelled = false
        needsInstagramLogin = false
        progress = 0f
        lastSaved = emptyList()
        status = "Получаю список доступных качеств…"
        DownloadService.start(app)
        scope.launch {
            try {
                fun analyse(target: String): String {
                    val request = YoutubeDLRequest(target).apply {
                        addOption("-J")
                        // YouTube: describe files as DASH fragments so step 2 can fetch them in parallel
                        addOption("--extractor-args", YOUTUBE_ARGS)
                        addOption("--no-playlist")
                        addOption("--socket-timeout", "20")
                        Cookies.pathOrNull(app)?.let { addOption("--cookies", it) }
                    }
                    return YoutubeDL.getInstance().execute(request, PROCESS_ID) { _, _, _ -> }.out
                }

                var target = clean
                var directVideo: InstagramDirect.Item? = null
                var out: String
                if (InstagramDirect.isInstagram(clean)) {
                    // Photos and multi-slide posts: yt-dlp only knows videos, so take the whole post ourselves
                    status = "Смотрю, что в посте…"
                    val post = InstagramDirect.findPost(clean)
                    if (cancelled) throw IOException("Отменено")
                    if (post != null && (post.items.size > 1 || post.videos == 0)) {
                        info = postInfo(clean, post)
                        status = "Выберите, что скачать, и папку."
                        return@launch
                    }
                    status = "Получаю список доступных качеств…"
                    // Instagram video: yt-dlp first (it lists all qualities). If Instagram refuses it, use the
                    // file link our own method already found; only for other errors update yt-dlp and retry.
                    out = try {
                        analyse(clean)
                    } catch (first: Exception) {
                        if (cancelled) throw first
                        val video = post?.items?.firstOrNull { it.isVideo }
                        if (video != null) {
                            info = directVideoInfo(post!!, video)
                            status = "Выберите качество и папку."
                            return@launch
                        }
                        if (isInstagramAccessProblem(first.message ?: "")) throw first
                        withUpdateRetry(app) { attempt -> if (attempt == 1) throw first else analyse(clean) }
                    }
                } else {
                    out = withUpdateRetry(app) { _ -> analyse(clean) }
                }
                // Keep yt-dlp's answer: the download step loads it instead of analysing the page again
                val jsonFile = File(app.cacheDir, "info.json")
                jsonFile.writeText(out)
                info = parseInfo(target, out).copy(infoJson = jsonFile, directVideo = directVideo)
                status = "Выберите качество и папку."
            } catch (e: Exception) {
                status = errorText(app, clean, e)
            } finally {
                busy = false
            }
        }
    }

    /** Choice dialog for an Instagram video found by our own method (downloaded directly, without yt-dlp). */
    private fun directVideoInfo(post: InstagramDirect.Post, video: InstagramDirect.Item): MediaInfo {
        val best = QualityOption("Лучшее качество (MP4)", QualityOption.Kind.VIDEO, 0)
        return MediaInfo(
            url = video.url,
            title = post.title,
            options = listOf(
                best,
                QualityOption("Только звук — MP3", QualityOption.Kind.AUDIO_MP3),
                QualityOption("Только звук — оригинал без перекодирования (быстрее)", QualityOption.Kind.AUDIO_ORIGINAL)
            ),
            defaultOption = best,
            directVideo = video
        )
    }

    /** Instagram errors that no update can fix: the post needs a (grown-up) logged-in account or is private. */
    private fun isInstagramAccessProblem(message: String) = listOf(
        "certain audiences", "isn't available", "not available", "login", "log in", "private", "age-restricted", "age restricted"
    ).any { message.contains(it, ignoreCase = true) }

    /** The choice dialog for a post with photos / several slides. */
    private fun postInfo(link: String, post: InstagramDirect.Post): MediaInfo {
        val parts = listOfNotNull(
            post.photos.takeIf { it > 0 }?.let { "$it фото" },
            post.videos.takeIf { it > 0 }?.let { "$it видео" }
        ).joinToString(" и ")
        val label = if (post.items.size == 1) "Фото в лучшем качестве" else "Весь пост: $parts"
        val option = QualityOption(label, QualityOption.Kind.POST)
        return MediaInfo(link, post.title, listOf(option), option, post = post)
    }

    private fun parseInfo(link: String, json: String): MediaInfo {
        val root = JSONObject(json.substring(json.indexOf('{').coerceAtLeast(0)))
        val title = root.optString("title").takeIf { it.isNotBlank() && it != "null" } ?: "Видео"
        val formats = root.optJSONArray("formats") ?: JSONArray()

        val videoSizes = sortedMapOf<Int, Long>(compareByDescending { it })
        var audioSize = 0L
        var hasAudioOnly = false
        for (i in 0 until formats.length()) {
            val f = formats.optJSONObject(i) ?: continue
            val size = f.optLong("filesize", 0L).takeIf { it > 0 } ?: f.optLong("filesize_approx", 0L)
            val vcodec = f.optString("vcodec", "none")
            val acodec = f.optString("acodec", "none")
            val height = f.optInt("height", 0)
            if (vcodec != "none" && height >= 144) {
                videoSizes[height] = maxOf(videoSizes[height] ?: 0L, size)
            } else if (vcodec == "none" && acodec != "none") {
                hasAudioOnly = true
                audioSize = maxOf(audioSize, size)
            }
        }

        val options = mutableListOf<QualityOption>()
        for ((height, size) in videoSizes) {
            val name = when {
                height >= 2160 -> "${height}p (4K)"
                height >= 1440 -> "${height}p (2K)"
                height >= 1080 -> "${height}p (Full HD)"
                height >= 720 -> "${height}p (HD)"
                else -> "${height}p"
            }
            options += QualityOption(name + sizeText(size + audioSize), QualityOption.Kind.VIDEO, height)
        }
        if (options.isEmpty()) {
            options += QualityOption("Лучшее доступное качество", QualityOption.Kind.VIDEO, 0)
        }
        val audioHint = if (hasAudioOnly) sizeText(audioSize) else ""
        options += QualityOption("Только звук — MP3$audioHint", QualityOption.Kind.AUDIO_MP3)
        options += QualityOption(
            "Только звук — оригинал без перекодирования (быстрее)$audioHint",
            QualityOption.Kind.AUDIO_ORIGINAL
        )

        val video = options.filter { it.kind == QualityOption.Kind.VIDEO }
        val default = video.firstOrNull { it.height in 1..1080 } ?: video.first()
        return MediaInfo(link, title, options, default)
    }

    private fun sizeText(bytes: Long): String {
        if (bytes <= 0) return ""
        val mb = bytes / 1024.0 / 1024.0
        return if (mb >= 1024) String.format(Locale.US, " · ~%.1f ГБ", mb / 1024)
        else String.format(Locale.US, " · ~%.0f МБ", mb.coerceAtLeast(1.0))
    }

    // ---------- Step 2: download the chosen quality ----------

    fun download(context: Context, media: MediaInfo, option: QualityOption, folder: Uri?) {
        if (busy || !ready) return
        val app = context.applicationContext
        info = null
        busy = true
        cancelled = false
        progress = 0f
        status = "Начинаю загрузку…"
        DownloadService.start(app)

        scope.launch {
            val tmp = File(app.getExternalFilesDir(null) ?: app.filesDir, "tmp")
            tmp.deleteRecursively()
            tmp.mkdirs()
            try {
                val post = media.post
                if (option.kind == QualityOption.Kind.POST && post != null) {
                    val total = post.items.size
                    val files = post.items.mapIndexed { i, item ->
                        status = if (total > 1) "Скачиваю ${i + 1} из $total…" else "Скачиваю…"
                        val name = File(tmp, if (total > 1) "Instagram_${post.shortcode}_${i + 1}" else "Instagram_${post.shortcode}")
                        InstagramDirect.downloadItem(item, name, { p -> progress = (i + p) / total }, { cancelled })
                    }
                    status = "Сохраняю файлы…"
                    val saved = files.map { file ->
                        if (folder != null) saveToFolder(app, file, folder) else saveToDownloads(app, file)
                    }
                    progress = 1f
                    status = "Готово! Сохранено файлов: ${saved.size}\n" + saved.joinToString("\n") { it.where }
                    lastSaved = saved
                    showResult = true
                    finishedInBackground(app, saved)
                    return@launch
                }
                // Instagram video found by our own method: plain HTTP download, no yt-dlp needed
                val direct = media.directVideo
                if (direct != null && option.kind == QualityOption.Kind.VIDEO) {
                    status = "Скачиваю…"
                    val file = InstagramDirect.downloadItem(direct, File(tmp, media.title.replace(Regex("[\\\\/:*?\"<>|]"), "_")), { p ->
                        progress = p
                        status = "Загрузка: ${(p * 100).toInt()}%"
                    }, { cancelled })
                    status = "Сохраняю файл…"
                    val saved = listOf(if (folder != null) saveToFolder(app, file, folder) else saveToDownloads(app, file))
                    progress = 1f
                    status = "Готово! Сохранено:\n" + saved.joinToString("\n") { it.where }
                    lastSaved = saved
                    showResult = true
                    finishedInBackground(app, saved)
                    return@launch
                }
                // Attempt 1 reuses the analysis from step 1 (fast start). If that fails (links expired,
                // yt-dlp outdated...), attempt 2 updates yt-dlp and analyses the link afresh.
                fun buildRequest(attempt: Int): YoutubeDLRequest {
                    val saved = media.infoJson?.takeIf { attempt == 1 && it.exists() }
                    val request = if (saved != null) {
                        YoutubeDLRequest(emptyList<String>()).addOption("--load-info-json", saved.absolutePath)
                    } else {
                        YoutubeDLRequest(media.url)
                    }
                    return request.apply {
                        addOption("-o", tmp.absolutePath + "/%(title).80B [%(id)s].%(ext)s")
                        addOption("--no-playlist")
                        addOption("--no-mtime")
                        // YouTube limits speed per connection: download 8 fragments at once instead of 1
                        addOption("--extractor-args", YOUTUBE_ARGS)
                        addOption("-N", PARALLEL_FRAGMENTS)
                        // never hang forever on a dead connection: give up after 20 s and retry
                        addOption("--socket-timeout", "20")
                        addOption("--retries", "5")
                        addOption("--fragment-retries", "10")
                        Cookies.pathOrNull(app)?.let { addOption("--cookies", it) }
                        when (option.kind) {
                            QualityOption.Kind.VIDEO -> {
                                val h = option.height
                                if (h > 0) {
                                    addOption("-f", "bv*[height<=$h]+ba/b[height<=$h]/bv*+ba/b")
                                    addOption("-S", "res:$h,ext:mp4:m4a")
                                } else {
                                    addOption("-f", "bv*+ba/b")
                                }
                                addOption("--merge-output-format", "mp4")
                            }
                            QualityOption.Kind.AUDIO_MP3 -> {
                                addOption("-f", "ba/b")
                                addOption("-x")
                                addOption("--audio-format", "mp3")
                                addOption("--audio-quality", "0")
                            }
                            QualityOption.Kind.AUDIO_ORIGINAL -> {
                                addOption("-f", "ba[ext=m4a]/ba/b")
                                addOption("-x")
                            }
                            // whole posts are downloaded directly above, never through yt-dlp
                            QualityOption.Kind.POST -> addOption("-f", "b")
                        }
                    }
                }

                withUpdateRetry(app) { attempt ->
                    YoutubeDL.getInstance().execute(buildRequest(attempt), PROCESS_ID) { p, eta, line ->
                        if (p <= 0f) {
                            stageOf(line)?.let { status = it }
                        } else {
                            progress = (p / 100f).coerceIn(0f, 1f)
                            val parts = mutableListOf("Загрузка: ${p.toInt()}%")
                            speedOf(line)?.let { parts += it }
                            if (eta > 0) parts += "осталось ~${eta} с"
                            status = parts.joinToString(" • ")
                        }
                    }
                }

                status = "Сохраняю файл…"
                val files = tmp.listFiles().orEmpty()
                    .filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
                if (files.isEmpty()) throw IOException("Файл не найден после загрузки")
                val saved = files.map { file ->
                    if (folder != null) saveToFolder(app, file, folder) else saveToDownloads(app, file)
                }
                progress = 1f
                // The link stays in the field, so the same video can be fetched again (e.g. audio only)
                status = "Готово! Сохранено:\n" + saved.joinToString("\n") { it.where }
                lastSaved = saved
                showResult = true
                finishedInBackground(app, saved)
            } catch (e: Exception) {
                status = errorText(app, media.url, e)
                if (!appVisible && !cancelled) DownloadService.notifyFinished(app, "Не удалось скачать", status)
            } finally {
                tmp.deleteRecursively()
                busy = false
            }
        }
    }

    private fun finishedInBackground(app: Context, saved: List<SavedFile>) {
        if (!appVisible) {
            DownloadService.notifyFinished(
                app,
                if (saved.size > 1) "Скачано файлов: ${saved.size}" else "Файл скачан",
                saved.joinToString("\n") { it.where }
            )
        }
    }

    /**
     * Runs a yt-dlp step right away (no slow update check first). Only if it fails, updates
     * yt-dlp once and tries the same step again; a failed update is skipped silently.
     */
    private fun <T> withUpdateRetry(app: Context, step: (attempt: Int) -> T): T {
        try {
            return step(1)
        } catch (first: Exception) {
            if (cancelled) throw first
            val before = status
            status = "Не получилось — обновляю yt-dlp и пробую ещё раз…"
            try {
                YoutubeDL.getInstance().updateYoutubeDL(app)
            } catch (_: Exception) {
            }
            if (cancelled) throw first
            status = before
            return step(2)
        }
    }

    fun cancel() {
        if (!busy) return
        cancelled = true
        status = "Отменяю…"
        try {
            YoutubeDL.getInstance().destroyProcessById(PROCESS_ID)
        } catch (_: Exception) {
        }
    }

    /** Sites change often; updating yt-dlp fixes most "unable to extract" errors. */
    fun updateEngine(context: Context) {
        if (busy || !ready) return
        val app = context.applicationContext
        busy = true
        progress = 0f
        status = "Обновляю yt-dlp…"
        DownloadService.start(app)
        scope.launch {
            try {
                val result = YoutubeDL.getInstance().updateYoutubeDL(app)
                status = when (result?.toString()) {
                    "ALREADY_UP_TO_DATE" -> "У вас уже последняя версия yt-dlp."
                    "DONE" -> "yt-dlp обновлён."
                    else -> "Обновление завершено."
                }
            } catch (e: Exception) {
                // Not an error for the user: we simply keep the yt-dlp that is already installed
                status = "Обновление сейчас не требуется или недоступно — работаем на текущей версии yt-dlp."
            } finally {
                busy = false
            }
        }
    }

    private fun errorText(app: Context, link: String, e: Exception): String {
        val message = e.message ?: ""
        val instagram = link.contains("instagram.com", ignoreCase = true) || message.contains("[Instagram]")
        val loginProblem = listOf("No video formats", "login", "log in", "cookies", "rate-limit", "not available",
            "isn't available", "Requested content", "certain audiences")
            .any { message.contains(it, ignoreCase = true) }
        val ageLimited = listOf("certain audiences", "age-restricted", "age restricted")
            .any { message.contains(it, ignoreCase = true) }
        return when {
            cancelled -> "Отменено."
            instagram && ageLimited && !Cookies.isInstagramSignedIn(app) -> {
                needsInstagramLogin = true
                "У этого видео в Instagram ограничение по возрасту или по стране: Instagram показывает его только " +
                    "вошедшим в аккаунт взрослым пользователям. Без входа его не может скачать ни одна программа. " +
                    "Если нужно — нажмите «Войти в Instagram» ниже."
            }
            instagram && loginProblem && !Cookies.isInstagramSignedIn(app) -> {
                needsInstagramLogin = true
                "Не удалось скачать из Instagram ни одним способом. Обычно так бывает, если аккаунт закрытый, " +
                    "пост удалён, в нём только фото или есть ограничение по возрасту. " +
                    "Для закрытых аккаунтов можно войти в Instagram (кнопка ниже)."
            }
            instagram && loginProblem -> {
                needsInstagramLogin = true
                "Instagram не отдал видео. Возможно, это пост только с фото, видео удалено или аккаунт закрыт. " +
                    "Если с этой ссылкой всё в порядке — войдите в Instagram заново."
            }
            message.contains("403") ->
                "Ошибка: сайт отказал в доступе (403). Нажмите «Обновить yt-dlp» и попробуйте ещё раз."
            else -> "Ошибка: " + shortError(e)
        }
    }

    private fun shortError(e: Exception): String {
        val lines = (e.message ?: e.toString()).lines().map { it.trim() }.filter { it.isNotEmpty() }
        val line = lines.lastOrNull { it.startsWith("ERROR") } ?: lines.lastOrNull() ?: e.toString()
        return line.removePrefix("ERROR:").trim().take(300)
    }

    // ---------- Save folder ----------

    /** The folder the user picked earlier, or null for the default Downloads/VideoDownloader. */
    fun savedFolder(context: Context): Uri? {
        val text = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_FOLDER, null)
            ?: return null
        val uri = Uri.parse(text)
        val stillAllowed = context.contentResolver.persistedUriPermissions
            .any { it.uri == uri && it.isWritePermission }
        return if (stillAllowed) uri else null
    }

    fun setFolder(context: Context, uri: Uri?) {
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_FOLDER, uri?.toString()).apply()
    }

    fun folderLabel(uri: Uri?): String {
        if (uri == null) {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) "Загрузки/$FOLDER (по умолчанию)"
            else "Папка приложения (по умолчанию)"
        }
        val id = try {
            DocumentsContract.getTreeDocumentId(uri)
        } catch (_: Exception) {
            return uri.toString()
        }
        val volume = id.substringBefore(':')
        val path = id.substringAfter(':', "")
        val root = if (volume == "primary") "Память телефона" else "Карта памяти"
        return if (path.isEmpty()) root else "$root/$path"
    }

    private fun mimeOf(file: File): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase())
            ?: "application/octet-stream"

    /** Writes the finished file into a folder the user picked with the system folder picker. */
    private fun saveToFolder(context: Context, file: File, tree: Uri): SavedFile {
        val resolver = context.contentResolver
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val mime = mimeOf(file)
        val doc = DocumentsContract.createDocument(resolver, parent, mime, file.name)
            ?: throw IOException("Не удалось создать файл в выбранной папке")
        try {
            val out = resolver.openOutputStream(doc) ?: throw IOException("Не удалось открыть файл для записи")
            out.use { o -> file.inputStream().use { it.copyTo(o) } }
        } catch (e: Exception) {
            try {
                DocumentsContract.deleteDocument(resolver, doc)
            } catch (_: Exception) {
            }
            throw e
        }
        file.delete()
        return SavedFile(doc, file.name, mime, folderLabel(tree) + "/" + file.name)
    }

    /** Moves the finished file into the phone's public Downloads/VideoDownloader folder. */
    private fun saveToDownloads(context: Context, file: File): SavedFile {
        val mime = mimeOf(file)
        val isImage = mime.startsWith("image/")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            // photos go to Pictures (so they appear in the gallery), everything else to Downloads
            val baseDir = if (isImage) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_DOWNLOADS
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, baseDir + "/" + FOLDER)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = if (isImage) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val uri: Uri = resolver.insert(collection, values)
                ?: throw IOException("Не удалось создать файл в папке «Загрузки»")
            try {
                val out = resolver.openOutputStream(uri)
                    ?: throw IOException("Не удалось открыть файл для записи")
                out.use { o -> file.inputStream().use { it.copyTo(o) } }
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            file.delete()
            return SavedFile(uri, file.name, mime, (if (isImage) "Изображения" else "Загрузки") + "/$FOLDER/${file.name}")
        } else {
            // Android 9 and older: keep it in the app's own folder (no storage permission needed)
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), FOLDER)
            dir.mkdirs()
            val dest = File(dir, file.name)
            file.copyTo(dest, overwrite = true)
            file.delete()
            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", dest)
            return SavedFile(uri, file.name, mime, dest.absolutePath)
        }
    }
}
