package com.evim.anaekran

import android.content.Context
import android.os.Handler
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Hava durumu konumu. Kişi şehrini telefondan yazar (Ayarlar → Hava durumu konumu); şehir Open-Meteo'nun
 * ücretsiz, anahtarsız konum aramasıyla bulunur. Yalnız şehir merkezi saklanır, iki ondalığa yuvarlanır;
 * ev adresi hiçbir yere gitmez. Konum ayarlanmamışsa hava hiç sorulmaz, ekranda da görünmez.
 */
object Konum {
    class Yer(val ad: String, val enlem: Double, val boylam: Double)
    @Volatile var ad: String? = null; private set
    @Volatile var sorgu: String? = null; private set

    private fun yuvarla(d: Double) = Math.round(d * 100) / 100.0

    fun yukle(ctx: Context) {
        val sp = ctx.getSharedPreferences("ayar", Context.MODE_PRIVATE)
        val a = sp.getString("konum_ad", null); val e = sp.getString("konum_enlem", null); val b = sp.getString("konum_boylam", null)
        if (a == null || e == null || b == null) { ad = null; sorgu = null; return }
        ad = a; sorgu = "latitude=$e&longitude=$b&timezone=auto"
    }

    fun kaydet(ctx: Context, y: Yer) {
        ctx.getSharedPreferences("ayar", Context.MODE_PRIVATE).edit().putString("konum_ad", y.ad)
            .putString("konum_enlem", yuvarla(y.enlem).toString()).putString("konum_boylam", yuvarla(y.boylam).toString()).apply()
        yukle(ctx)
    }

    /** Şehir adından ilk eşleşen yer; bulunamazsa null. Arka planda çağrılır. */
    fun ara(sehir: String): Yer? = try {
        val q = java.net.URLEncoder.encode(sehir.trim().take(80), "UTF-8")
        val j = oku("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=1&format=json&language=${if (Dil.en) "en" else "tr"}")
        val r = j.optJSONArray("results")?.optJSONObject(0)
        r?.let { Yer(it.getString("name"), it.getDouble("latitude"), it.getDouble("longitude")) }
    } catch (_: Exception) { null }
}

private fun oku(adres: String): JSONObject {
    val c = URL(adres).openConnection() as HttpURLConnection
    c.connectTimeout = 8000; c.readTimeout = 8000
    try { return JSONObject(c.inputStream.bufferedReader().use { it.readText() }) } finally { c.disconnect() }
}

/**
 * Hava durumu ve tahmin (Open-Meteo, anahtarsız). saatte bir yenilenir.
 * Tahmin: 2 ve 6 saat sonrası, önümüzdeki 12 saatte olağandışı bir şey, yarın.
 */
object Hava {
    data class Saat(val zaman: Long, val derece: Int, val kod: Int, val yagis: Double, val ruzgar: Double)
    @Volatile var derece: Int? = null
    @Volatile var kod = -1
    @Volatile private var saatler: List<Saat> = emptyList()
    @Volatile private var yarin: Triple<Int, Int, Int>? = null
    @Volatile private var son = 0L

    /** Konum değişince bir sonraki yenileme beklemeden çalışsın. */
    fun zorla() { son = 0L; derece = null }

    fun yenile(h: Handler, bitti: () -> Unit) {
        val konum = Konum.sorgu ?: return
        if (System.currentTimeMillis() - son < 60 * 60_000) return
        son = System.currentTimeMillis()
        Thread {
            try {
                val j = oku("https://api.open-meteo.com/v1/forecast?$konum&current=temperature_2m,weather_code" +
                    "&hourly=temperature_2m,weather_code,precipitation,wind_gusts_10m&forecast_hours=13" +
                    "&daily=weather_code,temperature_2m_max,temperature_2m_min&forecast_days=2&timeformat=unixtime")
                val cur = j.getJSONObject("current")
                derece = cur.getDouble("temperature_2m").roundToInt(); kod = cur.getInt("weather_code")
                val hr = j.getJSONObject("hourly")
                val t = hr.getJSONArray("time"); val d = hr.getJSONArray("temperature_2m"); val k = hr.getJSONArray("weather_code")
                val y = hr.getJSONArray("precipitation"); val r = hr.getJSONArray("wind_gusts_10m")
                saatler = (0 until t.length()).map { Saat(t.getLong(it) * 1000, d.optDouble(it, 0.0).roundToInt(), k.optInt(it, -1),
                    y.optDouble(it, 0.0), r.optDouble(it, 0.0)) }
                val dl = j.getJSONObject("daily")
                yarin = if (dl.getJSONArray("time").length() > 1) Triple(dl.getJSONArray("temperature_2m_max").getDouble(1).roundToInt(),
                    dl.getJSONArray("temperature_2m_min").getDouble(1).roundToInt(), dl.getJSONArray("weather_code").getInt(1)) else null
                h.post(bitti)
            } catch (_: Exception) { son = System.currentTimeMillis() - 55 * 60_000 }   // hata: 5 dk sonra tekrar
        }.start()
    }

    /** "3° · Partly cloudy · Lisbon" */
    fun yazi(): String? = derece?.let { d -> listOfNotNull("$d°", durum(kod), Konum.ad).joinToString("  ·  ") }

    private fun kucuk(s: String) = s.lowercase(Dil.yerel())

    private fun sonra(i: Int): String? = saatler.getOrNull(i)?.let { s ->
        Dil.t("$i saat sonra ${s.derece}° ${kucuk(durum(s.kod))}", "${s.derece}° ${kucuk(durum(s.kod))} in $i h")
    }

