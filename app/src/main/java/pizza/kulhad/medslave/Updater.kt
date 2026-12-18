package pizza.kulhad.medslave

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
import org.json.JSONObject

/* Updates from GitHub. Each time the app starts it asks for the latest release in the background; when that's newer than this
   version, a popup offers it. Update downloads the APK (medslave-Universal.apk) with a progress bar and hands it to Android's
   installer, which asks the user to confirm. The downloaded file is deleted as soon as the installer has it, and whatever is
   left in the update folder is cleared on the next start. */
class Updater(private val rs: Rs) {
    init {
        cur = this
    }
    companion object {
        var cur: Updater? = null
    }

    /** the installer's answer (InstallReceiver): its screen is up, so the app quits; or it failed, and the popup says why */
    fun answered(st: Int, msg: String?) = h.post {
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            offer = null
            progress = -1f
            status = ""
            rs.activity?.finishAndRemoveTask()
        } else if (st != PackageInstaller.STATUS_SUCCESS) {
            progress = -1f
            status = "The update couldn't be installed" + (msg?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")
        }
    }
    class Offer(val version: String, val url: String, val size: Long)

    var offer by mutableStateOf<Offer?>(null) // a newer release (shows the popup)
    var progress by mutableFloatStateOf(-1f) // -1: not downloading; 0–1 while it downloads
    var status by mutableStateOf("") // a line under the bar: what it's doing, or what went wrong
    private val h = Handler(Looper.getMainLooper())
    private val dir get() = File(rs.ctx.cacheDir, "update")
    private var checked = false

    private fun current(): String = runCatching { rs.ctx.packageManager.getPackageInfo(rs.ctx.packageName, 0).versionName }.getOrNull() ?: "0"

    /** release notes to show after an update: assets/notes/<version>.md for each version since the one that last ran, newest first */
    class Notes(val version: String, val md: String)
    var notes by mutableStateOf<List<Notes>?>(null)

    /** the first start of a new version: its notes (and any skipped versions') pop up once. a fresh install shows none */
    private fun whatsNew() {
        val cur = current()
        val last = rs.store.get(VK)
        if (last == cur) return
        rs.store.set(VK, cur)
        if (last == null && rs.store.firstVisit) return
        val have = runCatching { rs.ctx.assets.list("notes")?.toList() }.getOrNull().orEmpty().filter { it.endsWith(".md") }.map { it.removeSuffix(".md") }
        val l = notesFor(have, last, cur).mapNotNull { v ->
            runCatching { rs.ctx.assets.open("notes/$v.md").bufferedReader().use { it.readText() }.trim() }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { Notes(v, it) }
        }
        if (l.isNotEmpty()) notes = l
    }

    /** once per start: release notes after an update, clear an old download, then look for a newer release */
    fun check() {
        if (checked) return
        checked = true
        whatsNew()
        runCatching { dir.deleteRecursively() }
        look(manual = false)
    }

    /** Settings › Progress, Updates & Help: the status line under the check button ("Checking…", "You have the latest version", …) */
    var lookMsg by mutableStateOf("")
    var checking by mutableStateOf(false)

    /** asks GitHub for the latest release. A newer one is offered in the popup, or, with auto updates on, downloaded and handed to the
     installer at once. manual: the Settings button, which also reports the outcome (an automatic check stays quiet) */
    fun look(manual: Boolean = true) {
        if (checking) return
        checking = true
        if (manual) lookMsg = "Checking…"
        thread {
            val r = runCatching { latest() }
            h.post {
                checking = false
                r.onFailure { if (manual) lookMsg = "Couldn't reach GitHub. Try again" }
                r.onSuccess { o ->
                    if (o == null) {
                        if (manual) lookMsg = "You have the latest version"
                    } else {
                        lookMsg = if (manual) "Version ${o.version} is out" else ""
                        offer = o
                        if (rs.set.autoupdate) update()
                    }
                }
            }
        }
    }

    /** the newer release's APK, or null when this version is the latest. Throws when GitHub can't be read */
    private fun latest(): Offer? {
        val c = URL("https://api.github.com/repos/AnubisNekhet/medslave-mobile/releases/latest").openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 10000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        if (c.responseCode != 200) error("HTTP ${c.responseCode}")
        val j = JSONObject(c.inputStream.use { String(it.readBytes()) })
        val tag = j.optString("tag_name")
        if (tag.isEmpty() || !newerVersion(tag, current())) return null
        val assets = j.optJSONArray("assets") ?: return null
        val all = (0 until assets.length()).map { assets.getJSONObject(it) }.filter { it.optString("name").endsWith(".apk") }
        val a = all.firstOrNull { it.optString("name") == "medslave-Universal.apk" } ?: all.firstOrNull() ?: return null
        return Offer(tag.trimStart('v'), a.getString("browser_download_url"), a.optLong("size"))
    }

    @Volatile private var job = 0 // the download that counts; Later moves it on, and an older one stops and deletes its file

