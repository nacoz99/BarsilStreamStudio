package id.barsil.streamstudio.ui.sources

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.barsil.streamstudio.data.*
import id.barsil.streamstudio.ui.theme.BarsilColors

/**
 * Marketplace: scene, widget, dan elemen siap pakai. Ketuk kartu untuk langsung memasangnya ke scene.
 * Panel menutupi layar Sources; ketuk latar gelap, geser handle ke bawah, atau tombol Kembali untuk menutup.
 */
@Composable
fun MarketplaceSheet(
    onClose: () -> Unit,
    onElement: (MarketItem) -> Unit,
    onWidget: (MarketItem) -> Unit,
    onScene: (MarketItem) -> Unit
) {
    BackHandler { onClose() }
    var tab by remember { mutableStateOf(MarketTab.ELEMENT) }
    var cat by remember { mutableStateOf(Market.ALL) }
    val all = Market.items
    val tabItems = all.filter { it.tab == tab }
    val cats = Market.cats(tab)
    val shown = if (cat == Market.ALL || cat !in cats) tabItems else tabItems.filter { it.cat == cat }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).pointerInput(Unit) { detectTapGestures { onClose() } })
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.93f)
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(BarsilColors.Panel)
            .pointerInput(Unit) { detectTapGestures { } }) {
            // Handle: geser ke bawah untuk menutup.
            Box(Modifier.fillMaxWidth().height(34.dp).pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(onDragStart = { total = 0f }, onDragEnd = { if (total > 120f) onClose() }) { _, d -> total += d }
            }, Alignment.Center) {
                Box(Modifier.size(width = 44.dp, height = 5.dp).clip(CircleShape).background(BarsilColors.Muted.copy(alpha = 0.55f)))
            }
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Marketplace", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                Text("Barsil Store", color = BarsilColors.Muted, fontSize = 15.sp, modifier = Modifier.padding(bottom = 4.dp))
                Spacer(Modifier.weight(1f))
                IconButton(onClose) { Icon(Icons.Default.Close, tr("Tutup", "Close")) }
            }
            Spacer(Modifier.height(14.dp))
            // Tab Scene / Widget / Elemen
            Row(Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(48.dp).clip(RoundedCornerShape(16.dp))
                .background(BarsilColors.Background.copy(alpha = 0.45f)).border(1.dp, BarsilColors.Line, RoundedCornerShape(16.dp)).padding(3.dp)) {
                listOf(MarketTab.SCENE to "Scene", MarketTab.WIDGET to "Widget", MarketTab.ELEMENT to tr("Elemen", "Elements")).forEach { (t, label) ->
                    val on = tab == t
                    Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(13.dp))
                        .background(if (on) BarsilColors.Background else Color.Transparent)
                        .then(if (on) Modifier.border(1.5.dp, BarsilColors.Accent.copy(alpha = 0.55f), RoundedCornerShape(13.dp)) else Modifier)
                        .clickable { tab = t; cat = Market.ALL }, Alignment.Center) {
                        Text(label, fontSize = 16.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (on) MaterialTheme.colorScheme.onSurface else BarsilColors.Muted)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            // Filter kategori
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(cats) { c ->
                    val on = cat == c
                    Box(Modifier.height(42.dp).clip(RoundedCornerShape(50))
                        .background(if (on) BarsilColors.Accent.copy(alpha = 0.18f) else Color.Transparent)
                        .border(1.5.dp, if (on) BarsilColors.Accent else BarsilColors.Line, RoundedCornerShape(50))
                        .clickable { cat = c }.padding(horizontal = 20.dp), Alignment.Center) {
                        Text(Market.catLabel(c), fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (on) BarsilColors.Ink else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyVerticalGrid(GridCells.Fixed(2), Modifier.weight(1f).padding(horizontal = 16.dp),
                contentPadding = PaddingValues(top = 6.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (tab == MarketTab.SCENE) item(span = { GridItemSpan(2) }) {
                    Text(tr("Membuat scene baru lengkap dengan sumber video dan elemennya, lalu langsung dipakai.",
                        "Creates a new scene with its video source and elements, then switches to it."),
                        color = BarsilColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp))
                }
                if (tab == MarketTab.WIDGET) item(span = { GridItemSpan(2) }) {
                    Text(tr("Widget memakai link overlay dari dashboard layanan Anda; aplikasi akan meminta link-nya.",
                        "Widgets use the overlay link from your service dashboard; the app will ask for it."),
                        color = BarsilColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp))
                }
                items(shown, key = { it.id }) { item ->
                    MarketCard(item) {
                        when (item.tab) {
                            MarketTab.ELEMENT -> onElement(item)
                            MarketTab.WIDGET -> onWidget(item)
                            MarketTab.SCENE -> onScene(item)
                        }
                    }
                }
                if (tab == MarketTab.ELEMENT) item(span = { GridItemSpan(2) }) {
                    Text(tr("Elemen memakai chat dan jumlah penonton dari akun TikTok yang diaktifkan di layar Koneksi. Di pratinjau, contoh data tampil sampai ada data asli.",
                        "Elements use chat and viewer count from the TikTok account enabled on the Connections screen. The preview shows sample data until real data arrives."),
                        color = BarsilColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(4.dp))
                }
            }
        }
    }
}

