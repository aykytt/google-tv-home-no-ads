package com.evim.anaekran

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Philips TV'nin kendi Ambilight servisi (yalnızca TV'nin içinden, 127.0.0.1 adresine).
 * TV kendi kendine imzalı sertifika kullandığı için güven yalnızca bu yerel adres için gevşetilir.
 */
object Ambi {
    class Mod(val anahtar: String, private val adlar: String, val ayar: String?) {
        val ad: String get() = adlar.split("|").let { Dil.t(it[1], it[0]) }
    }

    // TV üzerinde denendi (6 Ara 2026). "Uygulamayı takip et" API'den ayarlanamıyor.
    val MODLAR = listOf(
        Mod("FOLLOW_VIDEO", "Follow video|Videoyu takip et", """{"styleName":"FOLLOW_VIDEO","isExpert":false,"menuSetting":"STANDARD"}"""),
        Mod("FOLLOW_AUDIO", "Follow audio|Sesi takip et", """{"styleName":"FOLLOW_AUDIO","isExpert":false,"menuSetting":"ENERGY_ADAPTIVE_BRIGHTNESS"}"""),
        Mod("FOLLOW_COLOR", "Solid colour: warm white|Sabit renk: sıcak beyaz", """{"styleName":"FOLLOW_COLOR","isExpert":false,"menuSetting":"ISF"}"""),
        Mod("OFF", "Off|Kapalı", null)
    )

    private const val PARLAKLIK = 2130968780L

    fun parlaklik(ay: Ayarlar): Int? = istek(ay, "menuitems/settings/current", """{"nodes":[{"nodeid":$PARLAKLIK}]}""")
        ?.let { Regex(""""value":(\d+)""").find(it)?.groupValues?.get(1)?.toIntOrNull() }

    fun parlaklikAyarla(ay: Ayarlar, v: Int) = istek(ay, "menuitems/settings/update",
        """{"values":[{"value":{"Nodeid":$PARLAKLIK,"Controllable":true,"Available":true,"data":{"value":$v}}}]}""") != null

    /** TV'nin "Ambilight + Hue" özelliği: Hue lambaları ekrandaki renkleri takip eder. */
    fun hueSenkron(ay: Ayarlar): Boolean? = istek(ay, "HueLamp/power", null)?.let { JSONObject(it).optString("power") == "On" }
    fun hueSenkronAyarla(ay: Ayarlar, acik: Boolean) = istek(ay, "HueLamp/power", """{"power":"${if (acik) "On" else "Off"}"}""") != null

    private const val ADRES = "https://127.0.0.1:1926/6/"

    fun hazir(ay: Ayarlar) = ay.ambiKullanici != null && ay.ambiSifre != null

    fun mod(ay: Ayarlar): String? {
        val g = istek(ay, "ambilight/power", null) ?: return null
        if (JSONObject(g).optString("power") == "Off") return "OFF"
        val c = istek(ay, "ambilight/currentconfiguration", null) ?: return null
        return JSONObject(c).optString("styleName")
    }

    fun modAdi(ay: Ayarlar): String? = mod(ay)?.let { k -> MODLAR.firstOrNull { it.anahtar == k }?.ad }

    fun modSec(ay: Ayarlar, m: Mod) {
        if (m.ayar == null) { istek(ay, "ambilight/power", """{"power":"Off"}"""); return }
        istek(ay, "ambilight/power", """{"power":"On"}""")
        istek(ay, "ambilight/currentconfiguration", m.ayar)
        // TV, kapanmadan önceki modu tekrar isteyince komutu yok sayıyor ("power On" da etkisiz; 6 Ara 2026 denendi).
        // Farklı bir moda geçmek onu açıyor: önce başka modu, hemen ardından istenen modu gönder.
        if (mod(ay) == "OFF") {
            val ara = MODLAR.first { it.ayar != null && it.anahtar != m.anahtar }
            istek(ay, "ambilight/currentconfiguration", ara.ayar)
            Thread.sleep(1500)
            istek(ay, "ambilight/currentconfiguration", m.ayar)
        }
    }

    private val ssl: SSLContext by lazy {
        SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(object : X509TrustManager {
                override fun checkClientTrusted(c: Array<X509Certificate>, a: String) {}
                override fun checkServerTrusted(c: Array<X509Certificate>, a: String) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
            }), SecureRandom())
        }
    }

    private fun ac(yol: String): HttpsURLConnection =
        (URL(ADRES + yol).openConnection() as HttpsURLConnection).apply {
            sslSocketFactory = ssl.socketFactory
            hostnameVerifier = HostnameVerifier { h, _ -> h == "127.0.0.1" }
            connectTimeout = 2000; readTimeout = 3000
        }

    private fun md5(s: String) = MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    /** Digest kimlik doğrulamalı istek; govde null ise GET, değilse POST. */
    fun istek(ay: Ayarlar, yol: String, govde: String?): String? = try {
        var c = ac(yol)
        gonder(c, govde)
        if (c.responseCode == 401) {
            val baslik = c.getHeaderField("WWW-Authenticate") ?: ""
            c.disconnect()
            fun al(k: String) = Regex("""$k="([^"]*)"""").find(baslik)?.groupValues?.get(1) ?: ""
            val realm = al("realm"); val nonce = al("nonce"); val qop = al("qop")
            val yontem = if (govde == null) "GET" else "POST"
            val uri = "/6/$yol"
            val ha1 = md5("${ay.ambiKullanici}:$realm:${ay.ambiSifre}")
            val ha2 = md5("$yontem:$uri")
            val cnonce = md5(System.nanoTime().toString()).take(16)
            val yanit = if (qop.isNotEmpty()) md5("$ha1:$nonce:00000001:$cnonce:auth:$ha2") else md5("$ha1:$nonce:$ha2")
            c = ac(yol)
            c.setRequestProperty("Authorization",
                "Digest username=\"${ay.ambiKullanici}\", realm=\"$realm\", nonce=\"$nonce\", uri=\"$uri\", response=\"$yanit\"" +
                    (if (qop.isNotEmpty()) ", qop=auth, nc=00000001, cnonce=\"$cnonce\"" else ""))
            gonder(c, govde)
        }
        if (c.responseCode in 200..299) c.inputStream.bufferedReader().readText() else null
    } catch (e: Exception) { null }

    private fun gonder(c: HttpURLConnection, govde: String?) {
        if (govde != null) {
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(govde.toByteArray()) }
        }
    }
}