    /** closes the popup; mid-download, that cancels it. not once the APK is on its way to the installer */
    fun later() {
        if (progress >= 1f) return
        job++
        ready = null
        progress = -1f
        status = ""
        offer = null
    }

    /** downloads the APK (with progress), then installs it */
    fun update() {
        val o = offer ?: return
        if (progress >= 0f) return
        if (Build.VERSION.SDK_INT >= 26 && !rs.ctx.packageManager.canRequestPackageInstalls()) {
            /* Android asks once whether medslave may install apps; Update again after allowing it */
            status = "Allow medslave to install updates, then tap Update again"
            runCatching { rs.activity?.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:" + rs.ctx.packageName))) }
            return
        }
        progress = 0f
        status = "Downloading…"
        val mine = ++job
        thread {
            val f = File(dir.apply { mkdirs() }, "medslave-$mine.apk") // its own file: a cancelled download may still be winding down
            val ok = runCatching {
                val c = URL(o.url).openConnection() as HttpURLConnection
                c.connectTimeout = 10000
                c.readTimeout = 20000
                c.instanceFollowRedirects = true
                val total = c.contentLengthLong.takeIf { it > 0 } ?: o.size
                c.inputStream.use { i ->
                    f.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var got = 0L
                        var last = 0L
                        while (job == mine) {
                            val n = i.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            got += n
                            val now = System.currentTimeMillis()
                            if (total > 0 && now - last > 50) {
                                last = now
                                val p = got.toFloat() / total
                                h.post { if (job == mine) progress = p }
                            }
                        }
                    }
                }
                f.length() > 100_000
            }.getOrDefault(false)
            if (job != mine) {
                f.delete()
                return@thread
            }
            if (!ok) {
                f.delete()
                h.post {
                    if (job != mine) return@post
                    progress = -1f
                    status = "The download didn't finish. Try again"
                }
                return@thread
            }
            if (rs.set.sysinstall) {
                h.post {
                    if (job != mine) return@post
                    ready = f
                    if (rs.resumed) openInstaller() else status = "Downloaded"
                }
                return@thread
            }
            h.post {
                progress = 1f
                status = "Installing…"
            }
            val sent = runCatching { install(f) }.isSuccess
            f.delete() // the installer has its own copy now
            h.post {
                if (!sent) {
                    progress = -1f
                    status = "Couldn't start the install. Try again"
                } else {
                    status = "Waiting for the installer…"
                }
            }
        }
    }

    private var ready: File? = null // downloaded, waiting for the app to be on screen: Android blocks opening its installer from the background

    /** Settings › Use the system installer: opens the APK in Android's own install screen, as a file manager would. The file stays until the
     next start (the installer reads it), and the popup closes, so a cancelled install leaves the app as it was. Also run when the app comes back */
    fun openInstaller() {
        val f = ready ?: return
        val a = rs.activity ?: return
        ready = null
        progress = -1f
        val ok = runCatching {
            val uri = androidx.core.content.FileProvider.getUriForFile(rs.ctx, rs.ctx.packageName + ".update", f)
            a.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.isSuccess
        if (ok) {
            status = ""
            offer = null
        } else {
            status = "Couldn't open the installer. Try again"
        }
    }

    /** gives the APK to Android's package installer. it asks the user to confirm (see InstallReceiver), except from Android 12 when
     medslave itself installed the version that's on the phone: then it installs straight away and the app restarts as the new one */
    private fun install(f: File) {
        val pi = rs.ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(rs.ctx.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            f.inputStream().use { i ->
                s.openWrite("medslave", 0, f.length()).use { o ->
                    i.copyTo(o)
                    s.fsync(o)
                }
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val p = PendingIntent.getBroadcast(rs.ctx, id, Intent(rs.ctx, InstallReceiver::class.java), flags)
            s.commit(p.intentSender)
        }
    }
}

/** the installer's answer: it needs the user to confirm, so its screen is shown */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -99)
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = (if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else i.getParcelableExtra(Intent.EXTRA_INTENT)) ?: return
            runCatching { ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        Updater.cur?.answered(st, i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }
}

/** "1.10" > "1.9": the numbers compared one by one (a leading v ignored, a missing part counts as 0) */
internal fun newerVersion(a: String, b: String): Boolean {
    val x = a.trimStart('v').split('.').map { it.toIntOrNull() ?: 0 }
    val y = b.trimStart('v').split('.').map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(x.size, y.size)) {
        val p = x.getOrElse(i) { 0 }
        val q = y.getOrElse(i) { 0 }
        if (p != q) return p > q
    }
    return false
}

/** the versions whose notes to show: newer than last and not newer than cur, newest first. last null (updated from a version from before
 release notes): only cur's */
internal fun notesFor(have: List<String>, last: String?, cur: String): List<String> = have.filter { v -> !newerVersion(v, cur) && if (last == null) !newerVersion(cur, v) else newerVersion(v, last) }
    .sortedWith { a, b ->
        if (newerVersion(a, b)) {
            -1
        } else if (newerVersion(b, a)) {
            1
        } else {
            0
        }
    }
