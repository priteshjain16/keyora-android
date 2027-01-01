@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.vault.app

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.net.Uri
import android.os.*
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import android.graphics.RectF
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.KeyboardType
import com.tom_roush.pdfbox.text.TextPosition
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.graphics.ImageBitmap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.UUID

// Reads a picked file, enforces the size limit and stores it encrypted
fun Vault.attach(resolver: ContentResolver, uri: Uri): Att {
    val type = resolver.getType(uri) ?: ""
    val limit = when {
        type.startsWith("image/") -> 5
        type == "application/pdf" -> 10
        type.startsWith("audio/") -> 4
        type.startsWith("text/") -> 2
        else -> error("Only images, PDF, audio and text files are allowed")
    }
    val bytes = resolver.openInputStream(uri)!!.use { input ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(65536)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            require(out.size() <= limit * 1024 * 1024) { "File is larger than $limit MB" }
        }
        out.toByteArray()
    }
    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "File"
    return Att(UUID.randomUUID().toString(), name, type).also { writeFile(it.id, bytes) }
}

// In-app viewers work from memory: no decrypted copy is written to storage
@Composable
fun Viewer(name: String, type: String, bytes: ByteArray, active: () -> Unit, copy: (String) -> Unit, close: () -> Unit) {
    BackHandler(onBack = close)
    Column(Modifier.fillMaxSize().padding(8.dp), Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(close) { Icon(Icons.Rounded.Close, "Close") }
            Text(name, maxLines = 2)
        }
        when {
            type.startsWith("image/") -> Picture(bytes)
            type == "application/pdf" -> Pdf(bytes, copy, active)
            type.startsWith("text/") -> TextContent(remember { bytes.decodeToString() }, copy, active)
            else -> Audio(bytes, active)
        }
    }
}

@Composable
private fun Picture(bytes: ByteArray) {
    val result by produceState<Result<ImageBitmap>?>(null) {
        value = withContext(Dispatchers.Default) { runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                decoder.setTargetSampleSize(maxOf(1, maxOf(info.size.width, info.size.height) / 2048))
            }.asImageBitmap()
        } }
    }
    val image = result?.getOrNull()
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val state = rememberTransformableState { z, p, _ ->
        zoom = (zoom * z).coerceIn(1f, 6f)
        pan = if (zoom == 1f) Offset.Zero else pan + p
    }
    if (result == null) CircularProgressIndicator()
    else if (image == null) Text("Cannot show this image")
    else Image(image, null, Modifier.fillMaxSize().clipToBounds().transformable(state)
        .graphicsLayer(scaleX = zoom, scaleY = zoom, translationX = pan.x, translationY = pan.y))
}

private fun openPdf(context: Context, bytes: ByteArray): PdfRenderer {
    val thread = HandlerThread("pdf").apply { start() }
    val source = object : ProxyFileDescriptorCallback() {
        override fun onGetSize() = bytes.size.toLong()
        override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
            val n = minOf(size.toLong(), bytes.size - offset).toInt()
            if (n <= 0) return 0
            bytes.copyInto(data, 0, offset.toInt(), offset.toInt() + n)
            return n
        }
        override fun onRelease() { thread.quitSafely() }
    }
    val fd = context.getSystemService(StorageManager::class.java)
        .openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, source, Handler(thread.looper))
    return PdfRenderer(fd)
}

private class Hit(val page: Int, val box: RectF, val aspect: Float)

