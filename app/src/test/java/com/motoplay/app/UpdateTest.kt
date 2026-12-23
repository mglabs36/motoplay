package com.motoplay.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.motoplay.app.work.Updates
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetSocketAddress

/** Güncelleme akışının indirme ve doğrulama kısmı, yerel bir sunucuyla. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class UpdateTest {
    private val body = ByteArray(700_000) { (it * 31).toByte() }

    private fun <T> serve(code: Int = 200, block: (String) -> T): T {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.createContext("/a.apk") { x -> x.sendResponseHeaders(code, body.size.toLong()); x.responseBody.use { it.write(body) } }
        s.start()
        try { return block("http://127.0.0.1:${s.address.port}/a.apk") } finally { s.stop(0) }
    }
    private fun tmp() = File.createTempFile("upd", ".apk").apply { delete() }
    private fun info(sha: String?, size: Long = body.size.toLong()) = Updates.Info("v4.0.40", 40, "", size = size, sha256 = sha)
    private fun realSha(): String { val f = tmp(); f.writeBytes(body); return Updates.sha256(f) }

    @Test fun surum_bilgisi_okunur() {
        val i = Updates.parse("""{"tag_name":"v4.0.31","html_url":"h","assets":[{"name":"not.txt"},{"name":"M.apk","browser_download_url":"b","url":"u","size":5,"digest":"sha256:AB"}]}""")
        assertEquals(Updates.Info("v4.0.31", 31, "h", "b", "u", 5, "ab"), i)
        assertNull(Updates.parse("""{"tag_name":"v4.0.32","html_url":"h","assets":[]}""").apkUrl)
    }

    @Test fun dogru_dosya_iner() = serve { url ->
        val f = tmp(); var last = 0f
        runBlocking { Updates.download(url, "", f, info(realSha())) { assertTrue(it >= last); last = it } }
        assertArrayEquals(body, f.readBytes()); assertEquals(1f, last, 0.001f)
    }

    @Test fun bozuk_dosya_reddedilir() = serve { url ->
        val f = tmp()
        for (i in listOf(info("00"), info(realSha(), 5))) assertTrue(runCatching { runBlocking { Updates.download(url, "", f, i) {} } }.isFailure)
        assertFalse(f.exists()); assertFalse(File(f.path + ".part").exists())
    }

    @Test fun sunucu_hatasi_bildirilir() = serve(500) { url ->
        assertTrue(runCatching { runBlocking { Updates.download(url, "", tmp(), info(null)) {} } }.isFailure)
    }
}
