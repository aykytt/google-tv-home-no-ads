package com.evim.anaekran

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.media.tv.TvContract
import android.media.tv.TvInputManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class Uyg(val paket: String, val ad: String, val baslat: Intent, var banner: Drawable?, var ikon: Drawable?)

class HomeActivity : Activity() {

    companion object {
        /** İlk açılışta öne alınan uygulamalar (yüklüyse); kalan yer diğer yüklü uygulamalarla dolar. */
        val VARSAYILAN_SIRA = listOf(
            "com.google.android.youtube.tv", "com.netflix.ninja", "com.amazon.amazonvideo.livingroom",
            "com.disney.disneyplus", "com.apple.atve.androidtv.appletv", "com.spotify.tv.android"
        )
        const val ILK_SAYI = 12
        val ADLAR = mapOf(
            "com.amazon.amazonvideo.livingroom" to "Prime Video", "com.apple.atve.androidtv.appletv" to "Apple TV",
            "com.google.android.youtube.tv" to "YouTube", "com.disney.disneyplus" to "Disney+",
            "com.spotify.tv.android" to "Spotify", "com.netflix.ninja" to "Netflix"
        )
        // Ana ekranda gösterilmeyecek sistem parçaları (Philips TV'lerdekiler dahil; başka markada zararsız)
        val GIZLI = setOf("com.evim.anaekran", "org.droidtv.playtv", "com.android.tv.settings", "org.droidtv.eum", "org.droidtv.sunrise",
            "org.droidtv.aurora", "io.mimi.tvapp", "org.droidtv.contentexplorer", "com.phorus.playfi.tv", "org.droidtv.channels")
        val ARKA_RENKLER = intArrayOf(0xFFE3E3E8.toInt(), 0xFFDCDDE3.toInt(), 0xFFE6E1DC.toInt(), 0xFFDDE3E0.toInt(), 0xFFE4DDE3.toInt())
    }

    private lateinit var o: Olcu
    private lateinit var ay: Ayarlar
    private lateinit var rk: Renkler
    private var vurgu = 0
    private var koyuIdi: Boolean? = null

    private lateinit var kok: FrameLayout
    private lateinit var icerik: LinearLayout
    private lateinit var saat: TextView
    private lateinit var tarih: TextView
    private lateinit var wifiYazi: TextView
    private lateinit var ambiYazi: TextView
    private lateinit var ambiCip: View
    private val ustIlkId = View.generateViewId()
    private lateinit var disCip: View
    private lateinit var disYazi: TextView
    private lateinit var disNokta: View
    private lateinit var havaSatiri: TextView
    private lateinit var izgara: LinearLayout
    private lateinit var altBilgi: LinearLayout
    private var panel: View? = null

    private val tumu = LinkedHashMap<String, Uyg>()
    private val sira = mutableListOf<String>()
    private val hucreler = mutableListOf<HalkaKap>()
    private var tasinan = -1
    private var kanallar = mutableListOf<Kanal>()
    private lateinit var kanalIzgara: LinearLayout
    private lateinit var kanalBaslik: View
    private var sonOdak = 0

    private val is_ = Executors.newSingleThreadExecutor()
    private val ana = Handler(Looper.getMainLooper())
    private val tik = object : Runnable {
        override fun run() {
            saatiGuncelle()
            // Hava kendi sınırıyla yenilenir (saatte bir); burada yalnız sırası gelince tetiklenir.
            Hava.yenile(ana) { havaGuncelle() }; DisHava.yenile(ana) { havaGuncelle() }
            ana.postDelayed(this, 15_000)
        }
    }

