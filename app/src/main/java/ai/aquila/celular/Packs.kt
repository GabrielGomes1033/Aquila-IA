package ai.aquila.celular

import android.app.DownloadManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** [url] e [sha256] fixos, ou [kiwix] para pegar a versão mais nova. */
class Pack(val id: String, val title: Int, val gigabytes: Double, val url: String? = null, val sha256: String? = null, val kiwix: String? = null, val ending: String = ".zim")

/** O que segura um download que ainda não começou, ou parou no meio. */
enum class Hold { WIFI, HOT, RETRY, QUEUE }

sealed interface PackState {
    data object None : PackState
    data object Starting : PackState
    data class Waiting(val reason: Hold) : PackState
    data class Downloading(val percent: Int) : PackState
    data object Checking : PackState
    /** [reason] é um código: a tela traduz. */
    data class Failed(val reason: String) : PackState
    data class Ready(val date: String) : PackState
}

/** Baixa os arquivos grandes pelo gerenciador do Android, que continua com o app fechado, e só libera depois de conferir. */
class Packs(context: Context, private val http: Http = WebHttp()) {
    private val context = context.applicationContext
    private val store = context.getSharedPreferences("packs", Context.MODE_PRIVATE)
    private val manager = context.getSystemService(DownloadManager::class.java)

    fun file(pack: Pack): File? = store.getString("${pack.id}.file", null)?.let { File(folder(), it) }?.takeIf { it.exists() }

    fun isReady(pack: Pack) = file(pack) != null

    fun date(pack: Pack) = store.getString("${pack.id}.date", "").orEmpty()

