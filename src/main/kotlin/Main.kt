import androidx.compose.foundation.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.roundToInt

// ── Catppuccin Mocha palette ────────────────────────────────────────────────
private val BG       = Color(0xFF1E1E2E)
private val SURFACE  = Color(0xFF313244)
private val SURFACE2 = Color(0xFF45475A)
private val ACCENT   = Color(0xFF89B4FA)
private val GREEN    = Color(0xFFA6E3A1)
private val RED      = Color(0xFFF38BA8)
private val YELLOW   = Color(0xFFF9E2AF)
private val TEXT     = Color(0xFFCDD6F4)
private val SUBTEXT  = Color(0xFF6C7086)

fun main() = application {
    val scope = rememberCoroutineScope()

    // Shared state lifted so Window's onKeyEvent can paste into it
    var images by remember { mutableStateOf(listOf<String>()) }
    var status by remember { mutableStateOf("就緒 · 上傳 / ⌘V 貼上 / 拖曳排序") }

    fun paste() {
        val pasted = readClipboardAsImagePaths().filter { it !in images }
        status = if (pasted.isNotEmpty()) {
            images = images + pasted
            "已貼上 ${pasted.size} 張，共 ${images.size} 張"
        } else "剪貼簿沒有可用的圖片"
    }

    Window(
        onCloseRequest = ::exitApplication,
        title = "截圖合併工具",
        state = rememberWindowState(width = 980.dp, height = 700.dp),
        onKeyEvent = { event ->
            if (event.type == KeyEventType.KeyDown &&
                (event.isMetaPressed || event.isCtrlPressed) &&
                event.key == Key.V
            ) {
                paste(); true
            } else false
        }
    ) {
        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = ACCENT, secondary = GREEN,
                surface = SURFACE, background = BG,
                onPrimary = Color(0xFF1E1E2E),
                onSurface = TEXT, onBackground = TEXT,
                error = RED
            )
        ) {
            AppContent(
                images = images,
                onImagesChanged = { images = it },
                status = status,
                onStatusChanged = { status = it },
                scope = scope
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
private fun AppContent(
    images: List<String>,
    onImagesChanged: (List<String>) -> Unit,
    status: String,
    onStatusChanged: (String) -> Unit,
    scope: CoroutineScope
) {
    var outputPath by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    var direction by remember { mutableStateOf("+append") }
    var merging by remember { mutableStateOf(false) }

    val imagesRef by rememberUpdatedState(images)
    val onImagesRef by rememberUpdatedState(onImagesChanged)
    val onStatusRef by rememberUpdatedState(onStatusChanged)

    LaunchedEffect(images, direction) {
        if (images.size < 2) {
            preview = null
            outputPath = null
            merging = false
            return@LaunchedEffect
        }
        delay(150) // debounce rapid changes (drag reorder)
        merging = true
        onStatusChanged("合併中⋯")
        val result = mergeImages(images, direction)
        if (result != null) {
            outputPath = result
            preview = loadImage(result)
            val dirLabel = if (direction == "+append") "水平" else "垂直"
            onStatusChanged("合併成功！${images.size} 張 · $dirLabel")
        } else {
            onStatusChanged("合併失敗，請確認圖片格式是否支援")
        }
        merging = false
    }
    val dropTarget = remember {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val t = event.awtTransferable
                if (!t.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) return false
                @Suppress("UNCHECKED_CAST")
                val files = t.getTransferData(DataFlavor.javaFileListFlavor) as List<File>
                val cur = imagesRef
                val added = files
                    .filter { it.isFile && isImageName(it.name) }
                    .map { it.absolutePath }
                    .filter { it !in cur }
                if (added.isNotEmpty()) {
                    onImagesRef(cur + added)
                    onStatusRef("已拖入 ${added.size} 張，共 ${cur.size + added.size} 張")
                } else {
                    onStatusRef("沒有可用的圖片檔")
                }
                return true
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(BG).padding(20.dp)
            .dragAndDropTarget(
                shouldStartDragAndDrop = { event ->
                    event.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)
                },
                target = dropTarget
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("截圖合併工具", color = TEXT, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("⌘V 貼上 · 拖曳排序", color = SUBTEXT, fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 4.dp))
        }

        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ImageListPanel(
                images = images,
                onImagesChanged = onImagesChanged,
                onPreview = { path ->
                    scope.launch(Dispatchers.IO) {
                        val bmp = loadImage(path)
                        withContext(Dispatchers.Main) { preview = bmp }
                    }
                },
                modifier = Modifier.width(270.dp).fillMaxHeight()
            )

            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Direction selector
                Surface(color = SURFACE, shape = RoundedCornerShape(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("合併方向：", color = TEXT, fontSize = 13.sp,
                            modifier = Modifier.padding(end = 8.dp))
                        listOf("+append" to "水平 →", "-append" to "垂直 ↓").forEach { (v, label) ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { direction = v }
                            ) {
                                RadioButton(
                                    selected = direction == v,
                                    onClick = { direction = v },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = ACCENT,
                                        unselectedColor = SUBTEXT
                                    )
                                )
                                Text(label, color = TEXT, fontSize = 13.sp)
                                Spacer(Modifier.width(12.dp))
                            }
                        }
                    }
                }

                // Preview
                Surface(
                    color = SURFACE,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize().padding(8.dp)
                            .background(BG, RoundedCornerShape(6.dp))
                    ) {
                        val bmp = preview
                        if (bmp != null) {
                            Image(
                                painter = BitmapPainter(bmp),
                                contentDescription = "合併預覽",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().padding(8.dp)
                            )
                        } else {
                            Text(
                                "合併後的圖片將顯示在此",
                                color = SUBTEXT, fontSize = 15.sp
                            )
                        }
                    }
                }

                // Action buttons
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AppButton("上傳圖片", SURFACE2, TEXT) {
                        val picked = pickFiles()
                        val added = picked.filter { it !in images }
                        if (added.isNotEmpty()) {
                            onImagesChanged(images + added)
                            onStatusChanged("已加入 ${added.size} 張，共 ${images.size + added.size} 張")
                        }
                    }
                    AppButton("合併圖片", ACCENT, Color(0xFF1E1E2E),
                        enabled = outputPath != null && !merging) {
                        outputPath?.let { path ->
                            scope.launch {
                                val bmp = withContext(Dispatchers.IO) { loadImage(path) }
                                preview = bmp
                                onStatusChanged("已顯示合併結果")
                            }
                        }
                    }
                    AppButton("複製合併圖片", GREEN, Color(0xFF1E1E2E),
                        enabled = outputPath != null && !merging) {
                        outputPath?.let {
                            onStatusChanged(
                                if (copyToClipboard(it))
                                    "已複製到剪貼簿！可直接貼上到 Slack、Notion⋯"
                                else "複製失敗"
                            )
                        }
                    }
                    AppButton("另存新檔", YELLOW, Color(0xFF1E1E2E),
                        enabled = outputPath != null && !merging) {
                        outputPath?.let { src ->
                            val dest = pickSavePath()
                            if (dest != null) {
                                File(src).copyTo(File(dest), overwrite = true)
                                onStatusChanged("已儲存至 $dest")
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    AppButton("清除全部", RED, Color(0xFF1E1E2E)) {
                        onImagesChanged(emptyList())
                        outputPath = null
                        preview = null
                        onStatusChanged("就緒 · 上傳 / ⌘V 貼上 / 拖曳排序")
                    }
                }
            }
        }

        // Status bar
        Surface(color = SURFACE, shape = RoundedCornerShape(6.dp)) {
            Text(
                status, color = SUBTEXT, fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ImageListPanel(
    images: List<String>,
    onImagesChanged: (List<String>) -> Unit,
    onPreview: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedPath by remember { mutableStateOf<String?>(null) }
    var draggingPath by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableStateOf(0f) }
    val density = LocalDensity.current
    val rowHeightDp = 64.dp
    val rowHeightPx = with(density) { rowHeightDp.toPx() }

    // Keep latest references inside pointerInput's non-restarting coroutine
    val latestImages by rememberUpdatedState(images)
    val latestOnChanged by rememberUpdatedState(onImagesChanged)

    // If the dragged item gets removed externally, cancel the drag state
    LaunchedEffect(images) {
        if (draggingPath != null && draggingPath !in images) {
            draggingPath = null
            dragOffsetY = 0f
        }
        if (selectedPath != null && selectedPath !in images) {
            selectedPath = null
        }
    }

    val selectedIdx = selectedPath?.let { images.indexOf(it) } ?: -1
    val draggingFrom = draggingPath?.let { images.indexOf(it) }?.takeIf { it >= 0 }
    val draggingTo = draggingFrom?.let { from ->
        (from + (dragOffsetY / rowHeightPx).roundToInt()).coerceIn(0, images.size - 1)
    }

    Surface(color = SURFACE, shape = RoundedCornerShape(8.dp), modifier = modifier) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "已選圖片 (${images.size})",
                color = TEXT, fontSize = 13.sp, fontWeight = FontWeight.Bold
            )

            Box(
                modifier = Modifier.weight(1f).fillMaxWidth()
                    .background(BG, RoundedCornerShape(6.dp))
            ) {
                if (images.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("⌘V 貼上圖片", color = SUBTEXT, fontSize = 13.sp)
                        Spacer(Modifier.height(6.dp))
                        Text("或拖移圖片到這裡", color = SUBTEXT, fontSize = 13.sp)
                    }
                    return@Box
                }
                val listState = rememberLazyListState()
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(4.dp)
                ) {
                    itemsIndexed(images, key = { _, path -> path }) { idx, path ->
                        val isSelected = path == selectedPath
                        val isDragging = path == draggingPath
                        val rowShift = when {
                            isDragging || draggingFrom == null || draggingTo == null -> 0f
                            draggingFrom < draggingTo && idx in (draggingFrom + 1)..draggingTo -> -rowHeightPx
                            draggingFrom > draggingTo && idx in draggingTo until draggingFrom -> rowHeightPx
                            else -> 0f
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(rowHeightDp)
                                .zIndex(if (isDragging) 10f else 0f)
                                .graphicsLayer {
                                    if (isDragging) {
                                        translationY = dragOffsetY
                                        alpha = 0.9f
                                        shadowElevation = 8.dp.toPx()
                                    } else {
                                        translationY = rowShift
                                    }
                                }
                                .background(
                                    when {
                                        isDragging -> ACCENT.copy(alpha = 0.25f)
                                        isSelected -> ACCENT.copy(alpha = 0.18f)
                                        else -> Color.Transparent
                                    },
                                    RoundedCornerShape(4.dp)
                                )
                                .clickable {
                                    selectedPath = path
                                    onPreview(path)
                                }
                                .pointerInput(path) {
                                    detectDragGestures(
                                        onDragStart = {
                                            draggingPath = path
                                            dragOffsetY = 0f
                                            selectedPath = path
                                        },
                                        onDrag = { change, drag ->
                                            change.consume()
                                            dragOffsetY += drag.y
                                        },
                                        onDragEnd = {
                                            val current = latestImages
                                            val from = current.indexOf(path)
                                            if (from >= 0) {
                                                val to = (from + (dragOffsetY / rowHeightPx).roundToInt())
                                                    .coerceIn(0, current.size - 1)
                                                if (to != from) {
                                                    val m = current.toMutableList()
                                                    m.add(to, m.removeAt(from))
                                                    latestOnChanged(m)
                                                }
                                            }
                                            draggingPath = null
                                            dragOffsetY = 0f
                                        },
                                        onDragCancel = {
                                            draggingPath = null
                                            dragOffsetY = 0f
                                        }
                                    )
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            // Delete icon (far left)
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .background(RED.copy(alpha = 0.15f), RoundedCornerShape(11.dp))
                                    .clickable {
                                        val target = images.indexOf(path)
                                        if (target >= 0) {
                                            val m = images.toMutableList()
                                            m.removeAt(target)
                                            onImagesChanged(m)
                                            if (selectedPath == path) selectedPath = null
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.size(10.dp)) {
                                    val s = 1.6.dp.toPx()
                                    drawLine(
                                        color = RED,
                                        start = Offset(0f, 0f),
                                        end = Offset(size.width, size.height),
                                        strokeWidth = s, cap = StrokeCap.Round
                                    )
                                    drawLine(
                                        color = RED,
                                        start = Offset(size.width, 0f),
                                        end = Offset(0f, size.height),
                                        strokeWidth = s, cap = StrokeCap.Round
                                    )
                                }
                            }

                            val thumb = remember(path) {
                                runCatching { loadThumb(path) }.getOrNull()
                            }
                            if (thumb != null) {
                                Image(
                                    BitmapPainter(thumb), null,
                                    modifier = Modifier.size(40.dp, 28.dp),
                                    contentScale = ContentScale.Fit
                                )
                            } else {
                                Box(Modifier.size(40.dp, 28.dp)
                                    .background(SURFACE2, RoundedCornerShape(2.dp)))
                            }
                            Text(
                                "${idx + 1}. ${File(path).name}",
                                color = if (isSelected) ACCENT else TEXT,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text("⋮⋮", color = SUBTEXT, fontSize = 14.sp)
                        }
                    }
                }
                VerticalScrollbar(
                    adapter = rememberScrollbarAdapter(listState),
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallBtn("↑ 上移", Modifier.weight(1f)) {
                    if (selectedIdx > 0) {
                        val m = images.toMutableList()
                        m.add(selectedIdx - 1, m.removeAt(selectedIdx))
                        onImagesChanged(m)
                    }
                }
                SmallBtn("↓ 下移", Modifier.weight(1f)) {
                    if (selectedIdx in 0 until images.size - 1) {
                        val m = images.toMutableList()
                        m.add(selectedIdx + 1, m.removeAt(selectedIdx))
                        onImagesChanged(m)
                    }
                }
            }
            SmallBtn("移除選取", Modifier.fillMaxWidth()) {
                if (selectedIdx in images.indices) {
                    val m = images.toMutableList().also { it.removeAt(selectedIdx) }
                    onImagesChanged(m)
                    selectedPath = null
                }
            }
        }
    }
}