@Composable
private fun MarketCard(item: MarketItem, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(20.dp)).background(BarsilColors.PanelHigh.copy(alpha = 0.55f))
        .border(1.dp, BarsilColors.Line, RoundedCornerShape(20.dp)).clickable(onClick = onClick)) {
        // Gambar contoh
        Box(Modifier.fillMaxWidth().aspectRatio(1.28f).background(Color(0xFF0C0E13)).padding(10.dp), Alignment.Center) {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF1B2A1E), Color(0xFF2C3A27))))) {
                Thumb(item.kind)
            }
        }
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.title, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 21.sp)
            Text(item.platform, color = BarsilColors.Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(tr("Gratis", "Free"), Color(0xFF4ADE80))
                if (item.needsLink) Pill(tr("Perlu link", "Needs link"), Color(0xFFFBBF24), Color(0xFF3A2E10))
                else Pill(tr("Cocok di HP", "Phone-friendly"), Color(0xFF4ADE80))
            }
        }
    }
}

@Composable
private fun Pill(text: String, fg: Color, bg: Color = Color(0xFF143A2B)) {
    Box(Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 11.dp, vertical = 6.dp)) {
        Text(text, color = fg, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------------------------
// Gambar contoh di kartu: tiruan sederhana dari tampilan elemen, digambar dengan Compose.
// ---------------------------------------------------------------------------------------------

private val SAMPLE = listOf("nana" to "liked x8", "kevin" to "wkwk mantap", "rio_gamer" to "sent Lion x10", "Dewi" to "halo kak")

@Composable
private fun Glass(modifier: Modifier = Modifier, radius: Int = 9, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(radius.dp)
    Box(modifier.clip(shape).background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.17f), Color.White.copy(alpha = 0.05f))))
        .border(0.8.dp, Color.White.copy(alpha = 0.24f), shape), content = content)
}

@Composable
private fun Dot(size: Int, seed: String) {
    val h = (seed.hashCode().toLong() and 0x7fffffff) % 360
    val c = Color.hsv(h.toFloat(), 0.55f, 0.75f)
    Box(Modifier.size(size.dp).clip(CircleShape).background(c))
}

private class SongPal(val bg: Color, val border: Color, val accent: Color, val head: Color, val text: Color, val sub: Color)

