import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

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
    Window(
        onCloseRequest = ::exitApplication,
        title = "截圖合併工具",
        state = rememberWindowState(width = 980.dp, height = 700.dp)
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
            AppContent()
        }
    }
}

@Composable
private fun AppContent() {
    val scope = rememberCoroutineScope()
    var images by remember { mutableStateOf(listOf<String>()) }
    var outputPath by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    var direction by remember { mutableStateOf("+append") }
    var status by remember { mutableStateOf("就緒 · 請上傳圖片後按「合併圖片」") }
    var merging by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().background(BG).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("截圖合併工具", color = TEXT, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("ImageMagick · Kotlin Compose", color = SUBTEXT, fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 4.dp))
        }

        Row(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ── Left: image list ────────────────────────────────
            ImageListPanel(
                images = images,
                onImagesChanged = { images = it },
                modifier = Modifier.width(270.dp).fillMaxHeight()
            )

            // ── Right: preview + controls ───────────────────────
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

                // Preview area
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
                            images = images + added
                            status = "已加入 ${added.size} 張，共 ${images.size} 張"
                        }
                    }
                    AppButton(
                        if (merging) "合併中⋯" else "合併圖片",
                        ACCENT, Color(0xFF1E1E2E),
                        enabled = !merging && images.size >= 2
                    ) {
                        scope.launch {
                            merging = true
                            status = "合併中⋯"
                            val result = mergeImages(images, direction)
                            if (result != null) {
                                outputPath = result
                                preview = loadImage(result)
                                status = "合併成功！暫存於 $result"
                            } else {
                                status = "合併失敗，請確認已執行：brew install imagemagick"
                            }
                            merging = false
                        }
                    }
                    AppButton("複製合併圖片", GREEN, Color(0xFF1E1E2E),
                        enabled = outputPath != null) {
                        outputPath?.let {
                            status = if (copyToClipboard(it))
                                "已複製到剪貼簿！可直接貼上到 Slack、Notion⋯"
                            else "複製失敗"
                        }
                    }
                    AppButton("另存新檔", YELLOW, Color(0xFF1E1E2E),
                        enabled = outputPath != null) {
                        outputPath?.let { src ->
                            val dest = pickSavePath()
                            if (dest != null) {
                                File(src).copyTo(File(dest), overwrite = true)
                                status = "已儲存至 $dest"
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    AppButton("清除全部", RED, Color(0xFF1E1E2E)) {
                        images = emptyList()
                        outputPath = null
                        preview = null
                        status = "就緒 · 請上傳圖片後按「合併圖片」"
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
    modifier: Modifier = Modifier
) {
    var selectedIdx by remember { mutableStateOf(-1) }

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
                val listState = rememberLazyListState()
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(4.dp)
                ) {
                    itemsIndexed(images) { idx, path ->
                        val selected = idx == selectedIdx
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .background(
                                    if (selected) ACCENT.copy(alpha = 0.18f) else Color.Transparent,
                                    RoundedCornerShape(4.dp)
                                )
                                .clickable { selectedIdx = idx }
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val thumb = remember(path) { runCatching { loadThumb(path) }.getOrNull() }
                            if (thumb != null) {
                                Image(
                                    BitmapPainter(thumb),
                                    contentDescription = null,
                                    modifier = Modifier.size(40.dp, 28.dp),
                                    contentScale = ContentScale.Fit
                                )
                            } else {
                                Box(Modifier.size(40.dp, 28.dp).background(SURFACE2, RoundedCornerShape(2.dp)))
                            }
                            Text(
                                "${idx + 1}. ${File(path).name}",
                                color = if (selected) ACCENT else TEXT,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                VerticalScrollbar(
                    adapter = rememberScrollbarAdapter(listState),
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                )
            }

            // Reorder / remove buttons
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallBtn("↑ 上移", Modifier.weight(1f)) {
                    if (selectedIdx > 0) {
                        val m = images.toMutableList()
                        m.add(selectedIdx - 1, m.removeAt(selectedIdx))
                        onImagesChanged(m); selectedIdx--
                    }
                }
                SmallBtn("↓ 下移", Modifier.weight(1f)) {
                    if (selectedIdx in 0 until images.size - 1) {
                        val m = images.toMutableList()
                        m.add(selectedIdx + 1, m.removeAt(selectedIdx))
                        onImagesChanged(m); selectedIdx++
                    }
                }
            }
            SmallBtn("移除選取", Modifier.fillMaxWidth()) {
                if (selectedIdx in images.indices) {
                    val m = images.toMutableList().also { it.removeAt(selectedIdx) }
                    onImagesChanged(m)
                    selectedIdx = (selectedIdx).coerceAtMost(m.size - 1)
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
        val out = System.getProperty("java.io.tmpdir") + File.separator + "merged_screenshot.png"
        // ImageMagick 7 uses `magick`, 6 uses `convert`
        for (tool in listOf("/opt/homebrew/bin/magick", "magick", "convert")) {
            val result = runCatching {
                val cmd = listOf(tool) + images + listOf(direction, out)
                val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
                proc.inputStream.bufferedReader().readText()
                proc.waitFor()
            }.getOrNull() ?: continue
            if (result == 0 && File(out).exists()) return@withContext out
        }
        null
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