@Composable
private fun AppButton(
    text: String, bg: Color, fg: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick, enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = bg, contentColor = fg,
            disabledContainerColor = SURFACE2, disabledContentColor = SUBTEXT
        ),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.height(40.dp)
    ) { Text(text, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
}

@Composable
private fun SmallBtn(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = SURFACE2, contentColor = TEXT),
        shape = RoundedCornerShape(6.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        modifier = modifier.height(32.dp)
    ) { Text(text, fontSize = 12.sp) }
}

// ── Utilities ────────────────────────────────────────────────────────────────

private fun pickFiles(): List<String> {
    val d = FileDialog(null as Frame?, "選擇圖片（可多選）", FileDialog.LOAD).apply {
        isMultipleMode = true
        setFilenameFilter { _, n ->
            n.lowercase().matches(Regex(".*\\.(png|jpg|jpeg|gif|bmp|tiff?|webp)$"))
        }
        isVisible = true
    }
    return d.files?.map { it.absolutePath } ?: emptyList()
}

private fun pickSavePath(): String? {
    val d = FileDialog(null as Frame?, "另存新檔", FileDialog.SAVE).apply {
        file = "merged.png"
        isVisible = true
    }
    return if (d.file != null && d.directory != null) d.directory + d.file else null
}

private suspend fun mergeImages(images: List<String>, direction: String): String? =
    withContext(Dispatchers.IO) {
        runCatching {
            val horizontal = direction == "+append"
            val imgs = images.map { ImageIO.read(File(it)) ?: error("無法讀取 $it") }
            val outW = if (horizontal) imgs.sumOf { it.width } else imgs.maxOf { it.width }
            val outH = if (horizontal) imgs.maxOf { it.height } else imgs.sumOf { it.height }
            val canvas = BufferedImage(outW, outH, BufferedImage.TYPE_INT_ARGB)
            val g = canvas.createGraphics()
            g.setRenderingHint(
                RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR
            )
            var cursor = 0
            imgs.forEach { img ->
                if (horizontal) {
                    g.drawImage(img, cursor, 0, null); cursor += img.width
                } else {
                    g.drawImage(img, 0, cursor, null); cursor += img.height
                }
            }
            g.dispose()
            val out = System.getProperty("java.io.tmpdir") + File.separator + "merged_screenshot.png"
            ImageIO.write(canvas, "png", File(out))
            out
        }.getOrNull()
    }