/** Warna kartu pratinjau; harus sejalan dengan tema di assets/el/song_*.html. */
private fun songPalette(theme: String) = when (theme) {
    "neon" -> SongPal(Color(0xE00E061E), Color(0xFFD946EF), Color(0xFFE879F9), Color(0xFFC4B5FD), Color.White, Color(0xFFE9D5FF))
    "sunset" -> SongPal(Color(0xE62C101A), Color(0x73FB923C), Color(0xFFFB923C), Color(0xFFFDBA74), Color.White, Color(0xFFFED7AA))
    "glass" -> SongPal(Color(0x40FFFFFF), Color(0x61FFFFFF), Color.White, Color.White, Color.White, Color(0xFFF1F5F9))
    "light" -> SongPal(Color(0xF5FFFFFF), Color(0x1A000000), Color(0xFF2563EB), Color(0xFF2563EB), Color(0xFF111827), Color(0xFF4B5563))
    "minimal" -> SongPal(Color.Transparent, Color.Transparent, Color(0xFF22D3EE), Color(0xFF8AB4FF), Color.White, Color(0xFFF1F5F9))
    "tiktok" -> SongPal(Color(0xEB000000), Color(0xFF25F4EE), Color(0xFFFE2C55), Color(0xFF25F4EE), Color.White, Color(0xFFC6CCD8))
    else -> SongPal(Color(0xE61D1736), Color(0x55BE96FF), Color(0xFFC084FC), Color(0xFFD8C4FF), Color.White, Color(0xFFAEB4C6))
}