    fun state(pack: Pack): PackState {
        if (isReady(pack)) return PackState.Ready(date(pack).split("-").reversed().joinToString("/"))
        working[pack.id]?.let { return it }
        val download = store.getLong("${pack.id}.download", -1)
        if (download < 0) return store.getString("${pack.id}.error", null)?.let { PackState.Failed(it) } ?: PackState.None
        manager.query(DownloadManager.Query().setFilterById(download)).use { c ->
            if (!c.moveToFirst()) return fail(pack, CANCELLED)
            fun number(name: String) = c.getLong(c.getColumnIndexOrThrow(name))
            return when (number(DownloadManager.COLUMN_STATUS).toInt()) {
                DownloadManager.STATUS_SUCCESSFUL -> { check(pack); PackState.Checking }
                DownloadManager.STATUS_FAILED -> fail(pack, number(DownloadManager.COLUMN_REASON).toString())
                DownloadManager.STATUS_RUNNING -> {
                    val total = number(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                    PackState.Downloading(if (total <= 0) 0 else (number(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR) * 100 / total).toInt())
                }
                else -> PackState.Waiting(hold(number(DownloadManager.COLUMN_REASON).toInt(), onWifi(), isHot()))
            }
        }
    }

    /** Rede com internet e sem limite de dados, como os downloads pedem. */
    private fun onWifi(): Boolean {
        val network = context.getSystemService(ConnectivityManager::class.java)
        val now = network.getNetworkCapabilities(network.activeNetwork) ?: return false
        return now.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) && now.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** A partir daqui o Android segura os downloads até o celular esfriar. */
    private fun isHot() = Build.VERSION.SDK_INT >= 29 && context.getSystemService(PowerManager::class.java).currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE

    fun download(pack: Pack) {
        delete(pack)
        if (folder().usableSpace < (pack.gigabytes + 1) * 1_000_000_000) { fail(pack, NO_SPACE); return }
        working[pack.id] = PackState.Starting
        worker.execute {
            try {
                val (url, sha, date) = if (pack.kiwix == null) Triple(pack.url!!, pack.sha256!!, "") else newest(pack.kiwix)
                val request = DownloadManager.Request(Uri.parse(url))
                    .setTitle("AQUILA: ${context.getString(pack.title)}")
                    .setAllowedOverMetered(false)
                    .setDestinationInExternalFilesDir(context, null, "${pack.id}.part")
                // cancelado enquanto preparava
                if (working[pack.id] != PackState.Starting) return@execute
                store.edit().putString("${pack.id}.sha", sha).putString("${pack.id}.date", date)
                    .putLong("${pack.id}.download", manager.enqueue(request)).commit()
            } catch (_: IOException) {
                fail(pack, NO_SITE)
            } finally {
                working.remove(pack.id)
            }
        }
    }

    fun delete(pack: Pack) {
        working.remove(pack.id)
        store.getLong("${pack.id}.download", -1).takeIf { it >= 0 }?.let { manager.remove(it) }
        file(pack)?.delete()
        part(pack).delete()
        store.edit().apply { for (key in listOf("file", "download", "sha", "date", "error")) remove("${pack.id}.$key") }.commit()
    }

    /** Até a 0.11.2 a voz era baixada; agora vem no aplicativo, e a cópia só ocupa espaço. */
    fun dropOldVoice() { if (store.contains("voice.file") || store.contains("voice.download")) delete(Pack("voice", 0, 0.0)) }

    private fun newest(name: String): Triple<String, String, String> {
        val list = http.send(KIWIX, null, null)
        if (list.code != 200) throw IOException()
        val date = Regex(Regex.escape(name) + "_(\\d{4}-\\d{2})\\.zim\"").findAll(list.body).map { it.groupValues[1] }.maxOrNull() ?: throw IOException()
        val url = "$KIWIX${name}_$date.zim"
        val sha = Regex("^[0-9a-f]{64}").find(http.send("$url.sha256", null, null).body.trim())?.value ?: throw IOException()
        return Triple(url, sha, date)
    }

    private fun check(pack: Pack) {
        if (working.putIfAbsent(pack.id, PackState.Checking) != null) return
        worker.execute {
            try {
                val part = part(pack)
                val good = part.exists() && sha256(part) == store.getString("${pack.id}.sha", null)
                if (working[pack.id] != PackState.Checking) return@execute // apagado durante a conferência
                val name = pack.id + pack.ending
                // renomear antes de esquecer o download: assim o Android não apaga o arquivo depois
                if (good && part.renameTo(File(folder(), name))) store.edit().putString("${pack.id}.file", name).remove("${pack.id}.download").commit()
                else { part.delete(); fail(pack, BROKEN) }
            } catch (_: IOException) {
                fail(pack, UNREADABLE)
            } finally {
                working.remove(pack.id)
            }
        }
    }

    private fun fail(pack: Pack, reason: String): PackState {
        store.edit().remove("${pack.id}.download").putString("${pack.id}.error", reason).commit()
        return PackState.Failed(reason)
    }

    private fun folder() = context.getExternalFilesDir(null) ?: context.filesDir
    private fun part(pack: Pack) = File(folder(), "${pack.id}.part")

    companion object {
        /** O Android costuma dizer só "pendente": o motivo sai do estado do celular. */
        fun hold(reason: Int, onWifi: Boolean, hot: Boolean) = when {
            !onWifi -> Hold.WIFI
            hot -> Hold.HOT
            reason == DownloadManager.PAUSED_WAITING_TO_RETRY -> Hold.RETRY
            else -> Hold.QUEUE
        }

        const val CANCELLED = "cancelled"
        const val NO_SPACE = "space"
        const val NO_SITE = "site"
        const val BROKEN = "broken"
        const val UNREADABLE = "unreadable"
        private const val KIWIX = "https://download.kiwix.org/zim/wikipedia/"
        private val working = ConcurrentHashMap<String, PackState>()
        private val worker = Executors.newSingleThreadExecutor()

        val MODEL = Pack(
            "model", R.string.model_name, 2.5,
            "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/c6a1202a829ddd234650c1adaebfa7215c935c8b/gemma-4-E2B-it.litertlm",
            "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415",
            ending = ".litertlm",
        )
        val WIKI_FULL = Pack("wiki_full", R.string.wiki_full, 6.6, kiwix = "wikipedia_pt_all_nopic")
        val WIKI_MINI = Pack("wiki_mini", R.string.wiki_mini, 1.6, kiwix = "wikipedia_pt_all_mini")
        val OFFLINE = listOf(MODEL, WIKI_MINI, WIKI_FULL)

        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(1 shl 20)
                while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