private fun loadImage(path: String): ImageBitmap? = runCatching {
    ImageIO.read(File(path)).toComposeImageBitmap()
}.getOrNull()

private fun loadThumb(path: String): ImageBitmap {
    val src = ImageIO.read(File(path))
    val targetW = 40
    val scale = targetW.toDouble() / src.width
    val h = (src.height * scale).toInt().coerceAtLeast(1)
    val buf = BufferedImage(targetW, h, BufferedImage.TYPE_INT_ARGB)
    val g = buf.createGraphics()
    g.drawImage(src.getScaledInstance(targetW, h, java.awt.Image.SCALE_FAST), 0, 0, null)
    g.dispose()
    return buf.toComposeImageBitmap()
}

private fun copyToClipboard(path: String): Boolean = runCatching {
    val image = ImageIO.read(File(path)) ?: return@runCatching false
    val transferable = object : Transferable {
        override fun getTransferDataFlavors() = arrayOf(DataFlavor.imageFlavor)
        override fun isDataFlavorSupported(f: DataFlavor) = f == DataFlavor.imageFlavor
        override fun getTransferData(f: DataFlavor): Any =
            if (f == DataFlavor.imageFlavor) image
            else throw UnsupportedFlavorException(f)
    }
    Toolkit.getDefaultToolkit().systemClipboard.setContents(transferable, null)
    true
}.getOrDefault(false)