    /** Önümüzdeki 12 saatteki en önemli olağandışı durum; yoksa null. */
    private fun olagandisi(): String? {
        val l = saatler.drop(1).take(12)
        fun ne(s: Saat): Pair<Int, String>? = when {
            s.kod in 95..99 -> 5 to Dil.t("gök gürültülü fırtına", "thunderstorm")
            s.kod in 71..77 || s.kod == 85 || s.kod == 86 -> 4 to Dil.t("kar", "snow")
            s.yagis >= 5 || s.kod == 65 || s.kod == 82 -> 3 to Dil.t("sağanak", "heavy rain")
            s.ruzgar >= 50 -> 2 to Dil.t("kuvvetli rüzgâr", "strong wind")
            s.derece <= 0 -> 1 to Dil.t("don, ${s.derece}°", "freezing, ${s.derece}°")
            else -> null
        }
        val (s, olay) = l.mapNotNull { s -> ne(s)?.let { s to it } }.maxByOrNull { it.second.first } ?: return null
        val en = SimpleDateFormat("h a", Locale.US).format(s.zaman).lowercase(Locale.US)
        val tr = SimpleDateFormat("HH:mm", Locale.US).format(s.zaman)
        return Dil.t("saat $tr civarı ${olay.second}", "${olay.second} around $en")
    }

    /** "2° cloudy in 2 h · 1° rain in 6 h · strong wind around 3 am" */
    fun saatlik(): String? = listOfNotNull(sonra(2), sonra(6), olagandisi()).takeIf { it.isNotEmpty() }?.joinToString(" · ")

    /** "tomorrow 9° / 4°, sunny" */
    fun yarinYazi(): String? = yarin?.let { (ust, alt, k) -> Dil.t("yarın $ust° / $alt°, ${kucuk(durum(k))}", "tomorrow $ust° / $alt°, ${kucuk(durum(k))}") }

    /** Ana ekrandaki tek, sakin satır. */
    fun tekSatir(): String? {
        val simdi = derece?.let { "$it° ${kucuk(durum(kod))}" } ?: return null
        return listOfNotNull(simdi, saatlik(), yarinYazi()).joinToString(" · ")
    }

    fun durum(k: Int) = when (k) {
        0 -> Dil.t("Açık", "Clear")
        1, 2 -> Dil.t("Parçalı bulutlu", "Partly cloudy")
        3 -> Dil.t("Bulutlu", "Cloudy")
        45, 48 -> Dil.t("Sisli", "Foggy")
        in 51..57 -> Dil.t("Çisenti", "Drizzle")
        in 61..67, in 80..82 -> Dil.t("Yağmurlu", "Rainy")
        in 71..77, 85, 86 -> Dil.t("Karlı", "Snowy")
        in 95..99 -> Dil.t("Gök gürültülü", "Thunderstorm")
        else -> ""
    }
}

/** PM2.5 ölçeği (cihazın kendi halkasıyla aynı sınırlar): 0 iyi, 1 orta, 2 kötü, 3 çok kötü. */
object HavaKalitesi {
    fun seviye(pm: Int) = when { pm <= 12 -> 0; pm <= 35 -> 1; pm <= 55 -> 2; else -> 3 }
    fun renk(pm: Int) = when (seviye(pm)) { 0 -> 0xFF50BFF7.toInt(); 1 -> 0xFFB377F9.toInt(); 2 -> 0xFFF78250.toInt(); else -> 0xFFF7505A.toInt() }
    fun ad(pm: Int) = when (seviye(pm)) {
        0 -> Dil.t("İyi", "Good"); 1 -> Dil.t("Orta", "Fair"); 2 -> Dil.t("Kötü", "Poor"); else -> Dil.t("Çok kötü", "Very poor") }

    /** Pencere önerisi: dışarısı kötüyse kapalı tut; dışarısı odadan temizse aç. Gerek yoksa null. */
    fun pencere(oda: Int?, dis: Int?): String? {
        if (dis == null) return null
        if (seviye(dis) >= 2) return Dil.t("pencereler kapalı", "windows shut")
        if (oda != null && seviye(oda) > seviye(dis)) return Dil.t("pencere açılabilir", "open a window")
        return null
    }
    fun pencereUzun(oda: Int?, dis: Int?): String? {
        if (dis == null) return null
        if (seviye(dis) >= 2) return Dil.t("Dışarısı kirli. Pencereleri kapalı tut.", "Outside air is poor. Keep the windows shut.")
        if (oda != null && seviye(oda) > seviye(dis)) return Dil.t("Dışarısı odadan temiz. Pencere açılabilir.", "Outside air is cleaner than the room. You can open a window.")
        return null
    }
}

/** Dış hava kalitesi (Open-Meteo Air Quality, Copernicus verisi). saatte bir (veri de saatlik güncelleniyor). */
object DisHava {
    @Volatile var pm25: Int? = null
    @Volatile private var son = 0L

    fun zorla() { son = 0L; pm25 = null }

    fun yenile(h: Handler, bitti: () -> Unit) {
        val konum = Konum.sorgu ?: return
        if (System.currentTimeMillis() - son < 60 * 60_000) return
        son = System.currentTimeMillis()
        Thread {
            try {
                val j = oku("https://air-quality-api.open-meteo.com/v1/air-quality?$konum&current=pm2_5")
                pm25 = j.getJSONObject("current").getDouble("pm2_5").roundToInt().coerceIn(0, 999)
                h.post(bitti)
            } catch (_: Exception) { son = System.currentTimeMillis() - 55 * 60_000 }   // hata: 5 dk sonra tekrar
        }.start()
    }
}