// Finds where each match sits on its page, as fractions of the page size
private fun find(bytes: ByteArray, query: String): List<Hit> {
    val hits = mutableListOf<Hit>()
    val stripper = object : PDFTextStripper() {
        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            var i = text.indexOf(query, ignoreCase = true)
            while (i >= 0 && i < textPositions.size) {
                val a = textPositions[i]
                val b = textPositions[minOf(i + query.length, textPositions.size) - 1]
                val w = currentPage.cropBox.width
                val h = currentPage.cropBox.height
                val box = RectF(a.getXDirAdj() / w, (a.getYDirAdj() - a.getHeightDir() * 1.2f) / h,
                    (b.getXDirAdj() + b.getWidthDirAdj()) / w, (a.getYDirAdj() + a.getHeightDir() * 0.3f) / h)
                hits.add(Hit(currentPageNo - 1, box, h / w))
                i = text.indexOf(query, i + query.length, ignoreCase = true)
            }
        }
    }
    stripper.sortByPosition = true
    PDDocument.load(bytes).use { stripper.getText(it) }
    return hits
}

@Composable
private fun Pages(bytes: ByteArray, hits: List<Hit>, current: Int, night: Boolean, state: LazyListState) {
    val context = LocalContext.current
    val pdf = remember { runCatching { openPdf(context, bytes) }.getOrNull() }
    if (pdf == null) { Text("Cannot open this PDF (it may be password protected)"); return }
    val count = remember { pdf.pageCount }
    val closed = remember { AtomicBoolean(false) }
    DisposableEffect(Unit) { onDispose { synchronized(pdf) { closed.set(true); pdf.close() } } }
    var zoom by remember { mutableStateOf(1f) }
    var jump by remember { mutableStateOf(false) }
    val across = rememberScrollState()
    val scope = rememberCoroutineScope()
    val inverted = remember {
        ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f)))
    }
    // Pinch or double-tap to zoom; one finger scrolls
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().background(Color(0xFF3A3A44))
        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { zoom = if (zoom > 1f) 1f else 2.5f }) }
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.size > 1) {
                        zoom = (zoom * event.calculateZoom()).coerceIn(1f, 5f)
                        event.changes.forEach { it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            }
        }) {
        val width = constraints.maxWidth
        val quality = if (zoom > 1.6f) 2160 else 1080
        LaunchedEffect(hits, current) {
            hits.getOrNull(current)?.let {
                state.animateScrollToItem(it.page, (it.box.top * it.aspect * width * zoom - 300).toInt().coerceAtLeast(0))
            }
        }
        LazyColumn(Modifier.horizontalScroll(across).width(maxWidth * zoom).fillMaxHeight(), state,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(count) { n ->
                val image by produceState<ImageBitmap?>(null, quality) {
                    value = withContext(Dispatchers.IO) {
                        synchronized(pdf) {
                            if (closed.get()) null else runCatching {
                                pdf.openPage(n).use { page ->
                                    val bitmap = Bitmap.createBitmap(quality, maxOf(1, quality * page.height / page.width), Bitmap.Config.ARGB_8888)
                                    bitmap.eraseColor(android.graphics.Color.WHITE)
                                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    bitmap.asImageBitmap()
                                }
                            }.getOrNull()
                        }
                    }
                }
                val ready = image
                if (ready != null) Image(ready, null, Modifier.fillMaxWidth().drawWithContent {
                    drawContent()
                    hits.forEachIndexed { i, hit ->
                        if (hit.page == n) drawRect(if (i == current) Color(0x99FF9800) else Color(0x6613D9E8),
                            Offset(hit.box.left * size.width, hit.box.top * size.height),
                            Size(hit.box.width() * size.width, hit.box.height() * size.height))
                    }
                }, contentScale = ContentScale.FillWidth, colorFilter = if (night) inverted else null)
                else Box(Modifier.fillMaxWidth().height(480.dp), Alignment.Center) { CircularProgressIndicator() }
            }
        }
        Surface(onClick = { jump = true }, modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp), shape = CircleShape) {
            Text("${state.firstVisibleItemIndex + 1} / $count", Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
    }
    if (jump) {
        var number by remember { mutableStateOf("") }
        AlertDialog({ jump = false }, {
            TextButton({
                number.toIntOrNull()?.let { scope.launch { state.scrollToItem(it.coerceIn(1, count) - 1) } }
                jump = false
            }) { Text("Go") }
        }, title = { Text("Go to page") }, text = {
            OutlinedTextField(number, { number = it }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        })
    }
}

private fun clock(ms: Float) = "%d:%02d".format(ms.toInt() / 60000, ms.toInt() / 1000 % 60)

@Composable
private fun Audio(bytes: ByteArray, active: () -> Unit, compact: Boolean = false) {
    val player = remember { MediaPlayer() }
    var total by remember { mutableStateOf(0f) }
    var playing by remember { mutableStateOf(false) }
    var at by remember { mutableStateOf(0f) }
    var drag by remember { mutableStateOf<Float?>(null) }
    // Stop sound as soon as the app leaves the screen
    val activity = LocalContext.current as ComponentActivity
    DisposableEffect(Unit) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && total > 0 && player.isPlaying) player.pause()
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(Unit) {
        runCatching {
            player.setDataSource(object : MediaDataSource() {
                override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                    if (position >= bytes.size) return -1
                    val n = minOf(size.toLong(), bytes.size - position).toInt()
                    bytes.copyInto(buffer, offset, position.toInt(), position.toInt() + n)
                    return n
                }
                override fun getSize() = bytes.size.toLong()
                override fun close() {}
            })
            player.setOnPreparedListener { total = maxOf(1, it.duration).toFloat() }
            player.setOnErrorListener { _, _, _ -> total = -1f; true }
            player.prepareAsync()
        }.onFailure { total = -1f }
        onDispose { player.release() }
    }
    LaunchedEffect(total) {
        while (total > 0) {
            playing = player.isPlaying
            at = player.currentPosition.toFloat()
            if (playing) active()
            delay(250)
        }
    }
    fun seek(ms: Float) { at = ms.coerceIn(0f, total); player.seekTo(at.toInt()) }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
        if (!compact) Icon(Icons.Rounded.MusicNote, null, Modifier.size(96.dp), MaterialTheme.colorScheme.primary)
        if (total > 0) {
            Slider(drag ?: at, { drag = it }, valueRange = 0f..total, onValueChangeFinished = { drag?.let { seek(it) }; drag = null })
            Text("${clock(drag ?: at)} / ${clock(total)}")
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ seek(player.currentPosition - 10_000f) }) { Icon(Icons.Rounded.Replay10, "Back 10 seconds", Modifier.size(36.dp)) }
                FilledIconButton({
                    if (player.isPlaying) player.pause() else { pauseAudio(); player.start(); nowPlaying = player }
                    playing = player.isPlaying
                }, Modifier.size(if (compact) 56.dp else 72.dp)) {
                    Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play or pause", Modifier.size(40.dp))
                }
                IconButton({ seek(player.currentPosition + 10_000f) }) { Icon(Icons.Rounded.Forward10, "Forward 10 seconds", Modifier.size(36.dp)) }
            }
        } else Text(if (total < 0) "Cannot play this file" else "Loading")
    }
}

