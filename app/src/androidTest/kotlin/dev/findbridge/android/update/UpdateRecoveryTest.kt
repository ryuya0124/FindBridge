package dev.findbridge.android.update

import androidx.test.platform.app.InstrumentationRegistry
import dev.findbridge.android.LoginVault
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** Simulates process death between DownloadManager, PackageInstaller and the next foreground. */
class UpdateRecoveryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repository = UpdateRepository.get(context)
    private var staged = false
    private val release =
        UpdateRelease(
            "99.0.0",
            "https://github.com/ryuya0124/FindBridge/releases/download/v99.0.0/FindBridge-99.0.0-arm64-release.apk",
            "a".repeat(64),
            100,
            "",
        )

    @Before
    fun stage() {
        assumeTrue(
            InstrumentationRegistry.getArguments().getString("isolatedUpdateFixture") == "true"
        )
        assertFalse(LoginVault(context).hasSaved)
        repository.setAutomatic(false)
        drain()
        assertFalse(repository.apk.exists())
        assertTrue(context.packageManager.packageInstaller.mySessions.isEmpty())
        staged = true
        repository.prefs
            .edit()
            .clear()
            .putBoolean("automatic", false)
            .putString("release", release.json())
            .putString("phase", "READY")
            .commit()
    }

    @After
    fun cleanup() {
        if (!staged) return
        repository.cancel()
        drain()
        repository.prefs.edit().clear().commit()
        UpdateScheduler.configure(context)
    }

    @Test
    fun disablingAutomaticAfterDownloadKeepsManualInstallAvailable() {
        repository.apk.parentFile!!.mkdirs()
        repository.apk.writeBytes(ByteArray(100))
        repository.prefs
            .edit()
            .putBoolean("automatic", true)
            .putBoolean("automaticDownload", true)
            .commit()
        repository.setAutomatic(false)
        drain()
        assertEquals(UpdatePhase.READY, repository.state.phase)
        assertTrue(repository.apk.isFile)
        assertFalse(repository.prefs.contains("automaticDownload"))
    }

    @Test
    fun missingReadyFileAllowsRedownload() {
        repository.resume()
        drain()
        assertEquals(UpdatePhase.AVAILABLE, repository.state.phase)
        assertEquals(release, repository.state.release)
    }

    @Test
    fun vanishedSessionDoesNotBlockTheNextInstall() {
        repository.apk.parentFile!!.mkdirs()
        repository.apk.writeBytes(ByteArray(100))
        repository.prefs
            .edit()
            .putString("phase", "INSTALLING")
            .putBoolean("automaticSession", true)
            .putInt("sessionId", Int.MAX_VALUE)
            .commit()
        repository.resume()
        drain()
        assertEquals(UpdatePhase.READY, repository.state.phase)
        assertFalse(repository.prefs.contains("sessionId"))
        assertFalse(repository.prefs.contains("automaticSession"))
    }

    @Test
    fun disablingAutomaticAfterReplacementCannotResurrectAnEmptyUpdate() {
        repository.prefs.edit().putBoolean("automaticSession", true).commit()
        repository.work { repository.installed() }
        repository.setAutomatic(false)
        drain()
        assertEquals(UpdateState(UpdatePhase.IDLE, null), repository.state)
        assertFalse(repository.prefs.contains("automaticSession"))
    }

    private fun drain() {
        val done = CountDownLatch(1)
        repository.work { done.countDown() }
        assertTrue(done.await(30, TimeUnit.SECONDS))
    }
}
