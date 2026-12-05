package ch.rolfwalker.spielebox.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import ch.rolfwalker.spielebox.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Update aus den GitHub-Releases (Installation ohne Play Store), nach dem Muster von AndroidTravelbuddy:
 * neustes Release → APK mit höherem versionCode → laden → PackageInstaller. Android fragt vor dem Installieren
 * nach (und einmalig, ob diese App installieren darf). Installiert wird nur eine APK mit gleicher Signatur.
 */
object Updater {
    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data object CheckFailed : State
        data class Available(val release: Release) : State
        data class Downloading(val release: Release, val progress: Float) : State
        data class Installing(val release: Release) : State
        data class Failed(val release: Release, val message: String) : State
    }

    var state by mutableStateOf<State>(State.Idle)
        private set

    private const val INTERVAL = 6 * 3600_000L
    private var lastCheck = 0L

    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    }

    private fun request(url: String) = Request.Builder().url(url).header("User-Agent", "spielebox-android-updater").build()

    /** Von selbst höchstens alle 6 Stunden und still; mit [manual] sofort und mit Rückmeldung. */
    suspend fun check(manual: Boolean = false) {
        val before = state
        if (before is State.Checking || before is State.Downloading || before is State.Installing) return
        if (!manual && System.currentTimeMillis() - lastCheck < INTERVAL) return
        state = State.Checking
        state = try {
            val r = latest()
            lastCheck = System.currentTimeMillis()
            if (r != null && r.versionCode > BuildConfig.VERSION_CODE) State.Available(r) else State.UpToDate
        } catch (e: CancellationException) {
            state = before
            throw e
        } catch (e: Exception) {
            if (before is State.Available) before else if (manual) State.CheckFailed else State.Idle
        }
    }

    private suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        client.newCall(request(BuildConfig.UPDATE_API)).execute().use { r ->
            if (r.code == 404) return@withContext null // noch kein Release
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            parseRelease(r.body.string())
        }
    }

    /** «Unbekannte Apps installieren» muss für diese App einmal erlaubt sein. */
    fun canInstall(context: Context) = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(context: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    suspend fun downloadAndInstall(context: Context, release: Release) {
        try {
            state = State.Downloading(release, 0f)
            val file = download(context, release)
            state = State.Installing(release)
            install(context, file)
        } catch (e: CancellationException) {
            state = State.Available(release)
            throw e
        } catch (e: Exception) {
            state = State.Failed(release, "Laden fehlgeschlagen" + (e.message?.let { " ($it)." } ?: "."))
        }
    }

    private suspend fun download(context: Context, release: Release): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val file = File(dir, "update-${release.versionCode}.apk")
        client.newCall(request(release.apkUrl)).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            r.body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        if (release.size > 0) state = State.Downloading(release, (done.toFloat() / release.size).coerceAtMost(1f))
                    }
                    if (release.size > 0 && done != release.size) throw IOException("Die Datei kam unvollständig an")
                }
            }
        }
        // Keine fremde und keine ältere App.
        val info = context.packageManager.getPackageArchiveInfo(file.path, 0)
        if (info?.packageName != context.packageName || PackageInfoCompat.getLongVersionCode(info) <= BuildConfig.VERSION_CODE) {
            file.delete()
            throw IOException("Die geladene Datei ist keine neuere Spielebox")
        }
        file
    }

    private suspend fun install(context: Context, apk: File) = withContext(Dispatchers.IO) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val intent = Intent(context, InstallReceiver::class.java)
            session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
        }
    }

    internal fun onInstallResult(status: Int, message: String?) {
        val release = (state as? State.Installing)?.release ?: return
        state = when (status) {
            PackageInstaller.STATUS_SUCCESS -> State.UpToDate
            PackageInstaller.STATUS_FAILURE_ABORTED -> State.Available(release)
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                State.Failed(release, "Installation nicht möglich: Die APK ist anders signiert oder passt nicht zu diesem Gerät.")
            else -> State.Failed(release, "Installation fehlgeschlagen" + (message?.let { ": $it" } ?: "."))
        }
    }

    /** Installierte Version, z. B. «0.3.0 (2026120502)». */
    val currentVersion: String get() = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
}

/** Meldung des PackageInstallers; zeigt die Rückfrage von Android an. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
            context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        Updater.onInstallResult(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }
}
