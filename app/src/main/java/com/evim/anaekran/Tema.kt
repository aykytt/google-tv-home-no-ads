package com.evim.anaekran

import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.roundToInt

/** Tasarım 1920×1080 üzerine çizildi; her ölçü bu katsayıyla gerçek piksele çevrilir. */
class Olcu(ctx: Context) {
    private val k = ctx.resources.displayMetrics.widthPixels / 1920f
    fun px(v: Int): Int = (v * k).roundToInt()
    fun pxf(v: Float): Float = v * k
}

data class Renkler(
    val zemin: Int, val kart: Int, val metin: Int, val ikincil: Int,
    val cip: Int, val panel: Int, val kesik: Int, val koyu: Boolean
)

val ACIK = Renkler(0xFFF2F2F5.toInt(), 0xFFFFFFFF.toInt(), 0xFF1D1D1F.toInt(), 0xFF48484C.toInt(),
    0x0F1D1D1F, 0xFFFFFFFF.toInt(), 0xFF6E6E73.toInt(), false)
val KOYU = Renkler(0xFF121214.toInt(), 0xFF232326.toInt(), 0xFFF2F2F5.toInt(), 0xFFC7C7CC.toInt(),
    0x1AF2F2F5, 0xFF1C1C1F.toInt(), 0xFF8E8E93.toInt(), true)

/** Vurgu renkleri: hepsi pembeyle aynı doygunluk ve açıklıkta (HSL %91 / %64; lavanta kontrast için %72).
 *  Hepsi koyu yazıyla en az 5:1, koyu zeminde 3:1 üstünde. */
val VURGULAR = listOf(
    Triple("pembe", "Pink|Pembe", 0xFFF74F9E.toInt()),
    Triple("sari", "Yellow|Sarı", 0xFFF7CD50.toInt()),
    Triple("gok", "Sky blue|Gök mavisi", 0xFF50BFF7.toInt()),
    Triple("nane", "Mint|Nane", 0xFF50F7B1.toInt()),
    Triple("mercan", "Coral|Mercan", 0xFFF78250.toInt()),
    Triple("lavanta", "Lavender|Lavanta", 0xFFB377F9.toInt())
)
/** İki rengi [t] oranında karıştırır (0 = a, 1 = b). */
fun karistir(a: Int, b: Int, t: Float): Int {
    fun k(s: Int) = (((a shr s) and 0xFF) * (1 - t) + ((b shr s) and 0xFF) * t).toInt() shl s
    return (0xFF shl 24) or k(16) or k(8) or k(0)
}
/** 12 saatlik saat: "4:54 PM"; AM/PM yazısı rakamların [oran] katı boyutta. */
fun saatYazisi(d: java.util.Date, oran: Float): CharSequence {
    val r = java.text.SimpleDateFormat("h:mm", java.util.Locale.US).format(d)
    val ap = java.text.SimpleDateFormat("a", java.util.Locale.US).format(d)
    return android.text.SpannableString("$r $ap").apply {
        setSpan(android.text.style.RelativeSizeSpan(oran), r.length, length, 0)
    }
}
const val VURGU_USTU_YAZI = 0xFF1D1D1F.toInt()

/** Arayüz dili. Varsayılan İngilizce (kullanıcı kararı, 6 Ara 2026). */
object Dil {
    var en = true
    fun t(tr: String, en: String) = if (this.en) en else tr
    fun yerel(): java.util.Locale = if (en) java.util.Locale.US else java.util.Locale.forLanguageTag("tr-TR")
    fun yukle(ctx: Context) { en = Ayarlar(ctx).dil == "en" }
}

class Ayarlar(ctx: Context) {
    var dil: String get() = sp.getString("dil", "en")!!; set(v) = sp.edit().putString("dil", v).apply()
    private val sp = ctx.getSharedPreferences("ayar", Context.MODE_PRIVATE)
    var vurgu: String get() = sp.getString("vurgu", "pembe")!!; set(v) = sp.edit().putString("vurgu", v).apply()
    var tema: String get() = sp.getString("tema", "oto")!!; set(v) = sp.edit().putString("tema", v).apply()
    /** Sade ekran koruyucu: yalnız saat, tarih, hava durumu ve tablo adı / ressam / yıl. */
    var sadeKoruyucu: Boolean get() = sp.getBoolean("sade_koruyucu", false); set(v) = sp.edit().putBoolean("sade_koruyucu", v).apply()
    var koruyucu: String get() = sp.getString("koruyucu", "saat")!!; set(v) = sp.edit().putString("koruyucu", v).apply()
    var sira: List<String>?
        get() = sp.getString("sira", null)?.split(",")?.filter { it.isNotBlank() }
        set(v) = sp.edit().putString("sira", v?.joinToString(",")).apply()
    var ambiKullanici: String? get() = sp.getString("ambiK", null); set(v) = sp.edit().putString("ambiK", v).apply()
    var ambiSifre: String? get() = sp.getString("ambiS", null); set(v) = sp.edit().putString("ambiS", v).apply()
    var googleTvZamani: Long get() = sp.getLong("gtv", 0L); set(v) = sp.edit().putLong("gtv", v).apply()

    fun vurguRengi(): Int = (VURGULAR.firstOrNull { it.first == vurgu } ?: VURGULAR[0]).third
    fun koyuMu(): Boolean = true
    // Kullanıcı kararı (6 Ara 2026): yalnızca koyu tema
    fun renkler(): Renkler = KOYU
}

fun yuvarlak(renk: Int, yaricap: Float, kenar: Int = 0, kenarRenk: Int = 0, kesik: Float = 0f) =
    GradientDrawable().apply {
        setColor(renk); cornerRadius = yaricap
        if (kenar > 0) { if (kesik > 0) setStroke(kenar, kenarRenk, kesik, kesik / 1.5f) else setStroke(kenar, kenarRenk) }
    }

fun TextView.boyut(o: Olcu, tasarimPx: Int) = setTextSize(TypedValue.COMPLEX_UNIT_PX, o.px(tasarimPx).toFloat())

fun View.koseKirp(yaricap: Float) {
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, yaricap)
    }
    clipToOutline = true
}

/**
 * Odaklanınca dışına 4 px vurgu rengi halka çizen kap. Koyu zeminde tüm vurgu renkleri 3:1 üstünde.
 */
class HalkaKap(ctx: Context, private val o: Olcu, var yaricap: Float) : FrameLayout(ctx) {
    var vurgu = 0
    var dis = 0
    var halka = false; set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val r = RectF()

    init { setWillNotDraw(false); clipChildren = false; clipToPadding = false }

    override fun onDrawForeground(canvas: Canvas) {
        super.onDrawForeground(canvas)
        if (!halka) return
        val a = o.pxf(4f); val b = o.pxf(2f)
        p.color = vurgu; p.strokeWidth = a
        r.set(-a / 2, -a / 2, width + a / 2, height + a / 2)
        canvas.drawRoundRect(r, yaricap + a / 2, yaricap + a / 2, p)
    }
}
