package com.evim.anaekran

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.random.Random


/** Saat ekranı: koyu zeminde büyük saat; iz kalmasın diye birkaç dakikada bir hafifçe kayar.
 *  Altında hava durumu, sakin bir tahmin (önümüzdeki saatler, yarın) ve dış hava kalitesi (konum ayarlıysa).
 *  "Ekranı karart" modunda saat yok: yalnız bu bilgiler soluk gri yazıyla. */
class SaatGorunumu(private val ctx: Context) {
    private val h = Handler(Looper.getMainLooper())
    private val is_ = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var sayac = 0
    private var saat: TextView? = null
    private var tarih: TextView? = null
    private lateinit var hava: TextView
    private lateinit var tahmin: TextView
    private lateinit var kalite: TextView
    private lateinit var kutu: LinearLayout
    private var tablo: TabloKatmani? = null
    private var karart = false
    private var sade = false
    private val o = Olcu(ctx)

    private val tik = object : Runnable {
        override fun run() {
            val tr = Dil.yerel(); val d = Date()
            saat?.text = saatYazisi(d, 0.3f)
            tarih?.text = SimpleDateFormat(Dil.t("EEEE, d MMMM", "EEEE, MMMM d"), tr).format(d)
            havaGoster(); Hava.yenile(h) { havaGoster() }; if (!sade) DisHava.yenile(h) { havaGoster() }
            if (++sayac % 3 == 0) kutu.animate().translationX(o.pxf(Random.nextInt(if (tablo != null) 0 else -60, 61).toFloat()))
                .translationY(o.pxf(Random.nextInt(-40, if (tablo != null) 1 else 41).toFloat())).setDuration(1200).start()
            // Bir sonraki dakika başına göre kur: saat hiç geride kalmaz.
            h.postDelayed(this, 60_000 - System.currentTimeMillis() % 60_000 + 50)
        }
    }

    private fun goster(t: TextView, y: CharSequence?) { t.text = y ?: ""; t.visibility = if (y.isNullOrEmpty()) View.GONE else View.VISIBLE }

    private fun havaGoster() {
        goster(hava, if (karart) Hava.derece?.let { "$it° ${Hava.durum(Hava.kod).lowercase(Dil.yerel())}" + (Konum.ad?.let { " · " + it.lowercase(Dil.yerel()) } ?: "") } else Hava.yazi())
        val s = Hava.saatlik()?.let { Dil.t("önümüzdeki saatler: ", "next hours: ") + it }
        if (sade) { goster(tahmin, null); goster(kalite, null); return }
        goster(tahmin, listOfNotNull(s, Hava.yarinYazi()?.replaceFirst(" ", ": ")).joinToString("\n").ifEmpty { null })
        goster(kalite, kaliteYazisi())
    }

    /** "● lisbon 42 poor"; karart modunda noktasız. */
    private fun kaliteYazisi(): CharSequence? {
        val dis = DisHava.pm25
        val kucuk = { x: String -> x.lowercase(Dil.yerel()) }
        if (karart) return dis?.let { Dil.t("dış hava $it ${kucuk(HavaKalitesi.ad(it))}", "outside air $it ${kucuk(HavaKalitesi.ad(it))}") }
        val sb = android.text.SpannableStringBuilder()
        fun ekle(ad: String, pm: Int) {
            if (sb.isNotEmpty()) sb.append("      ")
            val i = sb.length; sb.append("●  ")
            sb.setSpan(android.text.style.ForegroundColorSpan(HavaKalitesi.renk(pm)), i, i + 1, 0)
            sb.append(if (tablo != null) "$ad $pm" else "$ad $pm ${kucuk(HavaKalitesi.ad(pm))}")
        }
        dis?.let { ekle(kucuk(Konum.ad ?: Dil.t("dışarı", "outside")), it) }
        return sb.takeIf { it.isNotEmpty() }
    }