@Composable
private fun Thumb(fullKind: String) {
    val kind = fullKind.substringBefore(':')
    val pal = songPalette(fullKind.substringAfter(':', ""))
    when (kind) {
        "avatar_m", "avatar_f", "avatar_m2", "avatar_f2" -> androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(when (kind) {
                "avatar_m" -> id.barsil.streamstudio.R.drawable.avatar_thumb_male
                "avatar_m2" -> id.barsil.streamstudio.R.drawable.avatar_thumb_male2
                "avatar_f" -> id.barsil.streamstudio.R.drawable.avatar_thumb_female
                else -> id.barsil.streamstudio.R.drawable.avatar_thumb_female2
            }), null, Modifier.fillMaxSize().padding(top = 6.dp),
            contentScale = androidx.compose.ui.layout.ContentScale.Fit, alignment = Alignment.BottomCenter)
        "card" -> Column(Modifier.fillMaxSize().padding(10.dp), Arrangement.spacedBy(4.dp, Alignment.Bottom)) {
            SAMPLE.forEach { (u, t) ->
                Glass(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Dot(14, u)
                        Column { Text(u, fontSize = 7.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 8.sp); Text(t, fontSize = 8.sp, fontStyle = FontStyle.Italic, lineHeight = 9.sp) }
                    }
                }
            }
        }
        "bubble" -> Column(Modifier.fillMaxSize().padding(10.dp), Arrangement.spacedBy(4.dp, Alignment.Bottom)) {
            SAMPLE.forEach { (u, t) ->
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Dot(9, u)
                    Column { Text(u, fontSize = 6.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 7.sp)
                        Glass(radius = 8) { Text(t, Modifier.padding(horizontal = 6.dp, vertical = 2.dp), fontSize = 7.sp, fontStyle = FontStyle.Italic) } }
                }
            }
        }
        "rows" -> Column(Modifier.fillMaxSize().padding(10.dp), Arrangement.spacedBy(5.dp, Alignment.CenterVertically)) {
            SAMPLE.forEach { (u, t) ->
                Glass(Modifier.fillMaxWidth(), radius = 10) {
                    Row(Modifier.padding(horizontal = 6.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Dot(9, u); Text(u, fontSize = 7.sp, fontWeight = FontWeight.ExtraBold); Text(t, fontSize = 7.sp, fontStyle = FontStyle.Italic, maxLines = 1)
                    }
                }
            }
        }
        "classic" -> Column(Modifier.fillMaxSize().padding(10.dp), Arrangement.spacedBy(3.dp, Alignment.Bottom)) {
            SAMPLE.forEach { (u, t) ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(u, fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, color = Color.hsv(((u.hashCode().toLong() and 0x7fffffff) % 360).toFloat(), 0.4f, 1f))
                    Text(t, fontSize = 8.sp, color = Color.White)
                }
            }
        }
        "lb_gift", "lb_like" -> Column(Modifier.fillMaxSize().padding(10.dp), Arrangement.spacedBy(3.dp, Alignment.CenterVertically)) {
            Text(if (kind == "lb_gift") "\uD83C\uDF81 TOP GIFT" else "\u2764 TOP LIKE", fontSize = 7.sp, fontWeight = FontWeight.Black,
                color = if (kind == "lb_gift") Color(0xFFFBBF24) else Color(0xFFFB7185))
            listOf("rio_gamer" to (if (kind == "lb_gift") "12.500" else "3.402"), "Dewi" to (if (kind == "lb_gift") "8.800" else "2.951"),
                "budi.gg" to (if (kind == "lb_gift") "5.200" else "1.870"), "nana" to (if (kind == "lb_gift") "1.500" else "940")).forEachIndexed { i, (u, v) ->
                Glass(Modifier.fillMaxWidth(), radius = 7) {
                    Row(Modifier.padding(horizontal = 5.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${i + 1}", fontSize = 7.sp, fontWeight = FontWeight.Black,
                            color = listOf(Color(0xFFFBBF24), Color(0xFFCBD5E1), Color(0xFFD97706), Color.White)[i])
                        Dot(9, u)
                        Text(u, Modifier.weight(1f), fontSize = 7.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        Text(v, fontSize = 7.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        "ticker" -> Box(Modifier.fillMaxSize(), Alignment.Center) {
            Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0xCC12151F)).border(0.8.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                .padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Dot(14, "budi"); Text("budi.gg", fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF7DD3FC)); Text("gas kak push mythic!", fontSize = 8.sp)
            }
        }
        "counter" -> Box(Modifier.fillMaxSize().padding(14.dp)) {
            Column(Modifier.align(Alignment.Center)) {
                Row(Modifier.padding(start = 10.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFFE11D3A)).padding(horizontal = 7.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(Color.White)); Text("LIVE", fontSize = 7.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic)
                }
                Row(Modifier.clip(RoundedCornerShape(4.dp)).background(Brush.linearGradient(listOf(Color(0xFF2B2F3B), Color(0xFF12141B))))
                    .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(4.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Column { Text("VIEWERS", fontSize = 5.sp, color = Color(0xFF9AA3B5), fontWeight = FontWeight.Bold); Text("1.284", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold) }
                    Column { Text("PEAK", fontSize = 5.sp, color = Color(0xFF9AA3B5), fontWeight = FontWeight.Bold); Text("1.960", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold) }
                }
            }
        }
        "wheel" -> Row(Modifier.fillMaxSize().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(Brush.radialGradient(listOf(Color(0xFFFFD1F3), Color(0xFFB06CFF), Color(0xFFFF8A5C)))))
            Column {
                Text("Streaming", fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, color = Color.White.copy(alpha = 0.3f))
                Text("Gaming", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                Text("Podcast", fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, color = Color.White.copy(alpha = 0.3f))
            }
        }
        "quote" -> Box(Modifier.fillMaxSize().padding(14.dp), Alignment.Center) {
            Glass(Modifier.fillMaxWidth(), radius = 12) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("\u201C", fontSize = 16.sp, fontWeight = FontWeight.Black, lineHeight = 10.sp, color = Color.White.copy(alpha = 0.7f))
                    Text("gas kak push mythic!", fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Dot(10, "budi"); Text("BUDI.GG", fontSize = 5.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
        "queue" -> Box(Modifier.fillMaxSize().padding(10.dp)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(pal.bg).border(0.8.dp, pal.border, RoundedCornerShape(9.dp)).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("\u266B SONG REQUEST", fontSize = 6.sp, fontWeight = FontWeight.ExtraBold, color = pal.head)
                listOf("Lathi - Weird Genius", "Sial - Mahalini", "Komang - Raim Laode").forEachIndexed { i, s ->
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(if (i == 0) pal.accent else pal.border), Alignment.Center) { Text("${i + 1}", fontSize = 5.sp, fontWeight = FontWeight.Bold) }
                        Text(s, fontSize = 7.sp, fontWeight = FontWeight.Bold, maxLines = 1, color = pal.text)
                    }
                }
            }
        }
        "now" -> Box(Modifier.fillMaxSize().padding(12.dp), Alignment.Center) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(pal.bg).border(0.8.dp, pal.border, RoundedCornerShape(10.dp)).padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(Brush.sweepGradient(listOf(pal.accent, pal.head, pal.accent))), Alignment.Center) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF12101E))) }
                Column { Text("NOW PLAYING", fontSize = 5.sp, fontWeight = FontWeight.ExtraBold, color = pal.head); Text("Lathi - Weird Genius", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, color = pal.text)
                    Text("Berikutnya: Sial", fontSize = 6.sp, color = pal.sub) }
            }
        }
        "alert" -> IconNote(Icons.Default.CardGiftcard, "Budi donasi Rp 10.000", Color(0xFFFBBF24))
        "media" -> IconNote(Icons.Default.PlayCircle, "Mediashare", Color(0xFFF472B6))
        "goal" -> Box(Modifier.fillMaxSize().padding(16.dp), Alignment.Center) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("Target Donasi", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f))) {
                    Box(Modifier.fillMaxWidth(0.62f).fillMaxHeight().background(Brush.horizontalGradient(listOf(Color(0xFF34D399), Color(0xFF22D3EE)))))
                }
                Text("Rp 620.000 / 1.000.000", fontSize = 7.sp, color = Color.White.copy(alpha = 0.75f))
            }
        }
        "url" -> IconNote(Icons.Default.Language, "https://…", Color(0xFF38BDF8))
        "scene_game", "scene_song" -> SceneThumb(screen = true, kind)
        else -> SceneThumb(screen = false, kind)
    }
}

