package com.dual.iptvplayer.update

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class UpdateManagerTest {
    private val server = MockWebServer()
    private val scope = CoroutineScope(Dispatchers.IO)
    private var status = 200

    private fun release(tag: String) = """{"tag_name":"$tag","body":"## Novedades\n\n- **Una** cosa\n- Otra [ver](http://x)\n\n## Instalar\ntexto",
        "assets":[{"name":"notas.txt","browser_download_url":"http://no"},
        {"name":"App.apk","size":5,"digest":"sha256:abc","browser_download_url":"${server.url("/app.apk")}"}]}"""

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path == "/app.apk") MockResponse().setBody("falso")
                else MockResponse().setResponseCode(status).setBody(release("v1.0.40"))
        }
        server.start()
    }

    @After
    fun tearDown() {
        scope.cancel()
        server.shutdown()
    }

    private fun manager(installed: String) =
        UpdateManager(ApplicationProvider.getApplicationContext(), scope, server.url("/latest").toString(), installed)

    private fun UpdateManager.checked(isManual: Boolean = false): UpdateState = runBlocking {
        check(isManual)
        withTimeout(5_000) { state.first { !it.isChecking } }
    }

    @Test
    fun `versions are compared by number, not as text`() {
        assertTrue(UpdateManager.isNewer("1.0.10", "1.0.9"))
        assertTrue(UpdateManager.isNewer("1.1", "1.0.99"))
        assertFalse(UpdateManager.isNewer("1.0.35", "1.0.35"))
        assertFalse(UpdateManager.isNewer("1.0.34", "1.0.35"))
    }

    @Test
    fun `the release is read with its APK and plain notes`() {
        val update = UpdateManager.parseRelease(release("v1.0.40"))!!
        assertEquals("1.0.40", update.version)
        assertEquals("• Una cosa\n• Otra ver", update.notes)
        assertEquals("abc", update.sha256)
        assertTrue(update.apkUrl.endsWith("/app.apk"))
        assertNull(UpdateManager.parseRelease("""{"tag_name":"v2","body":null,"assets":[]}"""))
    }

    @Test
    fun `after Más tarde it is offered again when asked or when the app is opened`() {
        val manager = manager("1.0.39")
        assertTrue(manager.checked().isPromptVisible)
        manager.snooze()
        assertFalse(manager.checked().isPromptVisible) // the hourly check while watching
        assertTrue(manager.checked(isManual = true).isPromptVisible)
        manager.snooze()
        manager.onAppOpened()
        assertTrue(manager.checked().isPromptVisible)
    }

    @Test
    fun `without news or connection the automatic check says nothing`() {
        assertEquals(UpdateState(), manager("1.0.40").checked())
        assertEquals("Ya tienes la última versión.", manager("1.0.40").checked(isManual = true).message)
        status = 500
        assertEquals(UpdateState(), manager("1.0.39").checked())
        val offline = manager("1.0.39")
        assertTrue(offline.checked(isManual = true).message!!.startsWith("No se pudo consultar"))
        assertTrue(offline.hasCheckFailed)
        status = 200
        assertTrue(offline.checked().isPromptVisible)
        assertFalse(offline.hasCheckFailed)
    }

    @Test
    fun `a download that is not the published file is rejected`() = runBlocking {
        val manager = manager("1.0.39")
        manager.checked()
        manager.download()
        val end = withTimeout(5_000) { manager.state.first { it.message != null && it.downloadPercent == null } }
        assertEquals("El archivo descargado no es una actualización válida.", end.message)
        assertNull(end.apk)
    }
}