    /** Görünümü kurar; "Ekranı karart" seçiliyse siyah zemin ve false döner (ekran kısık kalır). */
    fun kur(): Pair<View, Boolean> {
        val ay = Ayarlar(ctx)
        Dil.yukle(ctx); Konum.yukle(ctx)
        val kok = FrameLayout(ctx).apply { setBackgroundColor(0xFF0E0E10.toInt()) }
        karart = ay.koruyucu == "kapali"
        sade = ay.sadeKoruyucu
        // Sade + karart: eskisi gibi yalnız siyah ekran.
        if (sade && karart) { kok.setBackgroundColor(0xFF000000.toInt()); return kok to false }
        // Tablolar: resim tam ekran, saat sol altta küçülür, tablo bilgisi sağ altta.
        val tabloVar = ay.koruyucu == "tablo"
        if (tabloVar || karart) kok.setBackgroundColor(0xFF000000.toInt())
        if (tabloVar) tablo = TabloKatmani(ctx, o, sade).also { it.kur(kok) }
        val (saatB, yaziB, kucukB) = when { tabloVar -> Triple(160, 36, 28); else -> Triple(280, 44, 32) }
        kutu = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val gri = if (karart) 0xFF6E6E73.toInt() else if (tabloVar) 0xFFD1D1D6.toInt() else 0xFF8E8E93.toInt()
        if (!karart) {
            saat = TextView(ctx).apply { boyut(o, saatB); setTextColor(0xFFF2F2F5.toInt()); includeFontPadding = false
                typeface = Typeface.create(Typeface.DEFAULT, 500, false); fontFeatureSettings = "tnum"; letterSpacing = -0.03f }
            tarih = TextView(ctx).apply { boyut(o, yaziB); setTextColor(ay.vurguRengi()) }
            kutu.addView(saat, LinearLayout.LayoutParams(-2, -2))
            kutu.addView(tarih, LinearLayout.LayoutParams(-2, -2).apply { topMargin = o.px(24) })
        }
        hava = TextView(ctx).apply { boyut(o, if (karart) kucukB else yaziB); setTextColor(if (karart) gri else 0xFFC7C7CC.toInt()); visibility = View.GONE }
        tahmin = TextView(ctx).apply { boyut(o, kucukB); setTextColor(gri); setLineSpacing(o.pxf(if (tabloVar) 10f else 12f), 1f); visibility = View.GONE }
        kalite = TextView(ctx).apply { boyut(o, kucukB); setTextColor(gri); visibility = View.GONE }
        kutu.addView(hava, LinearLayout.LayoutParams(-2, -2).apply { topMargin = o.px(if (tabloVar) 8 else 12) })
        kutu.addView(tahmin, LinearLayout.LayoutParams(-2, -2).apply { topMargin = o.px(if (karart) 14 else if (tabloVar) 12 else 20) })
        kutu.addView(kalite, LinearLayout.LayoutParams(-2, -2).apply { topMargin = o.px(if (karart) 14 else if (tabloVar) 14 else 24) })
        if (tabloVar) listOfNotNull(saat, tarih, hava, tahmin, kalite).forEach { it.setShadowLayer(o.pxf(16f), 0f, o.pxf(2f), 0x99000000.toInt()) }
        kok.addView(kutu, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply {
            leftMargin = o.px(if (tabloVar) 96 else 160); bottomMargin = o.px(if (tabloVar) 88 else if (karart) 120 else 96) })
        h.post(tik)
        return kok to !karart
    }

    fun durdur() { h.removeCallbacks(tik); tablo?.durdur(); is_.shutdownNow() }
}

/** Sistemin ekran koruyucusu (TV bir süre boşta kalınca). */
class SaatDream : DreamService() {
    private var g: SaatGorunumu? = null
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false; isFullscreen = true
        val (v, saatVar) = SaatGorunumu(this).also { g = it }.kur()
        setContentView(v)
        if (!saatVar) isScreenBright = false
    }
    override fun onDetachedFromWindow() { g?.durdur(); super.onDetachedFromWindow() }
}

/** Ana ekrandaki düğmeyle hemen açılan ekran koruyucu; herhangi bir tuş kapatır. */
class SaatActivity : Activity() {
    private var g: SaatGorunumu? = null
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val (v, saatVar) = SaatGorunumu(this).also { g = it }.kur()
        setContentView(v)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (!saatVar) window.attributes = window.attributes.apply { screenBrightness = 0f }
    }
    override fun dispatchKeyEvent(e: KeyEvent): Boolean { if (e.action == KeyEvent.ACTION_UP) finish(); return true }
    override fun onDestroy() { g?.durdur(); super.onDestroy() }
}