// Read clipboard: prefers file list (multiple files from Finder),
// falls back to raw image (Cmd+Shift+4 screenshot, or image copied from apps).
private fun readClipboardAsImagePaths(): List<String> {
    val clipboard = Toolkit.getDefaultToolkit().systemClipboard
    val contents = clipboard.getContents(null) ?: return emptyList()

    if (contents.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
        @Suppress("UNCHECKED_CAST")
        val files = runCatching {
            contents.getTransferData(DataFlavor.javaFileListFlavor) as List<File>
        }.getOrDefault(emptyList())
        val pics = files.filter { it.exists() && it.isFile && isImageName(it.name) }
        if (pics.isNotEmpty()) return pics.map { it.absolutePath }
    }

    if (contents.isDataFlavorSupported(DataFlavor.imageFlavor)) {
        val awtImage = runCatching {
            contents.getTransferData(DataFlavor.imageFlavor) as? java.awt.Image
        }.getOrNull() ?: return emptyList()
        val w = awtImage.getWidth(null).coerceAtLeast(1)
        val h = awtImage.getHeight(null).coerceAtLeast(1)
        val buf = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = buf.createGraphics()
        g.drawImage(awtImage, 0, 0, null)
        g.dispose()
        val file = File.createTempFile(
            "pasted_", ".png",
            File(System.getProperty("java.io.tmpdir"))
        )
        ImageIO.write(buf, "png", file)
        return listOf(file.absolutePath)
    }

    return emptyList()
}

private fun isImageName(name: String): Boolean =
    name.lowercase().matches(Regex(".*\\.(png|jpg|jpeg|gif|bmp|tiff?|webp)$"))
