package id.barsil.streamstudio.data

enum class MarketTab { SCENE, WIDGET, ELEMENT }

/**
 * Satu barang di Marketplace. [kind] memilih gambar contoh di kartu. Posisi (x, y, w, h) berupa pecahan kanvas;
 * [px]..[ph] dipakai saat kanvas potret (9:16).
 */
data class MarketItem(
    val id: String, val tab: MarketTab, val cat: String, val title: String, val platform: String, val kind: String,
    val x: Float = 0f, val y: Float = 0f, val w: Float = 0.3f, val h: Float = 0.3f,
    val px: Float = x, val py: Float = y, val pw: Float = w, val ph: Float = h,
    /** Widget donasi: pengguna harus menempel link overlay dari dashboard layanannya. */
    val needsLink: Boolean = false, val hint: String = ""
)

object Market {
    /** Kunci kategori; teks yang tampil ada di [catLabel]. */
    const val ALL = "all"

    fun catLabel(cat: String): String = when (cat) {
        ALL -> tr("Semua", "All")
        "karakter" -> tr("Karakter", "Character")
        "html" -> "Custom HTML"
        "song" -> "Song Request"
        "songtema" -> tr("Tema Song", "Song Themes")
        "chat" -> tr("Pesan Chat", "Chat")
        "feed" -> "Event Feed"
        "leaderboard" -> "Leaderboard"
        "donasi" -> tr("Donasi", "Donations")
        "game" -> "Gaming"
        "ngobrol" -> tr("Ngobrol", "Chatting")
        "podcast" -> "Podcast"
        else -> cat
    }

    fun cats(tab: MarketTab): List<String> = listOf(ALL) + items.filter { it.tab == tab }.map { it.cat }.distinct()

    fun elementUri(id: String) = "asset://el/$id"

    private fun el(id: String, cat: String, title: String, kind: String, x: Float, y: Float, w: Float, h: Float,
                   px: Float, py: Float, pw: Float, ph: Float) =
        MarketItem(id, MarketTab.ELEMENT, cat, title, "Platform · " + catLabel(cat), kind, x, y, w, h, px, py, pw, ph)

