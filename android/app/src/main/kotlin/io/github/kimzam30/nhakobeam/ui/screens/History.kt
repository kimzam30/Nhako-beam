// History: every transfer that ended, grouped by day, newest first, and the details sheet for one.
// The Compose twin of desktop/src/screens/History.svelte.
package io.github.kimzam30.nhakobeam.ui.screens

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.kimzam30.nhakobeam.design.NhakoMotion
import io.github.kimzam30.nhakobeam.design.NhakoRadius
import io.github.kimzam30.nhakobeam.design.NhakoSpace
import io.github.kimzam30.nhakobeam.design.NhakoType
import io.github.kimzam30.nhakobeam.model.HistoryEntry
import io.github.kimzam30.nhakobeam.model.Side
import io.github.kimzam30.nhakobeam.model.TransferDirection
import io.github.kimzam30.nhakobeam.model.TransferError
import io.github.kimzam30.nhakobeam.model.TransferStatus
import io.github.kimzam30.nhakobeam.state.AppState
import io.github.kimzam30.nhakobeam.state.Screen
import io.github.kimzam30.nhakobeam.state.Sheet
import io.github.kimzam30.nhakobeam.ui.Copy.t
import io.github.kimzam30.nhakobeam.ui.components.Bolt
import io.github.kimzam30.nhakobeam.ui.components.BoltMode
import io.github.kimzam30.nhakobeam.ui.components.ButtonSize
import io.github.kimzam30.nhakobeam.ui.components.ButtonVariant
import io.github.kimzam30.nhakobeam.ui.components.FILES_PAGE
import io.github.kimzam30.nhakobeam.ui.components.MoreFiles
import io.github.kimzam30.nhakobeam.ui.components.NButton
import io.github.kimzam30.nhakobeam.ui.components.NIconButton
import io.github.kimzam30.nhakobeam.ui.components.RouteBadge
import io.github.kimzam30.nhakobeam.ui.components.Separator
import io.github.kimzam30.nhakobeam.ui.components.pressScale
import io.github.kimzam30.nhakobeam.ui.dayLabel
import io.github.kimzam30.nhakobeam.ui.dayStart
import io.github.kimzam30.nhakobeam.ui.formatBytes
import io.github.kimzam30.nhakobeam.ui.formatDuration
import io.github.kimzam30.nhakobeam.ui.formatSpeed
import io.github.kimzam30.nhakobeam.ui.isLink
import io.github.kimzam30.nhakobeam.ui.middleTruncate
import io.github.kimzam30.nhakobeam.ui.summarize
import io.github.kimzam30.nhakobeam.ui.summarizeFiles
import io.github.kimzam30.nhakobeam.ui.theme.IconWeight
import io.github.kimzam30.nhakobeam.ui.theme.Nhako
import io.github.kimzam30.nhakobeam.ui.theme.PhIcon
import io.github.kimzam30.nhakobeam.ui.theme.style
import io.github.kimzam30.nhakobeam.ui.timeOfDay
import io.github.kimzam30.nhakobeam.ui.withTap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Small bounded cache (4 MB max) for received file thumbnails in History. */
private val historyThumbCache = object : android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(4 * 1024) {
    override fun sizeOf(key: String, value: androidx.compose.ui.graphics.ImageBitmap): Int =
        ((value.width.toLong() * value.height.toLong() * 4L) / 1024L).toInt().coerceAtLeast(1)
}

private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
private val VIDEO_EXTS = setOf("mp4", "mov", "mkv", "webm", "3gp", "avi", "m4v")

private fun isImageName(name: String): Boolean =
    name.substringAfterLast('.', "").lowercase() in IMAGE_EXTS

private fun isVideoName(name: String): Boolean =
    name.substringAfterLast('.', "").lowercase() in VIDEO_EXTS

private fun isMediaName(name: String): Boolean = isImageName(name) || isVideoName(name)

@Composable
private fun rememberHistoryPreview(file: io.github.kimzam30.nhakobeam.model.FileItem?): androidx.compose.ui.graphics.ImageBitmap? {
    if (file == null) return null
    val context = LocalContext.current
    val cacheKey = "${file.name}:${file.size}"
    val bmp by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(
        initialValue = historyThumbCache.get(cacheKey),
        key1 = cacheKey,
    ) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            io.github.kimzam30.nhakobeam.ui.components.thumbBitmap(file.thumb)?.also {
                historyThumbCache.put(cacheKey, it)
                return@withContext it
            }
            if (!isMediaName(file.name)) return@withContext null
            val video = isVideoName(file.name)
            val decoded = runCatching {
                val direct = java.io.File(
                    android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS),
                    "Nhako Beam/${file.name}",
                )
                if (direct.isFile && direct.canRead()) {
                    if (video) decodeVideoFile(direct) else decodeSampledFile(direct)
                } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    val cr = context.contentResolver
                    val collection = if (video) android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                        else android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
                    val uri = queryMediaUri(cr, collection, file.name)
                        ?: queryMediaUri(cr, android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, file.name)
                    if (uri != null) {
                        if (video) decodeVideoUri(context, uri) else decodeSampledUri(cr, uri)
                    } else null
                } else null
            }.getOrNull()
            decoded?.also { historyThumbCache.put(cacheKey, it) }
        }
    }
    return bmp
}