    // ---------- yaşam döngüsü ----------

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        o = Olcu(this); ay = Ayarlar(this); Dil.yukle(this); Konum.yukle(this)
        kanallar = Kanal.oku(this)
        kanalBilgileriniTamamla()
        ayarIntentiniIsle(intent)
        kur()
    }

    override fun onResume() {
        super.onResume()
        if (koyuIdi != ay.koyuMu()) kur()
        uygulamalariYukle()
        durumlariGuncelle()
        ana.post(tik)
    }

    override fun onPause() { super.onPause(); ana.removeCallbacks(tik) }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        ayarIntentiniIsle(i)
        panelKapat(); tasimaBitir()
        hucreler.firstOrNull()?.requestFocus()
    }

    /** Bilgisayardan (adb) bir kerelik ayar gönderimi: Ambilight eşleştirme bilgisi ve test bayrakları. Bkz. README. */
    private fun ayarIntentiniIsle(i: Intent?) {
        if (i?.action != "com.evim.anaekran.AYAR") return
        i.getStringExtra("ambiK")?.let { ay.ambiKullanici = it }
        i.getStringExtra("ambiS")?.let { ay.ambiSifre = it }
        if (i.hasExtra("ambiTest")) is_.execute {
            i.getStringExtra("ambiSec")?.let { k -> Ambi.MODLAR.firstOrNull { it.anahtar == k }?.let { Ambi.modSec(ay, it) }; Thread.sleep(1500) }
            i.getStringExtra("ambiYol")?.let { yol ->
                android.util.Log.i("AmbiTest", "POST $yol ${i.getStringExtra("ambiGovde")} -> ${Ambi.istek(ay, yol, i.getStringExtra("ambiGovde"))}")
                Thread.sleep(1500)
            }
            for (y in listOf("ambilight/power", "ambilight/currentconfiguration", "ambilight/mode", "ambilight/lounge", "ambilight/ambihue/status"))
                android.util.Log.i("AmbiTest", "$y -> ${Ambi.istek(ay, y, null)}")
        }
        i.getStringExtra("koruyucu")?.let { ay.koruyucu = it }   // test: saat · tablo · kapali (ekranı karart)
        if (i.hasExtra("sade")) ay.sadeKoruyucu = i.getBooleanExtra("sade", false)   // test: --ez sade true
        if (i.getStringExtra("sira") == "varsayilan") { ay.sira = null; if (::izgara.isInitialized) uygulamalariYeniden() }
        i.getStringExtra("panel")?.let { p -> ana.postDelayed({
            if (p == "saat") startActivity(Intent(this, SaatActivity::class.java)) else panelAc(p) }, 300) }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            panel != null -> panelKapat()
            tasinan >= 0 -> tasimaIptal()
        }
    }

    // ---------- yardımcılar ----------

    private fun yazi(t: String, px: Int, agirlik: Int = 400, renk: Int = rk.metin) = TextView(this).apply {
        text = t; boyut(o, px); setTextColor(renk); typeface = Typeface.create(Typeface.DEFAULT, agirlik, false)
        includeFontPadding = false; maxLines = 1
    }

    private fun ikon(res: Int, boyut: Int, renk: Int = rk.metin) = ImageView(this).apply {
        setImageResource(res); setColorFilter(renk); layoutParams = LinearLayout.LayoutParams(o.px(boyut), o.px(boyut))
    }

    private fun lp(w: Int, h: Int, sol: Int = 0, ust: Int = 0, agirlik: Float = 0f) =
        LinearLayout.LayoutParams(w, h, agirlik).apply { leftMargin = sol; topMargin = ust }

    private fun kap(yaricap: Int, zemin: Int): HalkaKap = HalkaKap(this, o, o.pxf(yaricap.toFloat())).apply {
        vurgu = this@HomeActivity.vurgu; dis = rk.metin
        background = yuvarlak(zemin, o.pxf(yaricap.toFloat()))
        isFocusable = true; isClickable = true
        elevation = if (rk.koyu) 0f else o.pxf(1f)
        setOnFocusChangeListener { v, f -> (v as HalkaKap).halka = f }
    }

    private fun hap(metin: String, ikonRes: Int?, nokta: Boolean = false, tikla: () -> Unit): HalkaKap {
        val k = kap(32, rk.kart)
        val sat = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(o.px(28), 0, o.px(28), 0) }
        if (ikonRes != null) sat.addView(ikon(ikonRes, 28))
        if (nokta) sat.addView(View(this).apply { background = yuvarlak(vurgu, o.pxf(12f), o.px(2), 0x40000000) },
            lp(o.px(24), o.px(24)))
        sat.addView(yazi(metin, 28, 500), lp(-2, -2, o.px(12)))
        k.addView(sat, FrameLayout.LayoutParams(-2, -1))
        k.setOnClickListener { tikla() }
        return k
    }

    /** Yalnız ikonlu yuvarlak düğme; ekran okuyucu için adı contentDescription'da. */
    private fun ikonDugme(res: Int, ad: String, tikla: () -> Unit): HalkaKap = kap(32, rk.kart).apply {
        contentDescription = ad
        addView(ImageView(context).apply { setImageResource(res); setColorFilter(rk.metin) },
            FrameLayout.LayoutParams(o.px(28), o.px(28), Gravity.CENTER))
        setOnClickListener { tikla() }
    }

    // ---------- arayüz ----------

    private fun kur() {
        rk = ay.renkler(); vurgu = ay.vurguRengi(); koyuIdi = rk.koyu
        window.decorView.setBackgroundColor(rk.zemin)
        window.statusBarColor = rk.zemin

        kok = FrameLayout(this).apply { setBackgroundColor(rk.zemin); clipChildren = false }
        icerik = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false
            setPadding(o.px(96), o.px(56), o.px(96), o.px(56))
        }
        kok.addView(icerik, FrameLayout.LayoutParams(-1, -1))

        icerik.addView(ustBolum())
        icerik.addView(baslik(Dil.t("Uygulamalar", "Apps")), lp(-1, -2, 0, o.px(32)))
        izgara = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false }
        icerik.addView(izgara, lp(-1, -2, 0, o.px(16)))
        kanalBaslik = baslik(Dil.t("YouTube kanalları", "YouTube channels"))
        icerik.addView(kanalBaslik, lp(-1, -2, 0, o.px(40)))
        kanalIzgara = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false }
        icerik.addView(kanalIzgara, lp(-1, -2, 0, o.px(16)))
        // Alt bilgi (taşıma ipuçları) akışın dışında, ekranın altında: üstteki hava satırı yer kaplasa da sıkışmaz.
        altBilgi = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        kok.addView(altBilgi, FrameLayout.LayoutParams(-1, o.px(56), Gravity.BOTTOM).apply {
            leftMargin = o.px(96); rightMargin = o.px(96); bottomMargin = o.px(40) })

        setContentView(kok)
        izgarayiDoldur()
        altBilgiyiDoldur()
        saatiGuncelle()
        durumlariGuncelle()
    }

    private fun baslik(t: String) = yazi(t, 32, 600)

    private fun cip(ikonRes: Int?, renkNokta: Int?, metin: TextView): LinearLayout =
        LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(o.px(16), 0, o.px(16), 0)
            background = yuvarlak(rk.cip, o.pxf(20f))
            if (ikonRes != null) addView(ikon(ikonRes, 20))
            if (renkNokta != null) addView(View(context).apply { background = yuvarlak(renkNokta, o.pxf(6f)) }, lp(o.px(12), o.px(12)))
            addView(metin, lp(-2, -2, o.px(8)))
        }

    private fun ustBolum(): View {
        val satir = LinearLayout(this).apply { clipChildren = false }
        val sol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val zaman = LinearLayout(this).apply { gravity = Gravity.BOTTOM }
        saat = yazi("", 72, 600).apply { fontFeatureSettings = "tnum"; letterSpacing = -0.02f }
        tarih = yazi("", 28, 400, rk.ikincil).apply { ellipsize = android.text.TextUtils.TruncateAt.END }
        zaman.addView(saat)
        zaman.addView(tarih, lp(-2, -2, o.px(24)).apply { bottomMargin = o.px(6) })
        sol.addView(zaman)
        val cipler = LinearLayout(this)
        wifiYazi = yazi("Wi‑Fi", 28, 500)
        ambiYazi = yazi("Ambilight", 28, 500)
        cipler.addView(cip(R.drawable.ic_wifi, null, wifiYazi), lp(-2, o.px(44)))
        ambiCip = cip(null, vurgu, ambiYazi)
        cipler.addView(ambiCip, lp(-2, o.px(44), o.px(8)))
        // Dış hava kalitesi (ayarlardaki konum): yalnız bilgi.
        disYazi = yazi(Konum.ad ?: "", 28, 500)
        disNokta = View(this).apply { background = yuvarlak(rk.kesik, o.pxf(6f)) }
        disCip = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(o.px(16), 0, o.px(16), 0)
            background = yuvarlak(rk.cip, o.pxf(20f)); visibility = View.GONE
            addView(disNokta, lp(o.px(12), o.px(12))); addView(disYazi, lp(-2, -2, o.px(8))) }
        cipler.addView(disCip, lp(-2, o.px(44), o.px(8)))
        havaSatiri = yazi("", 28, 400, rk.kesik).apply { ellipsize = android.text.TextUtils.TruncateAt.END; visibility = View.GONE }
        satir.addView(sol, lp(0, -2, agirlik = 1f))

        // Üst sıradaki ilk düğme ustIlkId alır: ilk uygulamadan bir kez yukarı basınca buraya gelinir.
        // Ambilight yalnız Philips TV'de görünür.
        val ambiVar = philipsMi()
        if (ambiVar) satir.addView(hap("Ambilight", R.drawable.ic_ambi) { panelAc("ambi") }.apply { id = ustIlkId }, lp(-2, o.px(64)))
        satir.addView(kap(32, rk.kart).apply {
            if (!ambiVar) id = ustIlkId
            contentDescription = Dil.t("Görünüm", "Appearance")
            addView(View(context).apply { background = yuvarlak(vurgu, o.pxf(14f), o.px(2), 0x33000000) },
                FrameLayout.LayoutParams(o.px(28), o.px(28), Gravity.CENTER))
            setOnClickListener { panelAc("gorunum") }
        }, lp(o.px(64), o.px(64), if (ambiVar) o.px(16) else 0))
        satir.addView(hap("HDMI", R.drawable.ic_kablo) { panelAc("hdmi") }, lp(-2, o.px(64), o.px(16)))
        satir.addView(ikonDugme(R.drawable.ic_anahtar, Dil.t("Ayarlar", "Settings")) { panelAc("ayarlar") }, lp(o.px(64), o.px(64), o.px(16)))
        satir.addView(ikonDugme(R.drawable.ic_tasi, Dil.t("Düzenle", "Rearrange")) { tasimaBasla(sonOdak.coerceIn(0, (sira.size - 1).coerceAtLeast(0))) },
            lp(o.px(64), o.px(64), o.px(16)))
        satir.addView(ikonDugme(R.drawable.ic_ay, Dil.t("Ekran koruyucu", "Screensaver")) { startActivity(Intent(this, SaatActivity::class.java)) },
            lp(o.px(64), o.px(64), o.px(16)))
        // Durum yazıları tam genişlikte: uzun olduklarında sağdaki düğmelerin altına uzayabilsin, kesilmesin.
        return LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false
            addView(satir, lp(-1, -2)); addView(cipler, lp(-2, -2, 0, o.px(12))); addView(havaSatiri, lp(-1, -2, o.px(4), o.px(16))) }
    }

    private fun izgarayiDoldur() {
        hucreler.clear()
        val ogeler = sira.mapNotNull { tumu[it] }
        yerlestir(izgara, ogeler.mapIndexed { i, u -> uygHucresi(i, u) })
        if (::kanalIzgara.isInitialized) {
            yerlestir(kanalIzgara, kanallar.mapIndexed { i, k -> kanalHucresi(ogeler.size + i, k) })
            // Kanal yoksa başlık da gizlenir (kanal Ayarlar → Uygulama ve kanal ekle'den eklenir).
            kanalBaslik.visibility = if (kanallar.isEmpty()) View.GONE else View.VISIBLE
        }
    }

    /** Hücreleri 6 sütunluk satırlara dizer; son satır boşlukla tamamlanır ki kartlar eşit genişlikte kalsın. */
    private fun yerlestir(kap: LinearLayout, hucre: List<View>) {
        kap.removeAllViews()
        var satir: LinearLayout? = null
        hucre.forEachIndexed { i, h ->
            if (i % 6 == 0) {
                satir = LinearLayout(this).apply { clipChildren = false; clipToPadding = false }
                kap.addView(satir, lp(-1, -2, 0, if (i == 0) 0 else o.px(24)))
            }
            satir!!.addView(h, lp(0, -2, if (i % 6 == 0) 0 else o.px(24), agirlik = 1f))
        }
        val kalan = (6 - hucre.size % 6) % 6
        if (hucre.isNotEmpty()) repeat(kalan) { satir!!.addView(View(this), lp(0, 1, o.px(24), agirlik = 1f)) }
    }

    private fun odakDavranisi(k: HalkaKap, ad: TextView, i: Int) {
        k.setOnFocusChangeListener { v, f ->
            (v as HalkaKap).halka = f || tasinan == i
            val olcek = if (f) 1.06f else 1f
            v.animate().scaleX(olcek).scaleY(olcek).setDuration(150).start()
            v.translationZ = if (f) o.pxf(16f) else 0f
            ad.setTextColor(if (f) rk.metin else rk.ikincil)
            ad.typeface = Typeface.create(Typeface.DEFAULT, if (f) 600 else 400, false)
            if (f) sonOdak = i
        }
    }

    private fun kanalHucresi(i: Int, kn: Kanal): View {
        val sutun = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false }
        val k = kap(24, rk.kart).apply { elevation = 0f }
        val resim = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; koseKirp(o.pxf(48f)) }
        k.addView(resim, FrameLayout.LayoutParams(o.px(96), o.px(96), Gravity.CENTER))
        is_.execute { val b = Kanal.resim(this, kn); if (b != null) ana.post { resim.setImageBitmap(b) } }
        val ad = yazi(kn.gorunenAd(), 28, 400, rk.ikincil).apply { setPadding(o.px(4), 0, o.px(4), 0); gravity = Gravity.CENTER_VERTICAL }
        k.contentDescription = kn.gorunenAd()
        odakDavranisi(k, ad, i)
        k.setOnClickListener {
            if (tasinan >= 0) { tasimaBitir(); return@setOnClickListener }
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(kn.acilacak)).setPackage("com.google.android.youtube.tv")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) { }
        }
        hucreler.add(k)
        sutun.addView(k, lp(-1, o.px(140)))
        sutun.addView(ad, lp(-1, o.px(32), 0, o.px(12)))
        return sutun
    }

    private fun kanalBilgileriniTamamla() {
        val eksik = kanallar.filter { it.ad == null || it.kanalAdresi == null }
        if (eksik.isEmpty()) return
        is_.execute {
            eksik.forEach { Kanal.bilgiAl(it) }
            Kanal.yaz(this, kanallar)
            ana.post { if (tasinan < 0) izgarayiDoldur() }
        }
    }

    private fun uygHucresi(i: Int, u: Uyg): View {
        val sutun = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false }
        val k = kap(24, ARKA_RENKLER[i % ARKA_RENKLER.size])
        k.elevation = 0f
        if (i == 0) k.nextFocusUpId = ustIlkId
        val gorsel = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            koseKirp(o.pxf(24f))
        }
        val yedek = yazi(u.ad.take(1).uppercase(), 56, 700, 0x8C1D1D1F.toInt()).apply { gravity = Gravity.CENTER }
        k.addView(yedek, FrameLayout.LayoutParams(-1, -1))
        k.addView(gorsel, FrameLayout.LayoutParams(-1, -1))
        gorselAta(u, gorsel, yedek)
        val ad = yazi(u.ad, 28, 400, rk.ikincil).apply { setPadding(o.px(4), 0, o.px(4), 0); gravity = Gravity.CENTER_VERTICAL }
        k.contentDescription = u.ad
        odakDavranisi(k, ad, i)
        k.setOnClickListener { if (tasinan < 0) baslat(u) else tasimaBitir() }
        hucreler.add(k)
        sutun.addView(k, lp(-1, o.px(140)))
        sutun.addView(ad, lp(-1, o.px(32), 0, o.px(12)))
        return sutun
    }

    private fun tus(t: String): TextView = yazi(t, 24, 600).apply {
        gravity = Gravity.CENTER; setPadding(o.px(12), 0, o.px(12), 0); minWidth = o.px(56)
        background = yuvarlak(Color.TRANSPARENT, o.pxf(12f), o.px(2), rk.kesik)
    }

    private fun altBilgiyiDoldur() {
        altBilgi.removeAllViews()
        fun ipucu(t: String, aciklama: String, ilk: Boolean) {
            val s = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            s.addView(tus(t), lp(-2, o.px(40)))
            s.addView(yazi(aciklama, 28, 400, rk.ikincil), lp(-2, -2, o.px(12)))
            altBilgi.addView(s, lp(-2, -2, if (ilk) 0 else o.px(32)))
        }
        if (tasinan >= 0) {
            val n = sira.count { tumu.containsKey(it) }
            val adi = if (tasinan < n) tumu[sira.filter { tumu.containsKey(it) }[tasinan]]?.ad else kanallar.getOrNull(tasinan - n)?.gorunenAd()
            altBilgi.addView(yazi(Dil.t("Taşıma modu: ", "Moving: ") + (adi ?: ""), 28, 600))
            ipucu("◀ ▶ ▲ ▼", Dil.t("yerini değiştir", "move"), false)
            ipucu("OK", Dil.t("bitti", "done"), false)
            ipucu(Dil.t("Geri", "Back"), Dil.t("vazgeç", "cancel"), false)
        }
    }

    // ---------- veri ----------

    private fun uygulamalariYukle() {
        val pm = packageManager
        val bulunan = LinkedHashMap<String, Uyg>()
        val niyet = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        for (ri in pm.queryIntentActivities(niyet, 0)) {
            val p = ri.activityInfo.packageName
            if (p in GIZLI || bulunan.containsKey(p)) continue
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
                .setComponent(ComponentName(p, ri.activityInfo.name)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val eski = tumu[p]
            bulunan[p] = Uyg(p, ADLAR[p]?.let { a -> a.split("|").let { if (it.size > 1) Dil.t(it[1], it[0]) else a } } ?: ri.loadLabel(pm).toString(), i, eski?.banner, eski?.ikon)
        }
        val degisti = bulunan.keys != tumu.keys
        tumu.clear(); tumu.putAll(bulunan)
        val yeni = (ay.sira ?: ilkSira()).filter { tumu.containsKey(it) }
        if (yeni != sira || degisti) {
            sira.clear(); sira.addAll(yeni)
            izgarayiDoldur()
        }
    }

    /** Kayıtlı sıra yoksa: bilinen uygulamalar önde, yer kalırsa diğer yüklü uygulamalar ad sırasıyla. */
    private fun ilkSira(): List<String> {
        val bilinen = VARSAYILAN_SIRA.filter { tumu.containsKey(it) }
        val diger = tumu.values.filter { it.paket !in bilinen }.sortedBy { it.ad.lowercase(Dil.yerel()) }.map { it.paket }
        return (bilinen + diger).take(ILK_SAYI)
    }

    private fun philipsMi(): Boolean = try { packageManager.getPackageInfo("org.droidtv.playtv", 0); true } catch (e: Exception) { false }

    private fun gorselAta(u: Uyg, iv: ImageView, yedek: TextView) {
        if (u.banner != null) { iv.setImageDrawable(u.banner); yedek.visibility = View.GONE; (iv.parent as View).background = null; return }
        is_.execute {
            val pm = packageManager
            val d = try {
                pm.getActivityBanner(u.baslat) ?: pm.getApplicationBanner(u.paket)
            } catch (e: Exception) { null }
            u.banner = d
            ana.post { if (d != null) { iv.setImageDrawable(d); yedek.visibility = View.GONE; (iv.parent as View).background = null } }
        }
    }

    private fun baslat(u: Uyg) {
        try { startActivity(u.baslat) } catch (e: Exception) { }
    }

    private fun googleTv() {
        ay.googleTvZamani = System.currentTimeMillis()
        try {
            startActivity(Intent(Intent.ACTION_MAIN).setComponent(
                ComponentName("com.google.android.apps.tv.launcherx", "com.google.android.apps.tv.launcherx.home.HomeActivity")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { }
    }

    /** TV'nin HDMI girişleri (marka fark etmez): sistemin TV giriş listesinden. */
    private fun hdmiGirisleri(): List<android.media.tv.TvInputInfo> = try {
        getSystemService(TvInputManager::class.java)?.tvInputList
            ?.filter { it.type == android.media.tv.TvInputInfo.TYPE_HDMI && it.parentId == null } ?: emptyList()
    } catch (e: Exception) { emptyList() }

    private fun hdmiAc(id: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(id))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { }
    }

    // ---------- durum ----------

    private fun saatiGuncelle() {
        if (koyuIdi != null && koyuIdi != ay.koyuMu() && panel == null && tasinan < 0) { kur(); return }
        val tr = Dil.yerel()
        val simdi = Date()
        val s = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val selam = when (s) { in 5..11 -> Dil.t("Günaydın", "Good morning"); in 12..17 -> Dil.t("İyi günler", "Good afternoon"); else -> Dil.t("İyi akşamlar", "Good evening") }
        saat.text = saatYazisi(simdi, 0.5f)
        val gun = SimpleDateFormat(Dil.t("EEEE, d MMMM", "EEEE, MMMM d"), tr).format(simdi)
        tarih.text = "$selam · $gun"
        // Yer yetmezse (uzun gün/ay adı) selamı bırak, tarih kesilmesin.
        tarih.post { if ((tarih.layout?.getEllipsisCount(0) ?: 0) > 0) tarih.text = gun }
    }

    private fun durumlariGuncelle() {
        // İnternet
        val cm = getSystemService(ConnectivityManager::class.java)
        val nc = cm.getNetworkCapabilities(cm.activeNetwork)
        wifiYazi.text = when {
            nc == null -> Dil.t("İnternet yok", "No internet")
            nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Dil.t("Kablolu internet", "Wired internet")
            else -> {
                @Suppress("DEPRECATION")
                val rssi = getSystemService(WifiManager::class.java).connectionInfo.rssi
                when { rssi > -60 -> Dil.t("Wi‑Fi güçlü", "Wi‑Fi strong"); rssi > -70 -> Dil.t("Wi‑Fi orta", "Wi‑Fi fair"); else -> Dil.t("Wi‑Fi zayıf", "Wi‑Fi weak") }
            }
        }
        // Ambilight
        if (Ambi.hazir(ay)) is_.execute {
            val ad = Ambi.modAdi(ay)
            ana.post { ambiYazi.text = if (ad != null) "Ambilight · $ad" else "Ambilight"; ambiCip.visibility = View.VISIBLE }
        } else ambiCip.visibility = View.GONE
        // Hava: tahmin ve dış hava kalitesi (konum ayarlıysa)
        Hava.yenile(ana) { havaGuncelle() }; DisHava.yenile(ana) { havaGuncelle() }
        havaGuncelle()
    }

    private fun havaGuncelle() {
        if (!::havaSatiri.isInitialized) return
        Hava.tekSatir().let { havaSatiri.text = it ?: ""; havaSatiri.visibility = if (it == null) View.GONE else View.VISIBLE }
        val dis = DisHava.pm25
        if (dis != null && Konum.ad != null) {
            disNokta.background = yuvarlak(HavaKalitesi.renk(dis), o.pxf(6f))
            val p = HavaKalitesi.pencere(null, dis)
            val sb = android.text.SpannableStringBuilder("${Konum.ad} · $dis ${HavaKalitesi.ad(dis)}")
            if (p != null) { val i = sb.length; sb.append(" · $p")
                sb.setSpan(android.text.style.ForegroundColorSpan(rk.kesik), i, sb.length, 0) }
            disYazi.text = sb; disCip.visibility = View.VISIBLE
        } else disCip.visibility = View.GONE
    }

    // ---------- taşıma ----------

    private fun tasimaBasla(i: Int) {
        if (hucreler.isEmpty()) return
        panelKapat()
        tasinan = i
        hucreler.getOrNull(i)?.let { it.requestFocus(); it.halka = true }
        altBilgiyiDoldur()
    }

    private fun tasimaBitir() {
        if (tasinan < 0) return
        tasinan = -1
        ay.sira = sira.toList()
        Kanal.yaz(this, kanallar)
        altBilgiyiDoldur()
    }

    /** Geri tuşu: taşımayı kaydetmeden bırakır, sıra eski haline döner. */
    private fun tasimaIptal() {
        if (tasinan < 0) return
        val i = tasinan; tasinan = -1
        sira.clear(); sira.addAll((ay.sira ?: ilkSira()).filter { tumu.containsKey(it) })
        kanallar = Kanal.oku(this)
        izgarayiDoldur(); hucreler.getOrNull(i)?.requestFocus(); altBilgiyiDoldur()
    }

    /** Taşınan kart yalnız kendi bölümü (uygulamalar ya da kanallar) içinde yer değiştirir. */
    private fun tasi(yon: Int) {
        sira.retainAll { tumu.containsKey(it) }
        val n = sira.size
        val (liste, taban) = if (tasinan < n) Pair<MutableList<*>, Int>(sira, 0) else Pair<MutableList<*>, Int>(kanallar, n)
        val yerel = tasinan - taban
        val j = yerel + yon
        if (j < 0 || j >= liste.size) return
        java.util.Collections.swap(liste, yerel, j)
        tasinan = taban + j
        val jj = tasinan
        izgarayiDoldur()
        hucreler.getOrNull(jj)?.let { it.requestFocus(); it.halka = true }
        altBilgiyiDoldur()
    }

    /** OK 1,5 sn basılı tutulunca taşıma başlar (kısa uzun basışlar yanlışlıkla sırayı bozmasın). */
    private var uzunBasildi = false

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || e.keyCode == KeyEvent.KEYCODE_ENTER) {
            if (uzunBasildi) { if (e.action == KeyEvent.ACTION_UP) uzunBasildi = false; return true }
            if (panel == null && tasinan < 0 && e.action == KeyEvent.ACTION_DOWN && e.repeatCount > 0 && e.eventTime - e.downTime >= 1500) {
                val i = hucreler.indexOfFirst { it.hasFocus() }
                if (i >= 0) { uzunBasildi = true; tasimaBasla(i); return true }
            }
        }
        if (tasinan >= 0 && panel == null) {
            if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) {
                when (e.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> { tasi(-1); return true }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { tasi(1); return true }
                    KeyEvent.KEYCODE_DPAD_UP -> { tasi(-6); return true }
                    KeyEvent.KEYCODE_DPAD_DOWN -> { tasi(6); return true }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { tasimaBitir(); return true }
                }
            }
            if (e.keyCode in intArrayOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)) return true
        }
        return super.dispatchKeyEvent(e)
    }

    // ---------- panel ----------

    private var sunucu: KanalSunucu? = null

    private fun panelKapat() {
        sunucu?.durdur(); sunucu = null
        panel?.let { kok.removeView(it) }
        panel = null
        icerik.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        hucreler.getOrNull(sonOdak)?.requestFocus()
    }

    private var panelTur: String? = null
    private var panelGovde: LinearLayout? = null

    /** Açık paneldeki odaklı öğenin sırası; panel yeniden kurulunca odak aynı yere döner. */
    private fun odakSirasi(): Int {
        val g = panelGovde ?: return -1
        return odaklanabilirler(g).indexOfFirst { it.hasFocus() }
    }

    private fun odaklanabilirler(v: View, l: MutableList<View> = mutableListOf()): List<View> {
        if ((v.isFocusable && v !is ViewGroup) || (v is HalkaKap && v.isFocusable)) l.add(v)
        else if (v is ViewGroup) for (i in 0 until v.childCount) odaklanabilirler(v.getChildAt(i), l)
        return l
    }

    private var acilisOdak = -1

    private fun panelAc(tur: String, odak: Int = if (panel != null && panelTur == tur) odakSirasi() else -1) {
        panelKapat()
        acilisOdak = odak
        val katman = FrameLayout(this)
        katman.addView(View(this).apply { setBackgroundColor(0x5C000000); setOnClickListener { panelKapat() } },
            FrameLayout.LayoutParams(-1, -1))
        val kart = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false
            setPadding(o.px(48), o.px(48), o.px(48), o.px(48))
            background = yuvarlak(rk.panel, o.pxf(40f)); elevation = o.pxf(24f)
        }
        katman.addView(kart, FrameLayout.LayoutParams(o.px(680), -1, Gravity.END).apply {
            setMargins(o.px(24), o.px(24), o.px(24), o.px(24))
        })
        val ust = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; clipChildren = false }
        val baslikT = mapOf("ambi" to "Ambilight", "gorunum" to Dil.t("Görünüm", "Appearance"), "ekle" to Dil.t("Uygulamalar", "Apps"), "ayarlar" to Dil.t("Ayarlar", "Settings"), "kanal" to Dil.t("YouTube kanalı ekle", "Add a YouTube channel"), "konum" to Dil.t("Hava durumu konumu", "Weather location"), "hdmi" to "HDMI")[tur]!!
        ust.addView(yazi(baslikT, 44, 700), lp(0, -2, agirlik = 1f))
        val kapat = kap(28, rk.cip).apply { elevation = 0f
            addView(yazi(Dil.t("Kapat", "Close"), 28, 500).apply { gravity = Gravity.CENTER; setPadding(o.px(24), 0, o.px(24), 0) },
                FrameLayout.LayoutParams(-2, -1))
            setOnClickListener { panelKapat() } }
        ust.addView(kapat, lp(-2, o.px(56)))
        kart.addView(ust)

        val govde = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false }
        when (tur) {
            "ambi" -> ambiPaneli(govde)
            "gorunum" -> gorunumPaneli(govde)
            "ekle" -> eklePaneli(govde)
            "ayarlar" -> ayarlarPaneli(govde)
            "kanal" -> telefonPaneli(govde, "kanal")
            "konum" -> telefonPaneli(govde, "konum")
            "hdmi" -> hdmiPaneli(govde)
        }
        if (tur == "ekle") {
            val sv = ScrollView(this).apply { clipChildren = false; clipToPadding = false; isVerticalScrollBarEnabled = false
                setPadding(o.px(8), o.px(8), o.px(8), o.px(8)) }
            sv.addView(govde)
            // Kayan içerik başlığa binmesin ama odak halkaları da kesilmesin: kaydırma alanı, kendi sınırında kırpan
            // bir kabın içinde; halkalar ScrollView'in 8 px iç boşluğunda (clipToPadding=false) çizilir.
            sv.isVerticalFadingEdgeEnabled = true; sv.setFadingEdgeLength(o.px(48))
            val kirp = FrameLayout(this).apply { clipChildren = true; clipToPadding = true }
            kirp.addView(sv, FrameLayout.LayoutParams(-1, -1))
            kart.addView(kirp, lp(-1, 0, 0, o.px(16), 1f))
        } else kart.addView(govde, lp(-1, -2, 0, o.px(32)))

        icerik.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        kok.addView(katman, FrameLayout.LayoutParams(-1, -1))
        panel = katman; panelTur = tur; panelGovde = govde
        govde.post { govde.focusSearch(View.FOCUS_DOWN)
            (odaklanabilirler(govde).getOrNull(odak) ?: ilkOdak(govde))?.requestFocus() ?: kapat.requestFocus() }
    }

    private fun ilkOdak(v: View): View? {
        if (v.isFocusable && v !is ViewGroup) return v
        if (v is HalkaKap && v.isFocusable) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) ilkOdak(v.getChildAt(i))?.let { return it }
        return null
    }

    private fun satir(t: String, secili: Boolean, sag: String = if (secili) Dil.t("Seçili", "Selected") else "", tikla: () -> Unit): HalkaKap {
        val k = kap(20, if (secili) vurgu else Color.TRANSPARENT).apply { elevation = 0f }
        val renk = if (secili) VURGU_USTU_YAZI else rk.metin
        val s = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(o.px(24), 0, o.px(24), 0) }
        s.addView(yazi(t, 28, 500, renk), lp(0, -2, agirlik = 1f))
        if (sag.isNotEmpty()) s.addView(yazi(sag, 28, 600, renk))
        k.addView(s, FrameLayout.LayoutParams(-1, -1))
        k.setOnClickListener { tikla() }
        return k
    }

    private fun grup(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false
        setPadding(o.px(8), o.px(8), o.px(8), o.px(8)); background = yuvarlak(rk.cip, o.pxf(28f))
    }

    private fun aciklama(t: String) = yazi(t, 28, 400, rk.ikincil).apply { maxLines = 6; setLineSpacing(0f, 1.4f) }

    private fun ambiPaneli(g: LinearLayout) {
        if (!Ambi.hazir(ay)) {
            g.addView(aciklama(Dil.t("Modları buradan değiştirmek için TV bir kerelik eşleştirme kodu gösterecek. Kurulum bitince bu panel açılır.", "To change modes here, the TV will show a one-time pairing code. This panel opens once setup is done.")))
        } else {
            val liste = grup()
            g.addView(liste)
            liste.addView(aciklama(Dil.t("Yükleniyor…", "Loading…")).apply { setPadding(o.px(16), o.px(16), 0, o.px(16)) })
            is_.execute {
                val simdiki = Ambi.mod(ay)
                ana.post {
                    liste.removeAllViews()
                    if (simdiki == null) { liste.addView(aciklama(Dil.t("TV'ye ulaşılamadı.", "Couldn't reach the TV.")).apply { setPadding(o.px(16), o.px(16), 0, o.px(16)) }); return@post }
                    Ambi.MODLAR.forEachIndexed { i, m ->
                        val sat = satir(m.ad, m.anahtar == simdiki) {
                            is_.execute { Ambi.modSec(ay, m); ana.post { panelAc("ambi"); durumlariGuncelle() } }
                        }
                        liste.addView(sat, lp(-1, o.px(72), 0, if (i == 0) 0 else o.px(8)))
                        if (m.anahtar == simdiki) sat.requestFocus()
                    }
                    parlaklikSatiri(g, 1)
                }
            }
        }
        val tum = kap(20, Color.TRANSPARENT).apply {
            elevation = 0f
            background = yuvarlak(Color.TRANSPARENT, o.pxf(20f), o.px(2), rk.metin)
            addView(yazi(Dil.t("Tüm Ambilight ayarları", "All Ambilight settings"), 28, 600).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(-1, -1))
            setOnClickListener {
                try { startActivity(Intent("android.settings.AMBILIGHT_SETTINGS")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { }
            }
        }
        g.addView(tum, lp(-1, o.px(72), 0, o.px(32)))
    }

    /** Açık/kapalı anahtarı: açıkken vurgu renginde ray, düğme sağda; kapalıyken soluk ray, düğme solda. */
    private fun anahtar(acik: Boolean, etkin: Boolean = true): View = FrameLayout(this).apply {
        background = yuvarlak(if (acik) vurgu else 0x33F2F2F5, o.pxf(20f))
        alpha = if (etkin) 1f else 0.4f
        addView(View(context).apply { background = yuvarlak(if (acik) VURGU_USTU_YAZI else rk.metin, o.pxf(14f)) },
            FrameLayout.LayoutParams(o.px(28), o.px(28), Gravity.CENTER_VERTICAL or if (acik) Gravity.END else Gravity.START).apply {
                leftMargin = o.px(6); rightMargin = o.px(6) })
    }

    private fun anahtarSatiri(baslik: String, alt: String?, acik: Boolean, etkin: Boolean = true, tikla: () -> Unit): HalkaKap {
        val k = kap(20, Color.TRANSPARENT).apply { elevation = 0f; isEnabled = etkin }
        val s = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(o.px(24), o.px(20), o.px(24), o.px(20)) }
        val sol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sol.addView(yazi(baslik, 28, 600))
        if (alt != null) sol.addView(yazi(alt, 28, 400, rk.ikincil).apply { maxLines = 3; isSingleLine = false; setLineSpacing(0f, 1.2f) },
            lp(-1, -2, 0, o.px(4)))
        s.addView(sol, lp(0, -2, agirlik = 1f))
        s.addView(anahtar(acik, etkin), lp(o.px(72), o.px(40), o.px(24)))
        k.addView(s, FrameLayout.LayoutParams(-1, -2))
        k.setOnClickListener { if (etkin) tikla() }
        return k
    }

    private fun cizgiDugme(t: String, tikla: () -> Unit) = kap(20, Color.TRANSPARENT).apply {
        elevation = 0f
        background = yuvarlak(Color.TRANSPARENT, o.pxf(20f), o.px(2), rk.metin)
        addView(yazi(t, 28, 600).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(-1, -1))
        setOnClickListener { tikla() }
    }

    private fun parlaklikSatiri(g: LinearLayout, konum: Int) {
        val s = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; clipChildren = false }
        s.addView(yazi(Dil.t("Parlaklık", "Brightness"), 28, 500), lp(0, -2, agirlik = 1f))
        val deger = yazi("…", 28, 600).apply { gravity = Gravity.CENTER; fontFeatureSettings = "tnum" }
        fun dugme(t: String, aciklamaT: String, fark: Int) = kap(28, rk.cip).apply {
            elevation = 0f; contentDescription = aciklamaT
            addView(yazi(t, 32, 500).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(-1, -1))
            setOnClickListener {
                val v = ((deger.text.toString().toIntOrNull() ?: return@setOnClickListener) + fark).coerceIn(0, 10)
                deger.text = v.toString()
                is_.execute { Ambi.parlaklikAyarla(ay, v) }
            }
        }
        s.addView(dugme("−", Dil.t("Azalt", "Decrease"), -1), lp(o.px(56), o.px(56)))
        s.addView(deger, lp(o.px(64), -2, o.px(8)))
        s.addView(dugme("+", Dil.t("Artır", "Increase"), 1), lp(o.px(56), o.px(56), o.px(8)))
        g.addView(s, konum, lp(-1, -2, 0, o.px(32)))
        is_.execute { val v = Ambi.parlaklik(ay); ana.post { deger.text = v?.toString() ?: "–" } }
    }

    private fun segment(g: LinearLayout, secenekler: List<Pair<String, String>>, secili: String, sec: (String) -> Unit) {
        val kutu = LinearLayout(this).apply { clipChildren = false; clipToPadding = false
            setPadding(o.px(8), o.px(8), o.px(8), o.px(8)); background = yuvarlak(rk.cip, o.pxf(28f)) }
        secenekler.forEachIndexed { i, (k, ad) ->
            val on = k == secili
            val b = kap(20, if (on) rk.kart else Color.TRANSPARENT).apply {
                elevation = if (on && !rk.koyu) o.pxf(1f) else 0f
                addView(yazi(ad, 28, 600).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(-1, -1))
                setOnClickListener { sec(k) }
            }
            kutu.addView(b, lp(0, o.px(64), if (i == 0) 0 else o.px(8), agirlik = 1f))
        }
        g.addView(kutu)
    }

    private fun gorunumPaneli(g: LinearLayout) {
        g.addView(yazi(Dil.t("Vurgu rengi", "Accent colour"), 28, 600))
        var s: LinearLayout? = null
        VURGULAR.forEachIndexed { i, (k, ad, renk) ->
            if (i % 3 == 0) { s = LinearLayout(this).apply { clipChildren = false }; g.addView(s, lp(-1, o.px(112), 0, o.px(16))) }
            val on = k == ay.vurgu
            val b = kap(24, rk.kart).apply {
                val ic = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(o.px(20), o.px(16), o.px(20), o.px(16)) }
                val ustS = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
                ustS.addView(View(context).apply { background = yuvarlak(renk, o.pxf(20f), o.px(2), 0x26000000) }, lp(o.px(40), o.px(40)))
                ic.addView(ustS)
                ic.addView(View(context), lp(1, 0, agirlik = 1f))
                ic.addView(yazi(ad.split("|").let { Dil.t(it[1], it[0]) }, 28, 600))
                addView(ic, FrameLayout.LayoutParams(-1, -1))
                // Seçili kart: kendi renginin koyu tonunda kalıcı çerçeve ve hafif renkli zemin; odak gelince parlak halka.
                if (on) { background = yuvarlak(karistir(rk.kart, renk, 0.16f), o.pxf(24f), o.px(4), karistir(renk, 0xFF000000.toInt(), 0.45f)) }
                setOnClickListener { val i = odakSirasi(); ay.vurgu = k; kur(); panelAc("gorunum", i) }
            }
            s!!.addView(b, lp(0, -1, if (i % 3 == 0) 0 else o.px(16), agirlik = 1f))
        }

        g.addView(yazi(Dil.t("Ekran koruyucu", "Screensaver"), 28, 600), lp(-1, -2, 0, o.px(32)))
        val e = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false }
        segment(e, listOf("saat" to Dil.t("Saat", "Clock"), "tablo" to Dil.t("Tablolar", "Paintings"), "kapali" to Dil.t("Ekranı karart", "Black screen")), ay.koruyucu) { ay.koruyucu = it; panelAc("gorunum") }
        g.addView(e, lp(-1, -2, 0, o.px(16)))
        g.addView(anahtarSatiri(Dil.t("Sade ekran koruyucu", "Simple screensaver"),
            Dil.t("Yalnız saat, tarih, hava durumu ve tablonun adı", "Only time, date, weather and the painting's name"), ay.sadeKoruyucu) {
            val i = odakSirasi(); ay.sadeKoruyucu = !ay.sadeKoruyucu; panelAc("gorunum", i) }.apply { background = yuvarlak(rk.cip, o.pxf(20f)) },
            lp(-1, -2, 0, o.px(16)))
    }

    private fun eklePaneli(g: LinearLayout) {
        g.addView(satir(Dil.t("YouTube kanalı ekle", "Add a YouTube channel"), true, Dil.t("Telefondan", "From phone")) { panelAc("kanal") }, lp(-1, o.px(72)))
        g.addView(yazi(Dil.t("YouTube kanalları", "YouTube channels"), 28, 600), lp(-1, -2, 0, o.px(32)))
        kanallar.forEachIndexed { i, k ->
            g.addView(satir(k.gorunenAd(), false, Dil.t("Kaldır", "Remove")) {
                kanallar.remove(k); Kanal.resimDosyasi(this, k).delete(); Kanal.yaz(this, kanallar)
                izgarayiDoldur(); panelAc("ekle")
            }.apply { background = yuvarlak(rk.cip, o.pxf(20f)) }, lp(-1, o.px(72), 0, if (i == 0) o.px(16) else o.px(8)))
        }
        g.addView(yazi(Dil.t("Uygulamalar", "Apps"), 28, 600), lp(-1, -2, 0, o.px(32)))
        val liste = tumu.values.sortedWith(compareBy({ it.paket !in sira }, { it.ad.lowercase(Dil.yerel()) }))
        liste.forEachIndexed { i, u ->
            val ekli = u.paket in sira
            g.addView(satir(u.ad, false, if (ekli) Dil.t("Kaldır", "Remove") else Dil.t("Ekle", "Add")) {
                if (ekli) sira.remove(u.paket) else sira.add(u.paket)
                ay.sira = sira.toList(); izgarayiDoldur(); panelAc("ekle")
            }.apply { background = yuvarlak(rk.cip, o.pxf(20f)) }, lp(-1, o.px(72), 0, if (i == 0) o.px(16) else o.px(8)))
        }
        g.addView(satir(Dil.t("Play Store'da yeni uygulama bul", "Find new apps on Play Store"), false, "") {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Dil.t("radyo", "radio") + "&c=apps")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (e: Exception) { }
        }.apply { background = yuvarlak(Color.TRANSPARENT, o.pxf(20f), o.px(2), rk.metin) }, lp(-1, o.px(72), 0, o.px(24)))
    }

    private fun yerelIp(): String? {
        val cm = getSystemService(ConnectivityManager::class.java)
        return cm.getLinkProperties(cm.activeNetwork)?.linkAddresses
            ?.map { it.address }?.firstOrNull { it is java.net.Inet4Address }?.hostAddress
    }

    /** Telefondan giriş: kanal linki ya da hava durumu için şehir. TV'de yazı yazmak zor, telefon QR ile bağlanır. */
    private fun telefonPaneli(g: LinearLayout, tur: String) {
        val ip = yerelIp()
        val s = KanalSunucu(tur) { metin -> if (tur == "konum") konumEkle(metin) else kanalEkle(metin) }
        if (ip == null || !s.baslat()) { g.addView(aciklama(Dil.t("TV internete bağlı değil gibi görünüyor.", "The TV doesn't seem to be online."))); return }
        sunucu = s
        val adres = "http://$ip:${s.port}/?k=${s.anahtar}"
        val qrKutu = FrameLayout(this).apply { background = yuvarlak(0xFFFFFFFF.toInt(), o.pxf(24f)); setPadding(o.px(16), o.px(16), o.px(16), o.px(16)) }
        qrKutu.addView(ImageView(this).apply {
            setImageBitmap(KanalSunucu.qr(adres, 512)); contentDescription = Dil.t("Telefonla okutulacak QR kod", "QR code to scan with your phone")
        }, FrameLayout.LayoutParams(o.px(320), o.px(320)))
        g.addView(qrKutu, lp(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL })
        g.addView(aciklama(if (tur == "konum")
            Dil.t("1. Telefonun kamerasıyla QR kodu okut.\n2. Açılan sayfaya şehrini yaz.\n3. Hava durumu ana ekranda görünür.", "1. Scan the QR code with your phone camera.\n2. Type your city on the page that opens.\n3. The weather appears on the home screen.")
            else Dil.t("1. Telefonun kamerasıyla QR kodu okut.\n2. Açılan sayfaya kanalın linkini yapıştır.\n3. Kanal burada ve ana ekranda görünür.", "1. Scan the QR code with your phone camera.\n2. Paste the channel link on the page that opens.\n3. The channel appears here and on the home screen.")),
            lp(-1, -2, 0, o.px(32)))
        kanalDurum = aciklama(Dil.t("Telefon aynı Wi‑Fi'da olmalı.", "Your phone must be on the same Wi‑Fi.")).apply { setTextColor(rk.metin) }
        g.addView(kanalDurum, lp(-1, -2, 0, o.px(24)))
    }

    private var kanalDurum: TextView? = null

    /** Telefondan gelen link: sunucunun iş parçacığında çalışır, sonucu ekrana taşır. */
    private fun kanalEkle(link: String): String? {
        val k = Kanal(link)
        if (!Kanal.bilgiAl(k)) return null
        if (kanallar.any { it.acilacak == k.acilacak }) {
            ana.post { kanalDurum?.text = Dil.t("${k.gorunenAd()} zaten ekli.", "${k.gorunenAd()} is already added.") }
            return k.gorunenAd()
        }
        Kanal.resim(this, k)
        ana.post {
            kanallar.add(k); Kanal.yaz(this, kanallar); izgarayiDoldur()
            kanalDurum?.text = Dil.t("Eklendi: ", "Added: ") + k.gorunenAd()
        }
        return k.gorunenAd()
    }

    /** Telefondan gelen şehir adı: konumu bulur, saklar, havayı yeniler. Sunucunun iş parçacığında çalışır. */
    private fun konumEkle(sehir: String): String? {
        val k = Konum.ara(sehir) ?: return null
        Konum.kaydet(this, k)
        ana.post {
            disYazi.text = Konum.ad ?: ""
            Hava.zorla(); DisHava.zorla()
            Hava.yenile(ana) { havaGuncelle() }; DisHava.yenile(ana) { havaGuncelle() }
            kanalDurum?.text = Dil.t("Konum: ", "Location: ") + k.ad
        }
        return k.ad
    }

    private fun hdmiPaneli(g: LinearLayout) {
        val girisler = hdmiGirisleri()
        if (girisler.isEmpty()) { g.addView(aciklama(Dil.t("Bu TV'de HDMI girişi bulunamadı.", "No HDMI inputs found on this TV."))); return }
        val liste = grup(); g.addView(liste)
        girisler.forEachIndexed { i, t ->
            val ad = t.loadLabel(this)?.toString()?.takeIf { it.isNotBlank() } ?: "HDMI ${i + 1}"
            liste.addView(satir(ad, false, "") { panelKapat(); hdmiAc(t.id) }, lp(-1, o.px(72), 0, if (i == 0) 0 else o.px(8)))
        }
    }

    private fun ayarlarPaneli(g: LinearLayout) {
        val liste = grup(); g.addView(liste)
        liste.addView(satir(Dil.t("TV ayarları", "TV settings"), false, Dil.t("Wi‑Fi, görüntü, ses", "Wi‑Fi, picture, sound")) {
            try { startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { }
        }, lp(-1, o.px(72)))
        liste.addView(satir(Dil.t("Uygulama ve kanal ekle ya da çıkar", "Add or remove apps and channels"), false, "") { panelAc("ekle") }, lp(-1, o.px(72), 0, o.px(8)))
        liste.addView(satir("Google TV", false, Dil.t("Eski ana ekran", "Old home screen")) { googleTv() }, lp(-1, o.px(72), 0, o.px(8)))
        liste.addView(satir(Dil.t("Hava durumu konumu", "Weather location"), false, Konum.ad ?: Dil.t("Ayarlanmadı", "Not set")) { panelAc("konum") },
            lp(-1, o.px(72), 0, o.px(8)))
        // Canlı TV yalnız Philips'te bilinen paketle; başka markada satır hiç görünmez.
        packageManager.getLeanbackLaunchIntentForPackage("org.droidtv.playtv")?.let { canli ->
            liste.addView(satir(Dil.t("TV izleme", "Live TV"), false, "") {
                try { startActivity(canli.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { }
            }, lp(-1, o.px(72), 0, o.px(8)))
        }
        g.addView(yazi(Dil.t("Dil", "Language"), 28, 600), lp(-1, -2, 0, o.px(32)))
        val d = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false }
        segment(d, listOf("en" to "English", "tr" to "Türkçe"), ay.dil) {
            ay.dil = it; Dil.yukle(this); uygulamalariYeniden(); kur(); dilOdak = true; panelAc("ayarlar")
        }
        g.addView(d, lp(-1, -2, 0, o.px(16)))
        // Dil değişince odak dil seçiminde kalsın
        if (dilOdak) { dilOdak = false
            val kutu = d.getChildAt(0) as LinearLayout
            g.postDelayed({ kutu.getChildAt(if (ay.dil == "en") 0 else 1).requestFocus() }, 80) }
    }

    private var dilOdak = false

    /** Dil değişince uygulama adlarını yeniden okur. */
    private fun uygulamalariYeniden() { tumu.clear(); uygulamalariYukle() }
}