@Composable
private fun Pdf(bytes: ByteArray, copy: (String) -> Unit, active: () -> Unit) {
    val context = LocalContext.current
    remember { PDFBoxResourceLoader.init(context.applicationContext); true }
    var asText by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var night by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var current by remember { mutableStateOf(0) }
    val state = rememberLazyListState()
    val hits by produceState(emptyList<Hit>(), query) {
        value = emptyList()
        current = 0
        if (query.isNotBlank()) {
            delay(400)
            value = withContext(Dispatchers.IO) { runCatching { find(bytes, query) }.getOrDefault(emptyList()) }
        }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.End) {
        IconButton({ searching = !searching; query = ""; asText = false }) { Icon(Icons.Rounded.Search, "Search") }
        IconButton({ asText = !asText; searching = false; query = "" }) { Icon(Icons.Rounded.TextFields, "Select and copy text") }
        IconButton({ night = !night }) { Icon(Icons.Rounded.DarkMode, "Night reading") }
    }
    if (searching) Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(query, { query = it; active() }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Find in PDF") })
        Text(if (hits.isEmpty()) "0" else "${current + 1}/${hits.size}", Modifier.padding(start = 8.dp))
        IconButton({ if (hits.isNotEmpty()) current = (current - 1).mod(hits.size) }) { Icon(Icons.Rounded.KeyboardArrowUp, "Previous") }
        IconButton({ if (hits.isNotEmpty()) current = (current + 1).mod(hits.size) }) { Icon(Icons.Rounded.KeyboardArrowDown, "Next") }
    }
    if (!asText) Pages(bytes, hits, current, night, state) else {
        val text by produceState<String?>(null) {
            value = withContext(Dispatchers.IO) {
                runCatching { PDDocument.load(bytes).use { PDFTextStripper().getText(it) } }.getOrDefault("")
            }
        }
        val found = text
        if (found == null) CircularProgressIndicator()
        else if (found.isBlank()) Text("No readable text. This may be a scanned PDF.")
        else TextContent(found, copy, active)
    }
}