private fun queryMediaUri(cr: android.content.ContentResolver, collection: android.net.Uri, name: String): android.net.Uri? =
    cr.query(
        collection,
        arrayOf(android.provider.MediaStore.MediaColumns._ID),
        "${android.provider.MediaStore.MediaColumns.DISPLAY_NAME} = ?",
        arrayOf(name),
        "${android.provider.MediaStore.MediaColumns.DATE_MODIFIED} DESC",
    )?.use { cur ->
        if (cur.moveToFirst()) android.content.ContentUris.withAppendedId(collection, cur.getLong(0)) else null
    }

private fun decodeVideoFile(file: java.io.File): androidx.compose.ui.graphics.ImageBitmap? {
    val bmp = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
        runCatching { android.media.ThumbnailUtils.createVideoThumbnail(file, android.util.Size(200, 200), null) }.getOrNull()
    } else null
    if (bmp != null) return bmp.asImageBitmap()
    val mmr = android.media.MediaMetadataRetriever()
    return try {
        mmr.setDataSource(file.absolutePath)
        mmr.getFrameAtTime(0)?.asImageBitmap()
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { mmr.release() }
    }
}

private fun decodeVideoUri(context: android.content.Context, uri: android.net.Uri): androidx.compose.ui.graphics.ImageBitmap? {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
        runCatching { context.contentResolver.loadThumbnail(uri, android.util.Size(200, 200), null) }
            .getOrNull()?.let { return it.asImageBitmap() }
    }
    val mmr = android.media.MediaMetadataRetriever()
    return try {
        mmr.setDataSource(context, uri)
        mmr.getFrameAtTime(0)?.asImageBitmap()
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { mmr.release() }
    }
}

private fun decodeSampledFile(file: java.io.File): androidx.compose.ui.graphics.ImageBitmap? {
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val sample = (maxOf(bounds.outWidth, bounds.outHeight) / 200).coerceAtLeast(1)
    val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
    return android.graphics.BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
}

private fun decodeSampledUri(cr: android.content.ContentResolver, uri: android.net.Uri): androidx.compose.ui.graphics.ImageBitmap? {
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    cr.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val sample = (maxOf(bounds.outWidth, bounds.outHeight) / 200).coerceAtLeast(1)
    val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
    return cr.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, opts)?.asImageBitmap() }
}

/** [now] decides what "Today" is (fixed in the screenshot tests). */
@Composable
fun HistoryScreen(app: AppState, now: Long = System.currentTimeMillis()) {
    val c = Nhako.colors
    BackHandler { app.navigate(Screen.Home) }
    val is24 = DateFormat.is24HourFormat(LocalContext.current)
    val groups = app.history.groupBy { dayStart(it.finishedAt) }.toList()
    // Rows come in one after another the first time; later ones just appear.
    val order = remember { mutableMapOf<String, Int>() }
    app.history.forEach { order.getOrPut(it.id) { order.size } }

    Column(
        Modifier.fillMaxSize().background(c.canvas).windowInsetsPadding(WindowInsets.statusBars),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(start = NhakoSpace.s3, end = NhakoSpace.s4, top = NhakoSpace.s3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NIconButton("caret-left", t("settings.back"), { app.navigate(Screen.Home) }, size = 24.dp, weight = IconWeight.Bold)
            BasicText(t("history.title"), Modifier.weight(1f), style = NhakoType.title1.style(c.textPrimary))
            if (app.history.isNotEmpty()) {
                NButton(t("history.clear"), { app.sheet = Sheet.ConfirmClearHistory }, variant = ButtonVariant.Plain, size = ButtonSize.Sm)
            }
        }
        if (app.history.isEmpty()) {
            Rise(0, Modifier.fillMaxWidth().padding(top = NhakoSpace.s9)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = NhakoSpace.s7), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(NhakoSpace.s4)) {
                    // The bolt asleep: nothing sent or received yet.
                    io.github.kimzam30.nhakobeam.stage.Mascot3D(io.github.kimzam30.nhakobeam.stage.MascotState.Asleep, 150.dp, t("history.empty"), width = 170.dp)
                    BasicText(t("history.empty"), style = NhakoType.callout.style(c.textSecondary).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center))
                }
            }
            return@Column
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(
                start = NhakoSpace.s5, end = NhakoSpace.s5, top = NhakoSpace.s5,
                bottom = NhakoSpace.s9 + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            ),
        ) {
            groups.forEachIndexed { g, (day, entries) ->
                item(key = "day-$day") {
                    Rise(order[entries.first().id] ?: 0, Modifier.animateItem().widthIn(max = 640.dp).fillMaxWidth().padding(top = if (g > 0) NhakoSpace.s6 else 0.dp)) {
                        BasicText(
                            dayLabel(day, now, t("history.today"), t("history.yesterday")),
                            Modifier.padding(start = NhakoSpace.s2, bottom = NhakoSpace.s3),
                            style = NhakoType.footnote.style(c.textSecondary).copy(fontWeight = FontWeight(600)),
                        )
                    }
                }
                items(entries, key = { it.id }) { e ->
                    val first = e.id == entries.first().id
                    val last = e.id == entries.last().id
                    val shape = RoundedCornerShape(
                        topStart = if (first) NhakoRadius.lg else 0.dp, topEnd = if (first) NhakoRadius.lg else 0.dp,
                        bottomStart = if (last) NhakoRadius.lg else 0.dp, bottomEnd = if (last) NhakoRadius.lg else 0.dp,
                    )
                    Rise(order[e.id] ?: 0, Modifier.animateItem()) {
                        Column(Modifier.widthIn(max = 640.dp).clip(shape).background(c.surface)) {
                            if (!first) Separator(Modifier.padding(start = NhakoSpace.s5 + 36.dp + NhakoSpace.s4))
                            HistoryRow(e, is24) { app.sheet = if (e.text != null && e.status == io.github.kimzam30.nhakobeam.model.TransferStatus.Done) Sheet.TextSheet(e.id) else Sheet.HistoryItem(e.id) }
                        }
                    }
                }
            }
        }
    }
}

