package id.barsil.streamstudio.ui.sources


import id.barsil.streamstudio.ui.rememberAtSourceLimit
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged

import android.content.Intent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.barsil.streamstudio.ui.preview.ScreenShotButton
import id.barsil.streamstudio.data.*
import id.barsil.streamstudio.service.ElementFeed
import id.barsil.streamstudio.service.StreamStateHolder
import id.barsil.streamstudio.service.StreamStatus
import id.barsil.streamstudio.ui.preview.CanvasPreview
import id.barsil.streamstudio.ui.preview.IMAGE_TYPES
import id.barsil.streamstudio.ui.preview.fitRatio
import id.barsil.streamstudio.ui.preview.videoStill
import id.barsil.streamstudio.ui.preview.imageAspect
import id.barsil.streamstudio.ui.theme.BarsilColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourcesScreen(onBack: () -> Unit, vm: SourcesViewModel = viewModel()) {
    val ctx = LocalContext.current
    val st by vm.state.collectAsStateWithLifecycle()
    val s = st ?: return Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    val historyTick by SourceHistory.tick.collectAsStateWithLifecycle()   // memicu tombol Undo/Redo diperbarui
    var expanded by remember { mutableStateOf<String?>(null) }
    var cropId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(expanded) { if (cropId != expanded) cropId = null }
    var sheet by remember { mutableStateOf(false) }          // lembar "Elemen"
    var sheetTab by remember { mutableIntStateOf(0) }       // 0 = daftar, 1 = tambah
    val ecoPrefs = remember { ctx.getSharedPreferences("eco", android.content.Context.MODE_PRIVATE) }
    val previewOff = remember { mutableStateOf(ecoPrefs.getBoolean("previewOff", false)) }
    var copyFor by remember { mutableStateOf<Source?>(null) }
    var marks by remember { mutableStateOf<Set<String>?>(null) }   // tidak null = mode pilih
    var copyMarks by remember { mutableStateOf(false) }
    var mirrorDialog by remember { mutableStateOf(false) }
    var widgetDialog by remember { mutableStateOf(false) }
    var widgetPreset by remember { mutableStateOf("") }   // nama awal dari Marketplace
    var market by remember { mutableStateOf(false) }
    var testUrl by remember { mutableStateOf<String?>(null) }
    var pickFor by remember { mutableStateOf<Source?>(null) }
    var lutFor by remember { mutableStateOf<Source?>(null) }
    val cfg by AppCache.settings.collectAsStateWithLifecycle()
    val streamState by StreamStateHolder.state.collectAsStateWithLifecycle()
    val streamBusy = streamState.status != StreamStatus.OFFLINE && streamState.status != StreamStatus.ERROR
    // Scene yang sedang diatur. Saat tidak siaran selalu sama dengan scene aktif. Saat siaran boleh berbeda,
    // supaya scene lain bisa disiapkan tanpa mengubah gambar penonton.
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    val active = s.scenes.first { it.id == s.activeId }
    val scene = (if (streamBusy) s.scenes.firstOrNull { it.id == editId } else null) ?: active
    val offAir = streamBusy && scene.id != active.id
    var sceneMenu by remember { mutableStateOf(false) }
    LaunchedEffect(streamBusy) { if (!streamBusy) editId = null }
    // Ganti scene: pilihan elemen dari scene sebelumnya dilepas.
    LaunchedEffect(scene.id) { expanded = null }
    fun pickScene(id: String) {
        sceneMenu = false
        if (streamBusy) editId = id else vm.select(id)
    }

    val fitScope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = pickFor
        if (uri != null && target != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val chosen = target.uncropped().copy(uri = uri.toString())
            val portraitNow = cfg?.portrait == true
            fitScope.launch {
                val ratio = if (chosen.type in IMAGE_TYPES)
                    withContext(Dispatchers.IO) { imageAspect(ctx, chosen.uri) } else null
                vm.update(scene.id, if (ratio != null) chosen.fitRatio(ratio, portraitNow) else chosen)
            }
        }
        pickFor = null
    }

    // Video dipilih langsung dari galeri.
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val target = pickFor
        if (uri != null && target != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            vm.update(scene.id, target.uncropped().copy(uri = uri.toString()))
        }
        pickFor = null
    }

    val lutPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = lutFor
        if (uri != null && target != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            vm.update(scene.id, target.copy(lut = uri.toString()))
        }
        lutFor = null
    }

    // ---- tarik untuk mengurutkan ----
    // Selama ditarik, susunan daftar TIDAK diubah: kartu hanya digeser secara visual, lalu disimpan sekali saat dilepas.
    val listScroll = rememberScrollState()
    val gapPx = 8f * LocalDensity.current.density
    val heights = remember { mutableStateMapOf<String, Int>() }
    var viewport by remember { mutableIntStateOf(0) }
    var dragId by remember { mutableStateOf<String?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var dragOrder by remember { mutableStateOf<List<String>?>(null) }   // urutan baru selagi belum tersimpan
    val sceneNow by rememberUpdatedState(scene)
    val savedIds = scene.sources.map { it.id }
    LaunchedEffect(scene.id, savedIds) { dragOrder = null }
    val byId = scene.sources.associateBy { it.id }
    val shown = (dragOrder ?: savedIds.asReversed()).mapNotNull { byId[it] }   // layer teratas di paling atas daftar
    val idsNow by rememberUpdatedState(shown.map { it.id })

    fun heightOf(id: String) = (heights[id] ?: 0).toFloat()
    fun topOf(index: Int): Float {
        var y = 0f
        for (i in 0 until index) y += heightOf(idsNow[i]) + gapPx
        return y
    }
    /** Posisi tujuan kartu yang ditarik: sebanyak kartu lain yang titik tengahnya ada di atasnya. */
    fun targetIndex(): Int {
        val from = idsNow.indexOf(dragId)
        if (from < 0) return -1
        val middle = topOf(from) + heightOf(idsNow[from]) / 2 + dragY
        return idsNow.indices.count { it != from && topOf(it) + heightOf(idsNow[it]) / 2 < middle }
    }
    fun shiftOf(index: Int): Float {
        val from = idsNow.indexOf(dragId)
        if (from < 0) return 0f
        if (index == from) return dragY
        val to = targetIndex()
        val step = heightOf(idsNow[from]) + gapPx
        return when {
            to > from && index in (from + 1)..to -> -step
            to < from && index in to until from -> step
            else -> 0f
        }
    }
    fun endDrag() {
        val from = idsNow.indexOf(dragId)
        val to = targetIndex()
        dragId = null; dragY = 0f
        if (from < 0 || to < 0 || from == to) return
        val order = idsNow.toMutableList().apply { add(to, removeAt(from)) }
        dragOrder = order
        vm.reorder(sceneNow.id, order.asReversed())
    }
    // Gulir otomatis saat kartu ditarik ke tepi daftar.
    LaunchedEffect(dragId) {
        while (dragId != null) {
            val from = idsNow.indexOf(dragId)
            if (from >= 0) {
                val top = topOf(from) + dragY - listScroll.value
                val over = when {
                    dragY > 0 && top + heightOf(idsNow[from]) > viewport -> 12f
                    dragY < 0 && top < 0 -> -12f
                    else -> 0f
                }
                if (over != 0f) dragY += listScroll.scrollBy(over)
            }
            delay(16)
        }
    }

    // Elemen yang baru ditambahkan langsung dipilih.
    var idsBefore by remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(savedIds) {
        val before = idsBefore ?: return@LaunchedEffect
        savedIds.firstOrNull { it !in before }?.let { expanded = it; idsBefore = null }
    }
    val portrait = cfg?.portrait == true
    val picked = scene.sources.firstOrNull { it.id == expanded && it.visible }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Default.ArrowBack, tr("Kembali", "Back")) }
            IconButton({ vm.undo(scene.id) }, enabled = historyTick >= 0 && SourceHistory.canUndo(scene.id)) { Icon(Icons.Default.Undo, "Undo") }
            IconButton({ vm.redo(scene.id) }, enabled = historyTick >= 0 && SourceHistory.canRedo(scene.id)) { Icon(Icons.Default.Redo, "Redo") }
            // Ketuk nama scene untuk memilih scene yang mau diatur.
            Box(Modifier.weight(1f).padding(horizontal = 4.dp), Alignment.Center) {
                OutlinedButton({ sceneMenu = true }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                    Text(scene.name, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.Default.ArrowDropDown, tr("Pilih scene", "Choose scene"))
                }
                DropdownMenu(sceneMenu, { sceneMenu = false }) {
                    s.scenes.forEach { sc ->
                        DropdownMenuItem(
                            text = { Text(sc.name + if (streamBusy && sc.id == active.id) " · LIVE" else "",
                                color = if (sc.id == scene.id) BarsilColors.Ink else Color.Unspecified) },
                            leadingIcon = { if (sc.id == scene.id) Icon(Icons.Default.Check, null, tint = BarsilColors.Cyan) },
                            onClick = { pickScene(sc.id) })
                    }
                }
            }
            IconButton({
                previewOff.value = !previewOff.value
                ecoPrefs.edit().putBoolean("previewOff", previewOff.value).apply()
            }) {
                Icon(if (previewOff.value) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    if (previewOff.value) tr("Tampilkan pratinjau", "Show preview") else tr("Matikan pratinjau", "Turn off preview"),
                    tint = if (previewOff.value) BarsilColors.Muted else BarsilColors.Cyan)
            }
        }
        if (offAir) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Siaran tetap menampilkan \"${active.name}\".", "The stream still shows \"${active.name}\"."),
                Modifier.weight(1f), color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
            TextButton({ vm.select(scene.id) }) { Text(tr("TAYANGKAN INI", "PUT THIS ON AIR")) }
        }
        // Kanvas memakai seluruh ruang yang tersisa.
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).pointerInput(Unit) { detectTapGestures { expanded = null } },
            Alignment.Center) {
            val canvasH = minOf(maxHeight, maxWidth * (16f / 9f))
            val canvasW = minOf(maxWidth, maxHeight * (16f / 9f))
            Box(if (portrait) Modifier.fillMaxWidth() else Modifier.width(canvasW)) {
                CanvasPreview(scene, portrait = portrait, busy = streamBusy, interactive = true,
                    selectedId = expanded, onSelect = { expanded = it }, marked = marks,
                    onTap = { id -> val m = marks
                        if (m != null) marks = if (id in m) m - id else m + id
                        else expanded = if (expanded == id) null else id
                        Unit }, onUpdate = { vm.update(scene.id, it) },
                    portraitHeight = canvasH, offState = previewOff,
                    cropId = cropId, showLive = !offAir)
            }
        }
        // Tombol untuk elemen yang sedang dipilih di kanvas.
        val needShot = !streamBusy && scene.mainSource()?.type == SourceType.SCREEN
        if (picked != null || needShot) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (needShot) ScreenShotButton(portrait)
            picked?.takeIf { !it.locked && it.canCrop }?.let { p ->
                if (cropId == p.id) {
                    Button({ cropId = null }) { Text(tr("SELESAI CROP", "DONE CROPPING")) }
                    if (p.isCropped) OutlinedButton({ vm.update(scene.id, p.uncropped()) }) { Text("RESET CROP") }
                } else OutlinedButton({ cropId = p.id }) { Icon(Icons.Default.Crop, "Crop"); Spacer(Modifier.width(6.dp)); Text("CROP") }
            }
            picked?.let { p ->
                OutlinedButton({ sheetTab = 0; sheet = true }) { Icon(Icons.Default.Tune, tr("Pengaturan", "Settings")) }
                OutlinedButton({ vm.update(scene.id, p.copy(locked = !p.locked)) }) { Text(if (p.locked) tr("BUKA KUNCI", "UNLOCK") else tr("KUNCI", "LOCK")) }
                OutlinedButton({ copyFor = p }) { Text(tr("SALIN", "COPY")) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
            Button({ sheetTab = if (scene.sources.isEmpty()) 1 else 0; sheet = true }, Modifier.height(52.dp).widthIn(min = 150.dp),
                shape = RoundedCornerShape(50)) {
                Icon(if (rememberAtSourceLimit(scene.sources.size)) Icons.Default.Lock else Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text(tr("Elemen", "Elements"))
            }
            OutlinedButton({ market = true }, Modifier.height(52.dp), shape = RoundedCornerShape(50)) {
                Icon(Icons.Default.Storefront, null); Spacer(Modifier.width(8.dp)); Text("Marketplace")
            }
        }
    }

    LaunchedEffect(sheet) { if (!sheet && !copyMarks) marks = null }
    LaunchedEffect(scene.id) { marks = null }
    if (market) MarketplaceSheet(
        onClose = { market = false },
        onElement = { item ->
            idsBefore = savedIds.toSet()   // elemen baru langsung dipilih di kanvas
            vm.addPlaced(scene.id, Market.elementSource(item, portrait))
            market = false
            android.widget.Toast.makeText(ctx, tr("${item.title} ditambahkan", "${item.title} added"), android.widget.Toast.LENGTH_SHORT).show()
        },
        onWidget = { item -> widgetPreset = if (item.id == "w_custom") "" else item.hint; market = false; widgetDialog = true },
        onScene = { item ->
            vm.addSceneWith(item.title, Market.sceneSources(item, portrait))
            market = false
            android.widget.Toast.makeText(ctx, tr("Scene \"${item.title}\" dibuat dan dipakai", "Scene \"${item.title}\" created and selected"),
                android.widget.Toast.LENGTH_SHORT).show()
        })

    BackHandler(sheet) { sheet = false }
    if (sheet) {
        // Latar gelap: ketuk untuk menutup panel.
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).pointerInput(Unit) { detectTapGestures { sheet = false } })
        LaunchedEffect(Unit) {
            delay(80)   // tunggu tinggi kartu terukur
            val i = idsNow.indexOf(expanded)
            if (i > 0) listScroll.scrollTo(topOf(i).toInt())
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.8f)
            .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(BarsilColors.Background)
            .pointerInput(Unit) { detectTapGestures { } }
            .navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(sheetTab == 0, { sheetTab = 0 }, { Text(tr("Di scene (${scene.sources.size})", "In scene (${scene.sources.size})")) })
                FilterChip(sheetTab == 1, { sheetTab = 1; marks = null }, { Text((if (rememberAtSourceLimit(scene.sources.size)) "\uD83D\uDD12 " else "") + tr("+ Tambah", "+ Add")) })
                // Ikon daftar centang: pilih beberapa elemen untuk disalin ke scene lain.
                if (scene.sources.isNotEmpty()) IconButton({
                    sheetTab = 0; expanded = null
                    marks = if (marks == null) emptySet() else null
                }) { Icon(Icons.Default.Checklist, tr("Pilih elemen", "Select elements"),
                    tint = if (marks != null) BarsilColors.Cyan else BarsilColors.Muted) }
                Spacer(Modifier.weight(1f))
                IconButton({ sheet = false }) { Icon(Icons.Default.Close, tr("Tutup", "Close")) }
            }
            marks?.let { m ->
                val all = scene.sources.map { it.id }.toSet()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ sheet = false; copyMarks = true }, enabled = m.any { it in all }) {
                        Text(tr("SALIN KE SCENE (${m.size})", "COPY TO SCENE (${m.size})")) }
                    OutlinedButton({ marks = if (m.containsAll(all)) emptySet() else all }) { Text(tr("SEMUA", "ALL")) }
                }
            }
            if (sheetTab == 1) Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ sheet = false; mirrorDialog = true }, Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Cable, null); Spacer(Modifier.width(8.dp))
                    Text(tr("Mirroring HP lewat kabel (OTG)", "Phone mirroring by cable (OTG)"))
                }
                TypeGrid(listOf(
                    SourceType.BROWSER, SourceType.SCREEN, SourceType.CAMERA_FRONT,
                    SourceType.CAMERA_BACK, SourceType.CAMERA_USB, SourceType.IMAGE,
                    SourceType.TEXT, SourceType.LOGO, SourceType.OVERLAY, SourceType.VIDEO
                )) { type ->
                    if (type == SourceType.BROWSER) {
                        sheet = false
                        widgetDialog = true
                    } else {
                        idsBefore = savedIds.toSet()
                        vm.add(scene.id, type)
                        // Gambar, video, dan teks masih perlu diisi, jadi lembarnya tetap terbuka.
                        if (type in IMAGE_TYPES || type == SourceType.VIDEO || type == SourceType.TEXT) sheetTab = 0 else sheet = false
                    }
                }
            } else {
                if (scene.sources.isEmpty()) Text(tr("Belum ada elemen di scene ini.", "No elements in this scene yet."), color = BarsilColors.Muted)
                else Text(tr("Ketuk untuk mengatur, tarik ≡ untuk urutan layer.", "Tap to adjust, drag ≡ to reorder layers."),
                    color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
            Column(Modifier.fillMaxWidth().weight(1f).onSizeChanged { viewport = it.height }.verticalScroll(listScroll),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                shown.forEachIndexed { position, src -> key(src.id) {
                    val idx = scene.sources.indexOf(src)
                    val open = expanded == src.id
                    val dragging = dragId == src.id
                    Card(Modifier.zIndex(if (dragging) 1f else 0f).graphicsLayer { translationY = shiftOf(position) }
                        .fillMaxWidth().onSizeChanged { heights[src.id] = it.height }, shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = BarsilColors.Panel),
                        border = if (open || dragging) BorderStroke(1.dp, BarsilColors.Cyan) else null) {
                        Column {
                            Row(Modifier.clickable {
                                    val m = marks
                                    if (m != null) marks = if (src.id in m) m - src.id else m + src.id
                                    else expanded = if (open) null else src.id
                                }.padding(end = 4.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                val chosen = marks
                                if (chosen != null) Checkbox(src.id in chosen, { on -> marks = if (on) chosen + src.id else chosen - src.id })
                                else {
                                    // Pegangan tarik: geser atas/bawah untuk mengubah urutan layer.
                                    Box(Modifier.size(width = 44.dp, height = 48.dp).pointerInput(src.id, scene.id) {
                                        awaitEachGesture {
                                            val down = awaitFirstDown()
                                            down.consume()   // pegangan ini langsung mengambil sentuhan, daftar tidak ikut bergulir
                                            dragId = src.id; dragY = 0f
                                            try {
                                                while (true) {
                                                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                                    if (!change.pressed) break
                                                    dragY += change.positionChange().y
                                                    change.consume()
                                                }
                                            } finally { endDrag() }
                                        }
                                    }, Alignment.Center) { Icon(Icons.Default.DragHandle, tr("Tarik untuk mengurutkan", "Drag to reorder"), tint = BarsilColors.Muted) }
                                }
                                IconTile(src.type)
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp).alpha(if (src.visible) 1f else 0.45f)) {
                                    Text(src.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(if (src.visible) src.type.label else tr("${src.type.label} · disembunyikan", "${src.type.label} · hidden"),
                                        color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
                                }
                                SmallIcon(
                                    if (src.locked) Icons.Default.Lock else Icons.Default.LockOpen, tr("Kunci/Buka kunci", "Lock/Unlock")) {
                                    vm.update(scene.id, src.copy(locked = !src.locked)) }
                                SmallIcon(if (src.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff, tr("Tampil/Sembunyi", "Show/Hide")) {
                                    vm.update(scene.id, src.copy(visible = !src.visible)) }
                                SmallIcon(Icons.Default.Delete, tr("Hapus", "Delete"), tint = BarsilColors.Live) { vm.delete(scene.id, src.id) }
                                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null,
                                    Modifier.padding(horizontal = 6.dp), tint = BarsilColors.Muted)
                            }
                            if (open) Column(Modifier.padding(horizontal = 12.dp)) {
                                SourceEditor(src, { vm.update(scene.id, it) }, { pickFor = src
                                    if (src.type == SourceType.VIDEO)
                                        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                                    else picker.launch(arrayOf("image/*")) },
                                    { sheet = false; testUrl = it }, portrait, { lutFor = src; lutPicker.launch(arrayOf("*/*")) },
                                    { previewOff.value = false; sheet = false; cropId = src.id })
                                HorizontalDivider(color = BarsilColors.Background)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(tr("Urutan layer", "Layer order"), color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
                                    SmallIcon(Icons.Default.ArrowUpward, tr("Naik", "Up"), idx < scene.sources.lastIndex) { vm.move(scene.id, src.id, +1) }
                                    SmallIcon(Icons.Default.ArrowDownward, tr("Turun", "Down"), idx > 0) { vm.move(scene.id, src.id, -1) }
                                    Spacer(Modifier.weight(1f))
                                    TextButton({ sheet = false; copyFor = src }) { Text(tr("SALIN KE SCENE LAIN", "COPY TO ANOTHER SCENE")) }
                                }
                            }
                        }
                    }
                } }
            }
            }
        }
    }
    }

    copyFor?.let { src ->
        CopySourceDialog(src.name, src.type in MAIN_VIDEO_TYPES, s.scenes.filter { it.id != scene.id }, onDismiss = { copyFor = null }) { targets, move ->
            vm.copy(scene.id, src.id, targets, move)
            val names = s.scenes.filter { it.id in targets }.joinToString { it.name }
            Toast.makeText(ctx, tr("${src.name} ${if (move) "dipindahkan" else "disalin"} ke $names", "${src.name} ${if (move) "moved" else "copied"} to $names"), Toast.LENGTH_SHORT).show()
            copyFor = null
        }
    }

    if (mirrorDialog) {
        val hasUsb = scene.sources.any { it.type == SourceType.CAMERA_USB }
        fun add(phonePortrait: Boolean) { vm.addMirror(scene.id, phonePortrait, portrait); mirrorDialog = false }
        AlertDialog(onDismissRequest = { mirrorDialog = false },
            title = { Text(tr("Mirroring HP lewat kabel", "Phone mirroring by cable")) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(tr("Yang dibutuhkan:\n1. Capture card HDMI ke USB.\n2. Adaptor HDMI untuk HP yang ditampilkan (USB-C atau Lightning ke HDMI).\n3. Kabel HDMI dan adaptor OTG.\n\nSambungan: HP sumber → adaptor HDMI → capture card → OTG → HP ini.\n\nTidak semua HP Android bisa mengeluarkan gambar lewat USB-C.",
                    "You need:\n1. An HDMI to USB capture card.\n2. An HDMI adapter for the source phone (USB-C or Lightning to HDMI).\n3. An HDMI cable and an OTG adapter.\n\nWiring: source phone → HDMI adapter → capture card → OTG → this phone.\n\nNot every Android phone can output video over USB-C."))
                // Uji sambungan untuk mirroring Android lewat kabel (tanpa capture card).
                var adbResult by remember { mutableStateOf<String?>(null) }
                var testing by remember { mutableStateOf(false) }
                val adbScope = rememberCoroutineScope()
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                OutlinedButton({
                    testing = true
                    adbScope.launch {
                        adbResult = id.barsil.streamstudio.service.AdbUsb.test(ctx) { adbResult = it }
                        testing = false
                    }
                }, Modifier.fillMaxWidth(), enabled = !testing) { Text(tr("TES KABEL ANDROID (tanpa capture card)", "TEST ANDROID CABLE (no capture card)")) }
                adbResult?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (hasUsb) Text(tr("\nScene ini sudah punya sumber USB. Hapus dulu atau pakai scene lain.",
                    "\nThis scene already has a USB source. Remove it or use another scene."), color = BarsilColors.Live)
            } },
            confirmButton = {
                TextButton({ add(true) }, enabled = !hasUsb) { Text(tr("HP TEGAK", "PORTRAIT PHONE")) }
                TextButton({ add(false) }, enabled = !hasUsb) { Text(tr("HP MENDATAR", "LANDSCAPE PHONE")) }
            },
            dismissButton = { TextButton({ mirrorDialog = false }) { Text(tr("BATAL", "CANCEL")) } })
    }

    val chosenLayers = scene.sources.filter { marks?.contains(it.id) == true }
    if (copyMarks && chosenLayers.isNotEmpty()) {
        CopySourceDialog(tr("${chosenLayers.size} layer", "${chosenLayers.size} layers"), chosenLayers.any { it.type in MAIN_VIDEO_TYPES },
            s.scenes.filter { it.id != scene.id }, onDismiss = { copyMarks = false; marks = null }) { targets, move ->
            vm.copyMany(scene.id, chosenLayers.map { it.id }.toSet(), targets, move)
            val names = s.scenes.filter { it.id in targets }.joinToString { it.name }
            Toast.makeText(ctx, tr("${chosenLayers.size} layer ${if (move) "dipindahkan" else "disalin"} ke $names",
                "${chosenLayers.size} layers ${if (move) "moved" else "copied"} to $names"), Toast.LENGTH_SHORT).show()
            copyMarks = false; marks = null
        }
    }

    if (widgetDialog) {
        var name by remember { mutableStateOf(widgetPreset) }
        var link by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(onDismissRequest = { widgetDialog = false }, title = { Text("URL") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(tr("Nama (bebas)", "Name (any)")) }, placeholder = { Text(tr("Contoh: Widget TikTok", "Example: TikTok Widget")) })
                    OutlinedTextField(link, { link = it; error = null }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(tr("URL halaman / widget (https://…)", "Page / widget URL (https://…)")) })
                    Text(tr("Masukkan URL halaman web atau widget seperti alert donasi, mediashare, target, running text, dan lainnya. ", "Enter the URL of a web page or widget such as donation alerts, mediashare, goal, running text, and more. ") +
                        tr("Tempel link overlay dari dashboard layanan Anda (yang biasa dipakai di OBS), bukan link halaman untuk berdonasi. ", "Paste the overlay link from your service dashboard (the one normally used in OBS), not the donation page link. ") +
                        tr("Link ini rahasia, jangan dibagikan.", "This link is secret, do not share it."),
                        color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                    error?.let { Text(it, color = BarsilColors.Live, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = { TextButton({
                val url = normalizeWidgetUrl(link)
                if (url == null) error = tr("Link tidak valid. Harus link https.", "Invalid link. It must be an https link.")
                else { idsBefore = savedIds.toSet(); vm.add(scene.id, SourceType.BROWSER, name.trim().ifBlank { "Widget" }, url); widgetDialog = false }
            }) { Text(tr("TAMBAH", "ADD")) } },
            dismissButton = { TextButton({ widgetDialog = false }) { Text(tr("BATAL", "CANCEL")) } })
    }

    testUrl?.let { url ->
        AlertDialog(onDismissRequest = { testUrl = null }, title = { Text(tr("Pratinjau widget", "Widget preview")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WidgetTest(url, sound = !streamBusy &&
                        scene.sources.none { it.visible && it.type == SourceType.BROWSER && it.uri == url })
                    Text(tr("Kosong itu normal sampai ada donasi. Kirim alert percobaan dari dashboard layanannya.", "It is normal to be empty until there is a donation. Send a test alert from the service dashboard."),
                        color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton({ testUrl = null }) { Text(tr("TUTUP", "CLOSE")) } })
    }
}

private fun styleOf(t: SourceType): Pair<ImageVector, Color> = when (t) {
    SourceType.SCREEN -> Icons.Default.PhoneAndroid to Color(0xFF3B82F6)
    SourceType.CAMERA_FRONT -> Icons.Default.CameraFront to Color(0xFF8B5CF6)
    SourceType.CAMERA_BACK -> Icons.Default.CameraRear to Color(0xFF6366F1)
    SourceType.CAMERA_USB -> Icons.Default.Usb to Color(0xFF0EA5E9)
    SourceType.IMAGE -> Icons.Default.Image to Color(0xFF10B981)
    SourceType.VIDEO -> Icons.Default.Movie to Color(0xFF64748B)
    SourceType.TEXT -> Icons.Default.TextFields to Color(0xFFF59E0B)
    SourceType.LOGO -> Icons.Default.Star to Color(0xFFEC4899)
    SourceType.OVERLAY -> Icons.Default.Layers to Color(0xFF14B8A6)
    SourceType.BROWSER -> Icons.Default.Language to Color(0xFF38BDF8)
}

@Composable
private fun IconTile(t: SourceType) {
    val (icon, color) = styleOf(t)
    Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.2f)), Alignment.Center) {
        Icon(icon, null, tint = color)
    }
}