private fun mark(line: String, query: String) = buildAnnotatedString {
    append(line)
    if (query.isNotEmpty()) {
        var i = line.indexOf(query, ignoreCase = true)
        while (i >= 0) {
            addStyle(SpanStyle(background = Color(0xFF13D9E8), color = Color.Black), i, i + query.length)
            i = line.indexOf(query, i + query.length, true)
        }
    }
}

@Composable
private fun TextContent(text: String, copy: (String) -> Unit, active: () -> Unit) {
    val lines = remember(text) { text.lines().flatMap { if (it.isEmpty()) listOf("") else it.chunked(1000) } }
    var query by remember { mutableStateOf("") }
    var current by remember { mutableStateOf(0) }
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val hits = remember(query, lines) { if (query.isEmpty()) emptyList() else lines.indices.filter { lines[it].contains(query, true) } }
    LaunchedEffect(hits) { current = 0; hits.firstOrNull()?.let { state.scrollToItem(it) } }
    fun jump(step: Int) {
        if (hits.isEmpty()) return
        current = (current + step).mod(hits.size)
        scope.launch { state.animateScrollToItem(hits[current]) }
    }
    OutlinedTextField(query, { query = it; active() }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Search") })
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (query.isEmpty()) "" else "${hits.size} matching lines", Modifier.weight(1f))
        IconButton({ jump(-1) }) { Icon(Icons.Rounded.KeyboardArrowUp, "Previous match") }
        IconButton({ jump(1) }) { Icon(Icons.Rounded.KeyboardArrowDown, "Next match") }
        TextButton({ copy(text.take(200_000)) }) { Text(if (text.length > 200_000) "Copy first part" else "Copy all") }
    }
    SelectionContainer {
        LazyColumn(Modifier.fillMaxSize(), state) { items(lines.size) { Text(mark(lines[it], query)) } }
    }
}

private var nowPlaying: MediaPlayer? = null
fun pauseAudio() { runCatching { nowPlaying?.let { if (it.isPlaying) it.pause() } } }

@Composable
fun InlineAudio(id: String, load: () -> ByteArray, active: () -> Unit) {
    val bytes by produceState<ByteArray?>(null, id) {
        value = withContext(Dispatchers.IO) { runCatching { load() }.getOrDefault(ByteArray(0)) }
    }
    bytes?.let { Audio(it, active, compact = true) }
}

@Composable
fun Thumbnail(id: String, load: () -> ByteArray) {
    val image by produceState<ImageBitmap?>(null, id) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(load()))) { decoder, info, _ ->
                    decoder.setTargetSampleSize(maxOf(1, maxOf(info.size.width, info.size.height) / 800))
                }.asImageBitmap()
            }.getOrNull()
        }
    }
    val ready = image
    if (ready != null) Image(ready, "Preview", Modifier.fillMaxWidth().height(180.dp), contentScale = ContentScale.Crop)
    else Box(Modifier.fillMaxWidth().height(180.dp), Alignment.Center) { CircularProgressIndicator() }
}
