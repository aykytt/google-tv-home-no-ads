package com.evim.anaekran

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import kotlin.random.Random

/**
 * Empresyonist tablolar (Wikimedia Commons, telifsiz). Liste APK içinde (assets/tablolar.tsv, araclar/tablolar.py üretir).
 * Sıra bir kez karıştırılır ve kaydedilir: liste bitene kadar hiçbir tablo tekrar etmez, bitince yeniden karışır.
 * Diskte en fazla [SAKLA] resim tutulur (internet kesilirse bunlar döner); bellekte aynı anda en çok üç resim olur.
 */
object Tablolar {
    data class T(val dosya: String, val ad: String, val ressam: String, val yil: String,
                 val muze: String = "", val boyut: String = "", val hikaye: String = "")
    private const val SAKLA = 10
    @Volatile private var liste: List<T>? = null

    private fun liste(ctx: Context): List<T> = liste ?: ctx.assets.open("tablolar.tsv").bufferedReader().readLines()
        .mapNotNull { s -> s.split("\t").takeIf { it.size >= 4 }?.let { T(it[0], it[1], it[2], it[3],
            it.getOrElse(4) { "" }, it.getOrElse(5) { "" }, it.getOrElse(6) { "" }) } }
        .also { liste = it }

    /** Sıradaki tablo; sıra ve konum ayarlarda kalır, TV kapanıp açılsa da kaldığı yerden sürer. */
    @Synchronized fun sonraki(ctx: Context): T? {
        val l = liste(ctx); if (l.isEmpty()) return null
        val sp = ctx.getSharedPreferences("ayar", Context.MODE_PRIVATE)
        var tohum = sp.getLong("tablo_tohum", 0L); var konum = sp.getInt("tablo_konum", 0)
        if (tohum == 0L || konum >= l.size) { tohum = Random.nextLong(1, Long.MAX_VALUE); konum = 0 }
        val sira = l.indices.shuffled(Random(tohum))
        sp.edit().putLong("tablo_tohum", tohum).putInt("tablo_konum", konum + 1).apply()
        return l[sira[konum]]
    }

    private fun klasor(ctx: Context) = File(ctx.cacheDir, "tablo").apply { mkdirs() }
    private fun dosyaAdi(t: T) = Integer.toHexString(t.dosya.hashCode()) + ".jpg"

    /** Resmi indirir (ya da diskteki kopyayı verir). Başarısızsa null. */
    fun indir(ctx: Context, t: T): File? {
        val f = File(klasor(ctx), dosyaAdi(t))
        if (f.length() > 0) return f.also { it.setLastModified(System.currentTimeMillis()) }
        return try {
            val ad = URLEncoder.encode(t.dosya.replace(' ', '_'), "UTF-8").replace("+", "%20")
            val c = URL("https://commons.wikimedia.org/wiki/Special:FilePath/$ad?width=1920").openConnection() as HttpURLConnection
            c.setRequestProperty("User-Agent", "TvAnaEkran/1.0 (Android TV screensaver)")
            c.connectTimeout = 10_000; c.readTimeout = 20_000; c.instanceFollowRedirects = true
            if (c.responseCode != 200) { c.disconnect(); return null }
            val gecici = File(f.path + ".part")
            c.inputStream.use { i -> gecici.outputStream().use { i.copyTo(it) } }; c.disconnect()
            gecici.renameTo(f)
            klasor(ctx).listFiles()?.filter { it.name.endsWith(".jpg") }?.sortedByDescending { it.lastModified() }
                ?.drop(SAKLA)?.forEach { it.delete() }
            f
        } catch (_: Exception) { null }
    }

    /** İnternet yokken: diskte duran resimlerden biri (şu ankinden farklı). */
    fun diskten(ctx: Context, haric: String?): Pair<T, File>? {
        val l = liste(ctx)
        val dosyalar = klasor(ctx).listFiles()?.filter { it.name.endsWith(".jpg") && it.name != haric }.orEmpty()
        val f = dosyalar.randomOrNull() ?: return null
        val t = l.firstOrNull { dosyaAdi(it) == f.name } ?: return null
        return t to f
    }

    /** Ekran boyutuna yakın küçültülmüş, 16 bit renkli çözer (bellek yarıya iner). */
    fun coz(f: File, en: Int, boy: Int): Bitmap? = try {
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, b)
        var s = 1
        while (b.outWidth / (s * 2) >= en || b.outHeight / (s * 2) >= boy) s *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s; inPreferredConfig = Bitmap.Config.RGB_565 })
    } catch (_: Throwable) { null }
}

/** Tablo katmanı: iki resim arasında yumuşak geçiş, 30 saniyede bir yeni tablo, sağ altta tablo bilgisi. */
class TabloKatmani(private val ctx: Context, private val o: Olcu, private val sade: Boolean = false) {
    private val h = Handler(Looper.getMainLooper())
    private val is_ = Executors.newSingleThreadExecutor()
    private val a = resim(); private val b = resim()
    private var onde = a
    private lateinit var ad: TextView
    private lateinit var alt: TextView
    private lateinit var yer: TextView
    private lateinit var hikaye: TextView
    private lateinit var bilgi: LinearLayout
    private var hazir: Triple<Tablolar.T, Bitmap, String>? = null
    private var gosterilen: String? = null
    private var hazirlaniyor = false
    private var bekliyor = false
    @Volatile private var bitti = false