@Composable
private fun Section(text: String) =
    Text(text, color = BarsilColors.Ink, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))

@Composable
private fun TypeGrid(types: List<SourceType>, onPick: (SourceType) -> Unit) {
    types.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { t ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(BarsilColors.Panel)
                    .clickable { onPick(t) }.padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconTile(t)
                    Text(t.label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WidgetTest(url: String, sound: Boolean) {
    AndroidView(
        factory = { c ->
            WebView(c).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.mediaPlaybackRequiresUserGesture = !sound   // jangan bunyi dua kali
                setBackgroundColor(0xFF000000.toInt())
                webViewClient = WebViewClient()
                loadUrl(url)
            }
        },
        modifier = Modifier.fillMaxWidth().height(240.dp),
        onRelease = { it.destroy() })
}

@Composable
private fun SmallIcon(icon: ImageVector, desc: String, enabled: Boolean = true, tint: Color = Color.Unspecified,
                      onClick: () -> Unit) =
    IconButton(onClick, Modifier.size(36.dp), enabled = enabled) {
        Icon(icon, desc, Modifier.size(20.dp), tint = if (tint == Color.Unspecified) LocalContentColor.current else tint)
    }

@Composable
private fun SourceEditor(src: Source, onCommit: (Source) -> Unit, onPick: () -> Unit, onTest: (String) -> Unit,
                         portrait: Boolean, onPickLut: () -> Unit, onCrop: () -> Unit) {
    var o by remember(src) { mutableStateOf(src) }
    @Composable fun row(label: String, v: Float, lo: Float, hi: Float = 1f, set: (Float) -> Source) {
        Text("$label: ${(v * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = BarsilColors.Muted)
        Slider(v, { o = set(it) }, enabled = label == "Opacity" || !src.locked,
            valueRange = lo..hi, onValueChangeFinished = { onCommit(o) })
    }
    @Composable fun cropButtons() = Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(onCrop, enabled = !src.locked && src.visible) { Text(tr("CROP DI LAYAR", "CROP ON CANVAS")) }
        if (src.isCropped) TextButton({ onCommit(src.uncropped()) }, enabled = !src.locked) { Text("RESET CROP") }
    }
    if (src.type == SourceType.SCREEN) {
        Column(Modifier.padding(bottom = 8.dp, end = 8.dp)) {
            Text(if (src.locked) tr("Terkunci: tekan ikon gembok untuk menggeser lagi.", "Locked: tap the lock icon to move it again.")
                else tr("Seret layar di pratinjau untuk memindah, cubit untuk memperbesar atau memperkecil. Bagian kosong berwarna hitam.", "Drag the screen in the preview to move it, pinch to resize. Empty areas are black."),
                color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
            val size = o.fullW.coerceIn(0.2f, src.maxSize)
            val xr = src.xRange(o.w.coerceIn(0.05f, src.maxSize)); val yr = src.yRange(o.h.coerceIn(0.05f, src.maxSize))
            val px = o.x.coerceIn(xr); val py = o.y.coerceIn(yr)
            // Lebar dan tinggi selalu sama persennya, supaya layar tidak gepeng. Titik tengah tetap di tempat.
            row(tr("Ukuran", "Size"), size, 0.2f, src.maxSize) { v ->
                val nw = v * o.keepW; val nh = v * o.keepH
                o.copy(w = nw, h = nh, x = (o.x + (o.w - nw) / 2).coerceIn(src.xRange(nw)), y = (o.y + (o.h - nh) / 2).coerceIn(src.yRange(nh)))
            }
            // Posisi 0% = paling kiri/atas, 100% = paling kanan/bawah.
            fun part(v: Float, r: ClosedFloatingPointRange<Float>) = (v - r.start) / (r.endInclusive - r.start).coerceAtLeast(0.001f)
            fun back(t: Float, r: ClosedFloatingPointRange<Float>) = r.start + t * (r.endInclusive - r.start)
            row(tr("Geser kiri-kanan", "Move left-right"), part(px, xr), 0f) { o.copy(x = back(it, xr)) }
            row(tr("Geser atas-bawah", "Move up-down"), part(py, yr), 0f) { o.copy(y = back(it, yr)) }
            cropButtons()
            OutlinedButton({ onCommit(src.uncropped().copy(x = 0f, y = 0f, w = 1f, h = 1f)) }, enabled = !src.locked) { Text(tr("KEMBALIKAN PENUH", "RESET TO FULL")) }
        }
        return
    }
    Column(Modifier.padding(bottom = 8.dp, end = 8.dp)) {
        if (src.locked) Text(tr("Terkunci: posisi dan ukuran tidak bisa diubah.", "Locked: position and size cannot be changed."), color = BarsilColors.Muted,
            style = MaterialTheme.typography.bodySmall)
        if (src.type !in PHONE_CAMERA_TYPES) row("Opacity", o.opacity, 0f) { o.copy(opacity = it) }
        var manual by remember { mutableStateOf(false) }
        TextButton({ manual = !manual }) { Text(if (manual) tr("SEMBUNYIKAN ANGKA", "HIDE NUMBERS") else tr("ATUR DENGAN ANGKA", "ADJUST WITH NUMBERS")) }
        if (manual) {
            row(tr("Posisi X", "Position X"), o.x, 0f) { o.copy(x = it) }
            row(tr("Posisi Y", "Position Y"), o.y, 0f) { o.copy(y = it) }
            row(tr("Lebar", "Width"), o.w, 0.05f) { o.copy(w = it) }
            row(tr("Tinggi", "Height"), o.h, 0.05f) { o.copy(h = it) }
        }
        if (src.canCrop) cropButtons()
        when (src.type) {
            SourceType.TEXT -> {
                OutlinedTextField(o.text, { o = o.copy(text = it) }, Modifier.fillMaxWidth(), label = { Text(tr("Isi teks", "Text")) })
                TextButton({ onCommit(o) }) { Text(tr("TERAPKAN TEKS", "APPLY TEXT")) }
            }
            SourceType.CAMERA_USB, SourceType.CAMERA_FRONT, SourceType.CAMERA_BACK -> {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(enabled = !src.locked, onClick = {
                        val h = (o.w * (if (portrait) 81f / 256f else 1f)).coerceIn(0.05f, 1f)   // rasio 16:9 di kanvas ini
                        o = o.copy(h = h, y = o.y.coerceAtMost(1f - h)); onCommit(o)
                    }) { Text(tr("RASIO 16:9", "16:9 RATIO")) }
                    OutlinedButton({ o = o.uncropped().copy(x = 0f, y = 0f, w = 1f, h = 1f); onCommit(o) }, enabled = !src.locked) { Text(tr("PENUH", "FULL")) }
                }
                Text(tr("Rotasi (searah jarum jam)", "Rotation (clockwise)"), style = MaterialTheme.typography.labelSmall, color = BarsilColors.Muted,
                    modifier = Modifier.padding(top = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0, 90, 180, 270).forEach { d ->
                        FilterChip(o.rotation == d, { o = o.copy(rotation = d); onCommit(o) }, { Text("$d°") })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Mirror (balik kiri-kanan)", "Mirror (flip left-right)"), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Switch(o.mirror, { o = o.copy(mirror = it); onCommit(o) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Balik atas-bawah", "Flip upside down"), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Switch(o.flipV, { o = o.copy(flipV = it); onCommit(o) })
                }
                if (src.type == SourceType.CAMERA_BACK) {
                    val ctx = LocalContext.current
                    val wide = remember { UltraWide.detect(ctx) }
                    var showReport by remember { mutableStateOf(false) }
                    if (wide != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("Lensa ultra lebar", "Ultra-wide lens"), style = MaterialTheme.typography.bodySmall)
                            Text(tr("Sudut pandang lebih luas. Gambar bisa sedikit melengkung di tepi.",
                                "A wider view. Edges may look slightly curved."), color = BarsilColors.Muted, style = MaterialTheme.typography.labelSmall)
                        }
                        Switch(o.ultraWide, { o = o.copy(ultraWide = it); onCommit(o) })
                    } else Text(tr("HP ini tidak membuka lensa ultra lebar untuk aplikasi pihak ketiga.",
                        "This phone does not expose its ultra-wide lens to third-party apps."),
                        color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                    // Selalu ada, supaya hasil deteksi bisa diperiksa dan dikirim ke pengembang.
                    TextButton({ showReport = true }) { Text(tr("LIHAT DAFTAR KAMERA HP", "VIEW PHONE CAMERA LIST")) }
                    if (showReport) {
                        var tick by remember { mutableIntStateOf(0) }
                        var testing by remember { mutableStateOf(false) }
                        val scope = rememberCoroutineScope()
                        val text = remember(tick) { UltraWide.report(ctx) }
                        AlertDialog(onDismissRequest = { showReport = false },
                            title = { Text(tr("Daftar kamera HP", "Phone camera list")) },
                            text = { androidx.compose.foundation.layout.Box(Modifier.heightIn(max = 380.dp)) {
                                androidx.compose.foundation.text.selection.SelectionContainer {
                                    Text(text, Modifier.verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall)
                                }
                            } },
                            confirmButton = { Row {
                                TextButton({
                                    testing = true
                                    scope.launch { val r = UltraWide.probe(ctx); testing = false; tick++
                                        if (r.startsWith("Hentikan")) android.widget.Toast.makeText(ctx, r, android.widget.Toast.LENGTH_LONG).show() }
                                }, enabled = !testing) { Text(if (testing) tr("MENGUJI…", "TESTING…") else tr("TES BUKA LENSA", "TEST LENSES")) }
                                TextButton({
                                    (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                                        .setPrimaryClip(android.content.ClipData.newPlainText("kamera", text))
                                    android.widget.Toast.makeText(ctx, tr("Disalin", "Copied"), android.widget.Toast.LENGTH_SHORT).show()
                                }) { Text(tr("SALIN", "COPY")) }
                            } },
                            dismissButton = { TextButton({ showReport = false }) { Text(tr("TUTUP", "CLOSE")) } })
                    }
                }
                ColorControls({ o }, { o = it }, onCommit, onPickLut)
            }
            SourceType.VIDEO -> VideoControls(src, o, { o = it }, onCommit, onPick)
            SourceType.IMAGE, SourceType.LOGO, SourceType.OVERLAY -> {
                TextButton(onPick) { Text(if (src.uri.isEmpty()) tr("PILIH FILE", "CHOOSE FILE") else tr("FILE DIPILIH ✓  (GANTI)", "FILE CHOSEN ✓  (CHANGE)")) }
                if (src.type in IMAGE_TYPES && src.uri.isNotEmpty()) {
                    val ctx = LocalContext.current
                    val scope = rememberCoroutineScope()
                    TextButton({
                        scope.launch {
                            val ratio = withContext(Dispatchers.IO) { imageAspect(ctx, src.uri) }
                            if (ratio != null) onCommit(o.fitRatio(ratio * o.keepW / o.keepH, portrait))
                        }
                    }, enabled = !src.locked) { Text(tr("RASIO ASLI (TIDAK GEPENG)", "ORIGINAL RATIO (NO STRETCH)")) }
                }
            }
            SourceType.BROWSER -> if (ElementFeed.isAsset(src.uri)) {
                if (src.uri.startsWith(Market.elementUri("avatar_"))) {
                    Text(tr("Karakter", "Character"), style = MaterialTheme.typography.labelSmall, color = BarsilColors.Muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("avatar_male" to tr("Laki-laki", "Male"), "avatar_male2" to tr("Laki-laki Perak", "Male Silver"),
                            "avatar_female" to tr("Perempuan", "Female"), "avatar_female2" to tr("Perempuan Aqua", "Female Aqua")).forEach { (id, label) ->
                            FilterChip(o.uri == Market.elementUri(id), { o = o.copy(uri = Market.elementUri(id)); onCommit(o) }, { Text(label) })
                        }
                    }
                    Text(tr("Mulutnya bergerak mengikuti mikrofon saat siaran atau rekaman. Di pratinjau hanya contoh gerakan.",
                        "The mouth follows your microphone while streaming or recording. The preview only shows a sample movement."),
                        color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                } else
                // Elemen bawaan Marketplace: tidak ada link luar, tidak ada suara, dan tidak butuh mode video.
                Text(tr("Elemen bawaan Marketplace. Memakai chat dan jumlah penonton dari akun TikTok yang diaktifkan di layar Koneksi.",
                    "Built-in Marketplace element. Uses chat and viewer count from the TikTok account enabled on the Connections screen."),
                    color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                Text(tr("Ukuran isi: ${(o.zoom * 100).toInt()}%", "Content size: ${(o.zoom * 100).toInt()}%"), style = MaterialTheme.typography.labelSmall, color = BarsilColors.Muted)
                Slider(o.zoom, { o = o.copy(zoom = it) }, valueRange = 0.5f..2.5f, onValueChangeFinished = { onCommit(o) })
                var nm by remember(src.id, src.name) { mutableStateOf(src.name) }
                OutlinedTextField(nm, { nm = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Nama", "Name")) })
                TextButton({ onCommit(o.copy(name = nm.trim().ifBlank { src.name })) }) { Text(tr("SIMPAN NAMA", "SAVE NAME")) }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Mode video lancar", "Smooth video mode"))
                        Text(tr("Untuk mediashare. Bagian hitam pekat jadi tembus pandang.", "For mediashare. Pure black becomes transparent."),
                            style = MaterialTheme.typography.labelSmall, color = BarsilColors.Muted)
                    }
                    Switch(o.smooth, { o = o.copy(smooth = it); onCommit(o) })
                }
                Text(tr("Ukuran isi: ${(o.zoom * 100).toInt()}%", "Content size: ${(o.zoom * 100).toInt()}%"), style = MaterialTheme.typography.labelSmall, color = BarsilColors.Muted)
                Slider(o.zoom, { o = o.copy(zoom = it) }, valueRange = 0.5f..2.5f, onValueChangeFinished = { onCommit(o) })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Suara", "Sound"), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Switch(!o.muted, { o = o.copy(muted = !it); onCommit(o) })
                }
                var nm by remember(src.id, src.name) { mutableStateOf(src.name) }
                OutlinedTextField(nm, { nm = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Nama", "Name")) })
                var link by remember(src.uri) { mutableStateOf(src.uri) }
                var bad by remember(src.uri) { mutableStateOf(false) }
                // Disamarkan karena link overlay memuat token rahasia (dan layar bisa sedang disiarkan).
                OutlinedTextField(link, { link = it; bad = false }, Modifier.fillMaxWidth(), singleLine = true,
                    isError = bad, label = { Text(if (bad) tr("Link harus https", "Link must be https") else tr("Link overlay", "Overlay link")) },
                    visualTransformation = PasswordVisualTransformation())
                Row {
                    TextButton({
                        val url = normalizeWidgetUrl(link)
                        if (url == null) bad = true else onCommit(o.copy(uri = url, name = nm.trim().ifBlank { src.name }))
                    }) { Text(tr("SIMPAN", "SAVE")) }
                    TextButton({ onTest(src.uri) }) { Text(tr("PRATINJAU", "PREVIEW")) }
                }
            }
            else -> {}
        }
    }
}

/** File, suara, pengulangan, dan chroma key untuk layer video. */
@Composable
private fun VideoControls(src: Source, o: Source, set: (Source) -> Unit, onCommit: (Source) -> Unit, onPick: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    fun pick(n: Source) { set(n); onCommit(n) }
    @Composable fun toggle(label: String, on: Boolean, change: (Boolean) -> Source) =
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            Switch(on, { pick(change(it)) })
        }
    // Nilai slider dipegang sendiri selama digeser, disimpan saat dilepas.
    @Composable fun level(label: String, value: Float, max: Float, change: (Float) -> Source) {
        var v by remember(value) { mutableFloatStateOf(value) }
        Text("$label: ${(v / max * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = BarsilColors.Muted)
        Slider(v, { v = it }, valueRange = 0f..max, onValueChangeFinished = { pick(change(v)) })
    }
    TextButton(onPick) { Text(if (src.uri.isEmpty()) tr("PILIH VIDEO DARI GALERI", "CHOOSE VIDEO FROM GALLERY") else tr("VIDEO DIPILIH ✓  (GANTI)", "VIDEO CHOSEN ✓  (CHANGE)")) }
    toggle(tr("Suara video", "Video sound"), !o.muted) { o.copy(muted = !it) }
    toggle(tr("Ulangi terus", "Loop"), o.loop) { o.copy(loop = it) }
    toggle(tr("Chroma key (hapus latar)", "Chroma key (remove background)"), o.chroma) { o.copy(chroma = it) }
    if (o.chroma) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(tr("Hijau", "Green") to "#00FF00", tr("Biru", "Blue") to "#0000FF", "Magenta" to "#FF00FF").forEach { (name, hex) ->
                FilterChip(o.chromaColor == hex, { pick(o.copy(chromaColor = hex)) }, { Text(name) })
            }
        }
        if (src.uri.isNotEmpty()) TextButton({
            scope.launch {
                // Warna sebenarnya layar hijau jarang persis; diambil dari pojok kiri atas gambar video.
                val c = withContext(Dispatchers.IO) { videoStill(ctx, src.uri)?.let { it.getPixel(it.width / 20, it.height / 20) } }
                if (c != null) pick(o.copy(chromaColor = "#%06X".format(c and 0xFFFFFF)))
            }
        }) { Text(tr("AMBIL WARNA DARI POJOK VIDEO", "PICK COLOR FROM VIDEO CORNER")) }
        level(tr("Kemiripan warna", "Color similarity"), o.chromaSim, 0.5f) { o.copy(chromaSim = it) }
        level(tr("Kehalusan tepi", "Edge softness"), o.chromaSmooth, 0.3f) { o.copy(chromaSmooth = it) }
        level(tr("Buang pantulan warna", "Remove color spill"), o.chromaSpill, 0.4f) { o.copy(chromaSpill = it) }
    }
    Text(tr("Video diputar di pratinjau, termasuk chroma key.", "The video plays in the preview, including chroma key."),
        color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
}

/** Warna dan LUT, dipakai webcam USB dan kamera HP. */
@Composable
private fun ColorControls(get: () -> Source, set: (Source) -> Unit, onCommit: (Source) -> Unit, onPickLut: () -> Unit) {
    val o = get()
    @Composable fun fs(label: String, v: Float, r: ClosedFloatingPointRange<Float>, show: String, change: (Float) -> Source) {
        Text("$label: $show", style = MaterialTheme.typography.labelSmall, color = BarsilColors.Muted)
        Slider(v, { set(change(it)) }, valueRange = r, onValueChangeFinished = { onCommit(get()) })
    }
    fun pick(n: Source) { set(n); onCommit(n) }
    Text(tr("Warna", "Color"), style = MaterialTheme.typography.labelMedium, color = BarsilColors.Ink, modifier = Modifier.padding(top = 8.dp))
    fs(tr("Kecerahan", "Brightness"), o.brightness, -0.5f..0.5f, "${(o.brightness * 100).toInt()}") { o.copy(brightness = it) }
    fs(tr("Kontras", "Contrast"), o.contrast, 0.5f..1.5f, "${(o.contrast * 100).toInt()}%") { o.copy(contrast = it) }
    fs(tr("Saturasi", "Saturation"), o.saturation, 0f..2f, "${(o.saturation * 100).toInt()}%") { o.copy(saturation = it) }
    fs(tr("Suhu (dingin ↔ hangat)", "Temperature (cool ↔ warm)"), o.warmth, -1f..1f, "${(o.warmth * 100).toInt()}") { o.copy(warmth = it) }
    TextButton({ pick(o.copy(brightness = 0f, contrast = 1f, saturation = 1f, warmth = 0f)) }) { Text(tr("RESET WARNA", "RESET COLOR")) }
    Text("LUT: ${Luts.labelOf(o.lut)}", style = MaterialTheme.typography.labelMedium, color = BarsilColors.Ink,
        modifier = Modifier.padding(top = 4.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(o.lut.isEmpty(), { pick(o.copy(lut = "")) }, { Text(tr("Tanpa", "None")) })
        Luts.presetNames.forEach { n ->
            val ref = Luts.presetRef(n)
            FilterChip(o.lut == ref, { pick(o.copy(lut = ref)) }, { Text(Luts.display(n)) })
        }
    }
    TextButton(onPickLut) { Text(tr("PILIH FILE LUT (.cube / PNG 512×512)", "CHOOSE LUT FILE (.cube / PNG 512×512)")) }
    if (o.lut.isNotEmpty()) fs(tr("Kekuatan LUT", "LUT strength"), o.lutStrength, 0f..1f, "${(o.lutStrength * 100).toInt()}%") { o.copy(lutStrength = it) }
    Text(tr("Pratinjau LUT di HP hanya perkiraan; hasil sebenarnya terlihat di siaran.", "The LUT preview on the phone is approximate; the real result shows in the stream."),
        color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
}

/** Pilih scene tujuan untuk menyalin atau memindahkan sebuah source. */
@Composable
private fun CopySourceDialog(label: String, isMain: Boolean, others: List<Scene>, onDismiss: () -> Unit, onDone: (Set<String>, Boolean) -> Unit) {
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    var move by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(tr("Salin $label", "Copy $label")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (others.isEmpty()) Text(tr("Belum ada scene lain. Buat dulu di tab Scenes.", "No other scene yet. Create one in the Scenes tab."))
                else {
                    Text(tr("Pilih scene tujuan:", "Choose target scenes:"), color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                    others.forEach { sc ->
                        val on = sc.id in chosen
                        Row(Modifier.fillMaxWidth().clickable { chosen = if (on) chosen - sc.id else chosen + sc.id },
                            verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(on, { chosen = if (it) chosen + sc.id else chosen - sc.id })
                            Text(sc.name)
                        }
                    }
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth().clickable { move = !move }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(move, { move = it })
                        Text(tr("Pindahkan (hapus dari scene ini)", "Move (remove from this scene)"))
                    }
                    if (isMain)
                        Text(tr("Ini sumber video utama. Di scene tujuan, sumber ini yang akan dipakai sebagai latar.", "This is the main video source. In the target scene it will be used as the background."),
                            color = BarsilColors.Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            if (others.isNotEmpty()) TextButton({ onDone(chosen, move) }, enabled = chosen.isNotEmpty()) {
                Text(if (move) tr("PINDAHKAN", "MOVE") else tr("SALIN", "COPY")) }
        },
        dismissButton = { TextButton(onDismiss) { Text(tr("BATAL", "CANCEL")) } })
}
