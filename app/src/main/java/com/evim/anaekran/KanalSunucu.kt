package com.evim.anaekran

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom

/**
 * "YouTube kanalı ekle" ya da "Hava durumu konumu" paneli açıkken evin ağında çalışan küçük sayfa.
 * Telefon QR'ı okutur, linki ya da şehri yazar; panel kapanınca sunucu da kapanır.
 * Her açılışta yeni tek kullanımlık anahtar üretilir; anahtarsız istek reddedilir.
 * [tur]: "kanal" ya da "konum".
 */
class KanalSunucu(private val tur: String, private val gelen: (String) -> String?) {
    private val konum get() = tur == "konum"
    private var soket: ServerSocket? = null
    val anahtar: String = (1..12).map { "abcdefghjkmnpqrstuvwxyz23456789"[SecureRandom().nextInt(31)] }.joinToString("")
    var port = 0; private set

    fun baslat(): Boolean = try {
        val s = ServerSocket(0); soket = s; port = s.localPort
        Thread {
            while (!s.isClosed) {
                val c = try { s.accept() } catch (e: Exception) { break }
                Thread { try { isle(c) } catch (e: Exception) { } finally { c.close() } }.start()
            }
        }.apply { isDaemon = true }.start()
        true
    } catch (e: Exception) { false }

    fun durdur() { try { soket?.close() } catch (e: Exception) { } }

    private fun isle(c: Socket) {
        c.soTimeout = 10000
        val giris = c.getInputStream().bufferedReader(Charsets.UTF_8)
        val ilk = giris.readLine() ?: return
        var uzunluk = 0
        while (true) {
            val b = giris.readLine() ?: break
            if (b.isEmpty()) break
            if (b.lowercase().startsWith("content-length:")) uzunluk = b.substringAfter(":").trim().toIntOrNull() ?: 0
        }
        val (yontem, yol) = ilk.split(" ").let { it.getOrElse(0) { "" } to it.getOrElse(1) { "/" } }
        val anahtarDogru = yol.contains("k=$anahtar")
        val sayfa = when {
            !anahtarDogru -> sayfa(Dil.t("Bu bağlantının süresi dolmuş. TV'deki QR kodu yeniden okut.", "This link has expired. Scan the QR code on the TV again."), false)
            yontem == "POST" -> {
                val govde = CharArray(uzunluk.coerceAtMost(4096)).also { giris.read(it) }.concatToString()
                val link = govde.split("&").firstOrNull { it.startsWith("link=") }?.substringAfter("=")
                    ?.let { URLDecoder.decode(it, "UTF-8").trim() } ?: ""
                if (konum) {
                    val ad = if (link.isBlank()) null else gelen(link)
                    if (ad != null) sayfa(Dil.t("Konum: $ad. Hava durumu birazdan TV'de görünür.", "Location: $ad. The weather appears on the TV in a moment."), true)
                    else sayfa(Dil.t("Bu şehir bulunamadı. Başka bir yazımla dene.", "City not found. Try another spelling."), true)
                } else if (!Regex("""^https?://(www\.|m\.)?youtube\.com/.+""").matches(link) && !link.startsWith("https://youtube.com/"))
                    sayfa(Dil.t("Bu bir YouTube kanal linki değil. Kanal sayfasının linkini yapıştır.", "That isn't a YouTube link. Paste the link of the channel page."), true)
                else {
                    val ad = gelen(link)
                    if (ad != null) sayfa(Dil.t("Eklendi: $ad. TV'de kanallar bölümüne bak. Başka kanal da ekleyebilirsin.", "Added: $ad. Check the channels section on the TV. You can add another one."), true)
                    else sayfa(Dil.t("Kanal bulunamadı. Linki kontrol edip tekrar dene.", "Channel not found. Check the link and try again."), true)
                }
            }
            else -> sayfa(null, true)
        }
        val bayt = sayfa.toByteArray(Charsets.UTF_8)
        c.getOutputStream().apply {
            write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bayt.size}\r\n" +
                "Cache-Control: no-store\r\nConnection: close\r\n\r\n").toByteArray())
            write(bayt); flush()
        }
    }

    private fun sayfa(mesaj: String?, form: Boolean): String {
        val m = mesaj?.replace("<", "&lt;")
        return """<!DOCTYPE html><html lang="${Dil.t("tr", "en")}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${baslik()}</title><style>
body{margin:0;font:17px/1.5 -apple-system,system-ui,sans-serif;background:#121214;color:#F2F2F5;padding:24px 16px}
main{max-width:480px;margin:0 auto}h1{font-size:28px;margin:0 0 8px}p{color:#C7C7CC;margin:0 0 24px}
label{display:block;font-weight:600;margin-bottom:8px}
input{box-sizing:border-box;width:100%;font-size:17px;padding:14px 16px;border-radius:14px;border:2px solid #8E8E93;background:#232326;color:#F2F2F5}
input:focus{outline:3px solid #F74F9E;outline-offset:2px}
button{margin-top:16px;width:100%;min-height:52px;font-size:17px;font-weight:600;border:0;border-radius:14px;background:#F74F9E;color:#1D1D1F}
.m{background:#232326;border-radius:14px;padding:14px 16px;margin-bottom:24px;color:#F2F2F5}
</style></head><body><main><h1>${baslik()}</h1>
<p>${if (konum) Dil.t("Şehrini yaz. Yalnız şehir merkezi kullanılır, adresin hiçbir yere gitmez.", "Type your city. Only the city centre is used; your address goes nowhere.")
    else Dil.t("YouTube'da kanalın sayfasını aç, Paylaş → Bağlantıyı kopyala, sonra buraya yapıştır.", "Open the channel page in YouTube, tap Share → Copy link, then paste it here.")}</p>
${if (m != null) "<div class=\"m\" role=\"status\">$m</div>" else "<div role=\"status\"></div>"}
${if (form) """<form method="post" action="/ekle?k=$anahtar"><label for="link">${if (konum) Dil.t("Şehir", "City") else Dil.t("Kanal linki", "Channel link")}</label>
${if (konum) """<input id="link" name="link" type="text" autocomplete="address-level2" placeholder="${Dil.t("İstanbul", "Lisbon")}" required>"""
  else """<input id="link" name="link" type="url" inputmode="url" autocomplete="off" placeholder="https://www.youtube.com/@channel" required>"""}
<button type="submit">${Dil.t("TV'ye gönder", "Send to TV")}</button></form>""" else ""}
</main></body></html>"""
    }

    private fun baslik() = if (konum) Dil.t("Hava durumu konumu", "Weather location") else Dil.t("TV'ye kanal ekle", "Add a channel to the TV")

    companion object {
        fun qr(metin: String, boyut: Int): Bitmap {
            val m = QRCodeWriter().encode(metin, BarcodeFormat.QR_CODE, boyut, boyut, mapOf(EncodeHintType.MARGIN to 1))
            val px = IntArray(boyut * boyut) { if (m[it % boyut, it / boyut]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
            return Bitmap.createBitmap(px, boyut, boyut, Bitmap.Config.ARGB_8888)
        }
    }
}