    private fun resim() = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER; alpha = 0f }

    fun kur(kok: FrameLayout) {
        kok.addView(a, FrameLayout.LayoutParams(-1, -1)); kok.addView(b, FrameLayout.LayoutParams(-1, -1))
        // Alttan karartma: saat ve tablo bilgisi her resimde okunur kalsın.
        kok.addView(View(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xD9000000.toInt(), 0x66000000, 0x00000000))
        }, FrameLayout.LayoutParams(-1, o.px(520), Gravity.BOTTOM))
        bilgi = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END; alpha = 0f }
        ad = TextView(ctx).apply { boyut(o, 36); setTextColor(0xFFF2F2F5.toInt()); gravity = Gravity.END
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, 600, false)
            maxLines = 2; ellipsize = TextUtils.TruncateAt.END; golge(this) }
        alt = TextView(ctx).apply { boyut(o, 28); setTextColor(0xFFC7C7CC.toInt()); gravity = Gravity.END; maxLines = 1
            ellipsize = TextUtils.TruncateAt.END; golge(this) }
        bilgi.addView(ad, LinearLayout.LayoutParams(-2, -2))
        bilgi.addView(alt, LinearLayout.LayoutParams(-2, -2).apply { topMargin = o.px(8) })
        // Müze ve boyut: tablo adının altında, sakin gri.
        yer = TextView(ctx).apply { boyut(o, 28); setTextColor(0xFFAEAEB2.toInt()); gravity = Gravity.END; maxLines = 1
            ellipsize = TextUtils.TruncateAt.END; golge(this) }
        bilgi.addView(yer, LinearLayout.LayoutParams(-2, -2).apply { topMargin = o.px(4) })
        // Kısa hikâye (yalnız İngilizce; Türkçe seçiliyken gösterilmez). Tablo açıldıktan birkaç saniye sonra belirir.
        hikaye = TextView(ctx).apply { boyut(o, 28); setTextColor(0xFFC7C7CC.toInt()); gravity = Gravity.END; maxLines = 4
            ellipsize = TextUtils.TruncateAt.END; setLineSpacing(o.pxf(8f), 1f); alpha = 0f; golge(this) }
        bilgi.addView(hikaye, LinearLayout.LayoutParams(-2, -2).apply { topMargin = o.px(16) })
        kok.addView(bilgi, FrameLayout.LayoutParams(o.px(760), -2, Gravity.BOTTOM or Gravity.END).apply {
            rightMargin = o.px(96); bottomMargin = o.px(88) })
        hazirla()
        h.postDelayed(degistir, 30_000)
    }

    private fun golge(t: TextView) = t.setShadowLayer(o.pxf(12f), 0f, o.pxf(2f), 0x99000000.toInt())

    /** Arka planda bir sonraki tabloyu indirip çözer. */
    private fun hazirla() {
        if (hazirlaniyor || hazir != null || bitti) return
        hazirlaniyor = true
        val en = ctx.resources.displayMetrics.widthPixels; val boy = ctx.resources.displayMetrics.heightPixels
        is_.execute {
            var sonuc: Triple<Tablolar.T, Bitmap, String>? = null
            for (deneme in 0 until 3) {
                val t = Tablolar.sonraki(ctx) ?: break
                val f = Tablolar.indir(ctx, t) ?: continue
                val bmp = Tablolar.coz(f, en, boy) ?: continue
                sonuc = Triple(t, bmp, f.name); break
            }
            if (sonuc == null) Tablolar.diskten(ctx, gosterilen)?.let { (t, f) ->
                Tablolar.coz(f, en, boy)?.let { sonuc = Triple(t, it, f.name) } }
            h.post {
                hazirlaniyor = false
                if (bitti) return@post
                hazir = sonuc
                if (gosterilen == null || bekliyor) goster()
                else if (sonuc == null) h.postDelayed({ hazirla() }, 60_000)
            }
        }
    }

    private val degistir = object : Runnable {
        override fun run() {
            if (hazir != null) goster() else { bekliyor = true; hazirla() }
            h.postDelayed(this, 30_000)
        }
    }

    private fun goster() {
        val (t, bmp, adi) = hazir ?: return
        hazir = null; bekliyor = false; gosterilen = adi
        val arka = if (onde === a) b else a
        arka.setImageBitmap(bmp)
        arka.animate().alpha(1f).setDuration(1500).start()
        val eski = onde
        eski.animate().alpha(0f).setDuration(1500).withEndAction { if (eski !== onde) eski.setImageDrawable(null) }.start()
        onde = arka
        bilgi.animate().alpha(0f).setDuration(400).withEndAction {
            ad.text = t.ad
            alt.text = listOf(t.ressam, t.yil).filter { it.isNotBlank() }.joinToString("  ·  ")
            yer.text = listOf(t.muze, t.boyut).filter { it.isNotBlank() }.joinToString("  ·  ")
            yer.visibility = if (yer.text.isEmpty() || sade) View.GONE else View.VISIBLE
            val hk = if (Dil.en && !sade) t.hikaye else ""
            hikaye.animate().cancel(); hikaye.alpha = 0f; hikaye.text = hk
            hikaye.visibility = if (hk.isEmpty()) View.GONE else View.VISIBLE
            bilgi.animate().alpha(1f).setDuration(800).start()
            if (hk.isNotEmpty()) hikaye.animate().alpha(1f).setStartDelay(4000).setDuration(1200).start()
        }.start()
        hazirla()
    }

    fun durdur() {
        bitti = true; h.removeCallbacksAndMessages(null); is_.shutdownNow()
        a.setImageDrawable(null); b.setImageDrawable(null)
    }
}