/** Rises 12 dp and fades in, [order] steps late (the stagger stops after a few rows). */
@Composable
private fun Rise(order: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val reduced = Nhako.reducedMotion
    val enter = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        delay((order.coerceAtMost(NhakoMotion.staggerMaxItems) * NhakoMotion.staggerStepMs).toLong())
        enter.animateTo(1f, NhakoMotion.smooth.spec())
    }
    Box(modifier.graphicsLayer { translationY = (1 - enter.value) * 12.dp.toPx(); alpha = enter.value.coerceIn(0f, 1f) }) { content() }
}

private fun statusText(e: HistoryEntry): String? = when (e.status) {
    TransferStatus.Failed -> t("history.status.failed")
    TransferStatus.Cancelled -> t("history.status.cancelled")
    TransferStatus.Declined -> t("history.status.declined")
    else -> null
}

@Composable
private fun HistoryRow(e: HistoryEntry, is24: Boolean, onClick: () -> Unit) {
    val c = Nhako.colors
    val press = remember { MutableInteractionSource() }
    val status = statusText(e)
    val receive = e.direction == TransferDirection.Receive
    val (bg, fg) = when {
        status != null -> c.fill to c.textTertiary
        receive -> c.successSubtle to c.success
        else -> c.accentSubtle to c.accentText
    }
    val previewFile = remember(e.id) {
        if (receive && status == null) e.files.firstOrNull { it.thumb != null || isMediaName(it.name) } else null
    }
    val thumb = rememberHistoryPreview(previewFile)
    Row(
        Modifier.fillMaxWidth().pressScale(press).clickable(press, null, role = Role.Button, onClick = withTap(onClick))
            .padding(horizontal = NhakoSpace.s5, vertical = NhakoSpace.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (thumb != null) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(c.surfaceRaised)) {
                androidx.compose.foundation.Image(
                    bitmap = thumb,
                    contentDescription = previewFile?.name,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (e.files.size > 1) {
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .background(androidx.compose.ui.graphics.Color(0xCC0A0D16), RoundedCornerShape(topStart = 6.dp))
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    ) {
                        BasicText(
                            "+${e.files.size - 1}",
                            style = NhakoType.caption.style(androidx.compose.ui.graphics.Color.White).copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }
        } else {
            Box(Modifier.size(42.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
                PhIcon(if (receive) "download-simple" else "upload-simple", size = 18.dp, tint = fg)
            }
        }
        Spacer(Modifier.width(NhakoSpace.s4))
        Column(Modifier.weight(1f)) {
            BasicText(summarize(e.files, e.text), style = NhakoType.body.style(c.textPrimary).copy(fontWeight = FontWeight(500)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(
                "${t(if (receive) "history.received" else "history.sent", "device" to e.deviceName)} · ${e.text?.let { t(if (isLink(it)) "staged.link" else "staged.text") } ?: formatBytes(e.totalBytes)}",
                style = NhakoType.footnote.style(c.textSecondary), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(NhakoSpace.s3))
        Column(horizontalAlignment = Alignment.End) {
            BasicText(timeOfDay(e.finishedAt, is24), style = NhakoType.footnote.style(c.textSecondary))
            if (status != null) {
                BasicText(status, style = NhakoType.caption.style(if (e.status == TransferStatus.Failed) c.danger else c.textTertiary).copy(fontWeight = FontWeight(600)))
            }
        }
    }
}

/** The details sheet's content: how it ended, when, with whom, how fast, and the files. */
@Composable
fun ColumnScope.HistoryDetails(e: HistoryEntry, now: Long = System.currentTimeMillis()) {
    val c = Nhako.colors
    val is24 = DateFormat.is24HourFormat(LocalContext.current)
    val done = e.status == TransferStatus.Done
    val headline = when (e.status) {
        TransferStatus.Done -> t(if (e.direction == TransferDirection.Send) "transfer.done.sent" else "transfer.done.received", "device" to e.deviceName)
        TransferStatus.Declined -> t(if (e.error == TransferError.NotAllowed) "send.notAllowed" else "send.declined", "device" to e.deviceName)
        TransferStatus.Cancelled -> if (e.cancelledBy == Side.Peer) t("transfer.cancelled.byOther", "device" to e.deviceName) else t("transfer.cancelled.byYou")
        else -> t("history.status.failed")
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        PhIcon(
            when (e.status) {
                TransferStatus.Done -> "check-circle"
                TransferStatus.Failed -> "warning-circle"
                else -> "x-circle"
            },
            size = 18.dp, tint = if (done) c.success else c.textSecondary, weight = IconWeight.Fill,
        )
        Spacer(Modifier.width(NhakoSpace.s2))
        BasicText(headline, style = NhakoType.callout.style(if (done) c.success else c.textSecondary).copy(fontWeight = FontWeight(500)))
    }
    Spacer(Modifier.height(NhakoSpace.s4))
    var i = 0
    Fact(i++, t("history.detail.when"), "${dayLabel(e.finishedAt, now, t("history.today"), t("history.yesterday"))}, ${timeOfDay(e.finishedAt, is24)}")
    Fact(i++, t("history.detail.device"), e.deviceName)
    Fact(i++, t("history.detail.route"), null) { RouteBadge(e.route) }
    Fact(
        i++, t("history.detail.size"),
        if (e.doneBytes < e.totalBytes) t("history.detail.partial", "done" to formatBytes(e.doneBytes), "total" to formatBytes(e.totalBytes)) else formatBytes(e.totalBytes),
    )
    if (e.doneBytes > 0) Fact(i++, t("history.detail.duration"), formatDuration(e.finishedAt - e.startedAt))
    if (e.averageSpeed > 0) Fact(i, t("history.detail.speed"), formatSpeed(e.averageSpeed))
    if (e.direction == TransferDirection.Receive && done) {
        val previewFiles = remember(e.id) { e.files.filter { it.thumb != null || isMediaName(it.name) }.take(4) }
        if (previewFiles.isNotEmpty()) {
            Spacer(Modifier.height(NhakoSpace.s4))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NhakoSpace.s2)) {
                previewFiles.forEach { pf ->
                    val bmp = rememberHistoryPreview(pf)
                    if (bmp != null) {
                        androidx.compose.foundation.Image(
                            bitmap = bmp,
                            contentDescription = pf.name,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.size(68.dp).clip(RoundedCornerShape(12.dp)).background(c.surfaceRaised),
                        )
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(NhakoSpace.s5))
    BasicText(t("transfer.files"), style = NhakoType.footnote.style(c.textSecondary).copy(fontWeight = FontWeight(600)))
    Spacer(Modifier.height(NhakoSpace.s2))
    var shown by remember(e.id) { mutableIntStateOf(FILES_PAGE) }
    e.files.take(shown).forEach { f ->
        Row(Modifier.fillMaxWidth().padding(vertical = NhakoSpace.s2)) {
            FileName(f, Modifier.weight(1f))
            BasicText(formatBytes(f.size), style = NhakoType.callout.style(c.textSecondary))
        }
    }
    MoreFiles(e.files.size, shown) { shown += FILES_PAGE }
}

@Composable
private fun Fact(order: Int, label: String, value: String?, content: (@Composable () -> Unit)? = null) {
    val c = Nhako.colors
    Rise(order) {
        Column {
            Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(label, Modifier.weight(1f), style = NhakoType.callout.style(c.textSecondary))
                if (value != null) BasicText(value, style = NhakoType.callout.style(c.textPrimary), maxLines = 1, overflow = TextOverflow.Ellipsis)
                content?.invoke()
            }
            Separator()
        }
    }
}
