package com.evim.anaekran

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Ana ekrandaki YouTube kanal kısayolu. Ad ve resim kanalın kendi sayfasından bir kez okunup saklanır. */
class Kanal(val adres: String, var ad: String? = null, var resim: String? = null, var kanalAdresi: String? = null) {
    fun json() = JSONObject().put("adres", adres).put("ad", ad).put("resim", resim).put("kanal", kanalAdresi)
    val acilacak get() = kanalAdresi ?: adres
    fun gorunenAd() = ad ?: adres.substringAfterLast('/').removePrefix("@")

    companion object {
        /** İlk açılışta kanal yok; kişi kendi kanallarını telefondan ekler. */
        val VARSAYILAN = emptyList<String>()

        fun oku(ctx: Context): MutableList<Kanal> {
            val s = ctx.getSharedPreferences("ayar", Context.MODE_PRIVATE).getString("kanallar", null)
                ?: return VARSAYILAN.map { Kanal(it) }.toMutableList()
            val a = JSONArray(s)
            return (0 until a.length()).map { a.getJSONObject(it) }.map {
                Kanal(it.getString("adres"), it.optString("ad").ifEmpty { null }.takeUnless { v -> v == "null" },
                    it.optString("resim").ifEmpty { null }.takeUnless { v -> v == "null" },
                    it.optString("kanal").ifEmpty { null }.takeUnless { v -> v == "null" })
            }.toMutableList()
        }

        fun yaz(ctx: Context, l: List<Kanal>) = ctx.getSharedPreferences("ayar", Context.MODE_PRIVATE).edit()
            .putString("kanallar", JSONArray(l.map { it.json() }).toString()).apply()

        private fun indir(adres: String): HttpURLConnection = (URL(adres).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000; readTimeout = 8000
            setRequestProperty("User-Agent", "Mozilla/5.0")
            setRequestProperty("Accept-Language", if (Dil.en) "en" else "tr")
            setRequestProperty("Cookie", "CONSENT=YES+1; SOCS=CAI")
        }

        /** Kanal sayfasından ad, resim ve kalıcı kanal adresini okur. Arka planda çağrılır. */
        fun bilgiAl(k: Kanal): Boolean = try {
            val t = indir(k.adres).inputStream.bufferedReader().readText()
            fun meta(p: String) = Regex("""<meta property="$p" content="([^"]*)"""").find(t)?.groupValues?.get(1)
                ?.replace("&amp;", "&")?.replace("&#39;", "'")?.replace("&quot;", "\"")
            k.ad = meta("og:title") ?: k.ad
            k.resim = meta("og:image") ?: k.resim
            k.kanalAdresi = Regex("""<link rel="canonical" href="(https://www\.youtube\.com/channel/[^"]+)"""").find(t)?.groupValues?.get(1)
                ?: k.kanalAdresi
            k.ad != null
        } catch (e: Exception) { false }

        fun resimDosyasi(ctx: Context, k: Kanal) = File(ctx.filesDir, "kanal_" + k.adres.hashCode().toUInt() + ".jpg")

        /** Resmi önbellekten ya da internetten getirir. */
        fun resim(ctx: Context, k: Kanal): Bitmap? {
            val f = resimDosyasi(ctx, k)
            if (f.exists()) return BitmapFactory.decodeFile(f.path)
            val u = k.resim ?: return null
            return try {
                val bayt = indir(u).inputStream.readBytes()
                f.writeBytes(bayt)
                BitmapFactory.decodeByteArray(bayt, 0, bayt.size)
            } catch (e: Exception) { null }
        }
    }
}