@Composable
private fun IconNote(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color) {
    Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(34.dp), tint = tint)
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, color = Color.White.copy(alpha = 0.9f))
    }
}

/** Gambar mini sebuah scene: latar (layar HP atau kamera) ditambah kotak-kotak elemen. */
@Composable
private fun SceneThumb(screen: Boolean, kind: String) {
    Box(Modifier.fillMaxSize()) {
        // Latar: layar game (bidang berwarna) atau kamera (siluet orang)
        if (screen) {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF2B1B4A), Color(0xFF123B52)))))
            Box(Modifier.align(Alignment.Center).size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.07f)))
        } else {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF30363F), Color(0xFF1B1F26)))))
            Box(Modifier.align(Alignment.Center).offset(y = (-6).dp).size(26.dp).clip(CircleShape).background(Color(0xFF59616E)))
            Box(Modifier.align(Alignment.BottomCenter).size(width = 60.dp, height = 28.dp).clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(Color(0xFF59616E)))
        }
        if (kind != "scene_song") Box(Modifier.align(Alignment.TopStart).padding(8.dp)) {
            if (kind == "scene_podcast") Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(Brush.radialGradient(listOf(Color(0xFFFFD1F3), Color(0xFFB06CFF)))))
                Text("Podcast", fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
            } else Row(Modifier.clip(RoundedCornerShape(3.dp)).background(Color(0xFFE11D3A)).padding(horizontal = 5.dp, vertical = 1.dp)) {
                Text("LIVE 1.2k", fontSize = 6.sp, fontWeight = FontWeight.Black)
            }
        } else Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(width = 44.dp, height = 34.dp).clip(RoundedCornerShape(6.dp))
            .background(Color(0xE61D1736)).border(0.6.dp, Color(0x55BE96FF), RoundedCornerShape(6.dp)))
        Column(Modifier.align(Alignment.BottomStart).padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (kind == "scene_song") Box(Modifier.size(width = 90.dp, height = 12.dp).clip(RoundedCornerShape(50)).background(Color(0xCC12151F)))
            else repeat(2) { Glass(Modifier.size(width = if (kind == "scene_podcast") 110.dp else 62.dp, height = 12.dp), radius = 6) {} }
        }
    }
}