    private fun songThemes(): List<MarketItem> {
        val names = listOf("neon" to "Neon", "sunset" to "Sunset", "glass" to tr("Kaca", "Glass"),
            "light" to tr("Terang", "Light"), "minimal" to "Minimal", "tiktok" to "TikTok")
        val base = listOf(
            Triple("player", "Song Request Player", floatArrayOf(.03f, .05f, .36f, .46f, .04f, .06f, .92f, .34f)),
            Triple("queue", "Song Request " + tr("Antrean", "Queue"), floatArrayOf(.66f, .06f, .31f, .50f, .04f, .06f, .92f, .30f)),
            Triple("now", "Song Request " + tr("Sedang Diputar", "Now Playing"), floatArrayOf(.03f, .06f, .34f, .20f, .04f, .06f, .92f, .12f)))
        return names.flatMap { (t, label) -> base.map { (e, title, p) ->
            el("song_${e}_$t", "songtema", "$title · $label", (if (e == "queue") "queue" else "now") + ":" + t,
                p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]) } }
    }

    /** Dibuat ulang tiap dibaca supaya teksnya ikut bahasa yang sedang dipakai. */
    val items: List<MarketItem> get() = listOf(
        // ---- Elemen ----
        el("avatar_male", "karakter", tr("Karakter Laki-laki", "Male Character"), "avatar_m", .02f, .55f, .22f, .45f, .02f, .70f, .46f, .28f),
        el("avatar_female", "karakter", tr("Karakter Perempuan", "Female Character"), "avatar_f", .02f, .55f, .22f, .45f, .02f, .70f, .46f, .28f),
        el("avatar_male2", "karakter", tr("Karakter Laki-laki · Perak", "Male Character · Silver"), "avatar_m2", .02f, .55f, .22f, .45f, .02f, .70f, .46f, .28f),
        el("avatar_female2", "karakter", tr("Karakter Perempuan · Aqua", "Female Character · Aqua"), "avatar_f2", .02f, .55f, .22f, .45f, .02f, .70f, .46f, .28f),
        el("chat_card_glass", "feed", "Chat Card Glass Blur", "card", .03f, .42f, .32f, .54f, .04f, .56f, .92f, .38f),
        el("chat_bubble_glass", "feed", "Chat Bubble Glass Vertical", "bubble", .03f, .44f, .30f, .52f, .04f, .56f, .90f, .38f),
        el("chat_glass_rows", "feed", "Chat Glass Blur Vertical 4 Rows", "rows", .03f, .62f, .40f, .34f, .04f, .70f, .92f, .26f),
        el("viewer_counter", "html", "Live Viewer Counter", "counter", .03f, .04f, .22f, .22f, .05f, .05f, .55f, .12f),
        el("brand_wheel", "html", "Text Brand Static and Dynamic Chat Wheel", "wheel", .03f, .06f, .28f, .26f, .04f, .06f, .70f, .16f),
        el("chat_box_fluid", "html", "Chat Box Fluid Glass", "quote", .55f, .38f, .42f, .40f, .05f, .66f, .90f, .22f),
        el("lb_gift", "leaderboard", "Leaderboard Gift", "lb_gift", .03f, .10f, .26f, .56f, .04f, .40f, .80f, .30f),
        el("lb_like", "leaderboard", "Leaderboard Like", "lb_like", .03f, .10f, .26f, .56f, .04f, .40f, .80f, .30f),
        el("chat_classic", "chat", "Chat Klasik Bersih", "classic", .03f, .40f, .30f, .56f, .04f, .58f, .90f, .36f),
        el("chat_ticker", "chat", "Chat Ticker Satu Baris", "ticker", .05f, .88f, .90f, .08f, .04f, .92f, .92f, .05f),
        el("song_player", "song", "Song Request Player", "now", .03f, .05f, .36f, .46f, .04f, .06f, .92f, .34f),
        el("song_queue", "song", "Song Request Antrean", "queue", .66f, .06f, .31f, .50f, .04f, .06f, .92f, .30f),
        el("song_now", "song", "Song Request Sedang Diputar", "now", .03f, .06f, .34f, .20f, .04f, .06f, .92f, .12f),

        // Tema Song Request: elemen yang sama dengan warna berbeda (kartu pratinjau memakai tema yang sama).
        *songThemes().toTypedArray(),

        // ---- Widget (butuh link overlay dari layanan masing-masing) ----
        MarketItem("w_saweria", MarketTab.WIDGET, "donasi", "Alert Saweria", "Platform · " + catLabel("donasi"), "alert", needsLink = true,
            hint = "Saweria"),
        MarketItem("w_sociabuzz", MarketTab.WIDGET, "donasi", "Alert Sociabuzz", "Platform · " + catLabel("donasi"), "alert", needsLink = true,
            hint = "Sociabuzz"),
        MarketItem("w_tako", MarketTab.WIDGET, "donasi", "Alert Tako", "Platform · " + catLabel("donasi"), "alert", needsLink = true, hint = "Tako"),
        MarketItem("w_mediashare", MarketTab.WIDGET, "donasi", "Mediashare", "Platform · " + catLabel("donasi"), "media", needsLink = true,
            hint = "Mediashare"),
        MarketItem("w_goal", MarketTab.WIDGET, "donasi", tr("Target Donasi", "Donation Goal"), "Platform · " + catLabel("donasi"), "goal",
            needsLink = true, hint = "Target"),
        MarketItem("w_custom", MarketTab.WIDGET, "html", "Custom URL", "Platform · Custom HTML", "url", needsLink = true, hint = "Widget"),

        // ---- Scene (membuat scene baru siap pakai) ----
        MarketItem("s_game", MarketTab.SCENE, "game", "Gaming Chat Feed", "Scene · Gaming", "scene_game"),
        MarketItem("s_talk", MarketTab.SCENE, "ngobrol", "Just Chatting Glass", "Scene · " + catLabel("ngobrol"), "scene_talk"),
        MarketItem("s_podcast", MarketTab.SCENE, "podcast", "Podcast Quote", "Scene · Podcast", "scene_podcast"),
        MarketItem("s_song", MarketTab.SCENE, "game", "Gaming Song Request", "Scene · Gaming", "scene_song")
    )

    private fun placed(it: MarketItem, portrait: Boolean) = Source(
        id = "", type = SourceType.BROWSER, name = it.title, uri = elementUri(it.id), muted = true,
        x = if (portrait) it.px else it.x, y = if (portrait) it.py else it.y,
        w = if (portrait) it.pw else it.w, h = if (portrait) it.ph else it.h)

    /** Source untuk sebuah elemen, ditaruh di posisi bawaannya. */
    fun elementSource(item: MarketItem, portrait: Boolean) = placed(item, portrait)

    private fun byId(id: String) = items.first { it.id == id }

    /** Isi scene siap pakai: sumber video utama + elemen. */
    fun sceneSources(item: MarketItem, portrait: Boolean): List<Source> {
        val main = { t: SourceType, n: String -> Source("", t, n, x = 0f, y = 0f, w = 1f, h = 1f) }
        val e = { id: String -> placed(byId(id), portrait) }
        return when (item.id) {
            "s_game" -> listOf(main(SourceType.SCREEN, "Screen Capture"), e("viewer_counter"), e("chat_card_glass"))
            "s_talk" -> listOf(main(SourceType.CAMERA_FRONT, "Front Camera"), e("viewer_counter"), e("chat_bubble_glass"))
            "s_podcast" -> listOf(main(SourceType.CAMERA_FRONT, "Front Camera"), e("brand_wheel"), e("chat_box_fluid"))
            else -> listOf(main(SourceType.SCREEN, "Screen Capture"), e("song_player"), e("chat_ticker"))
        }
    }
}
