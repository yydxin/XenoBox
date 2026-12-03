package io.xenobox.android.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import io.nekohasekai.sagernet.database.DataStore
import libcore.Libcore
import moe.matsuri.nb4a.utils.Util
import org.json.JSONObject
import java.io.File

data class RuleAsset(val name: String, val builtIn: Boolean, val installed: Boolean, val version: String?)

class RuleAssetsRepository(private val context: Context) {
    private val directory get() = context.getExternalFilesDir(null) ?: context.filesDir
    private val builtIns = listOf("geoip.db", "geosite.db")
    private val providers = listOf(
        "SagerNet/sing-geoip" to "SagerNet/sing-geosite",
        "soffchen/sing-geoip" to "soffchen/sing-geosite",
        "Chocolate4U/Iran-sing-box-rules" to "Chocolate4U/Iran-sing-box-rules",
        "L11R/antizapret-sing-box-geo" to "L11R/antizapret-sing-box-geo",
    )

    fun list(): List<RuleAsset> {
        val files = directory.list().orEmpty().filter { it.endsWith(".db") && it !in builtIns }.sorted()
        return (builtIns + files).map { name ->
            val installed = File(directory, name).isFile
            RuleAsset(name, name in builtIns, installed, if (installed) version(name) else null)
        }
    }

    fun import(uri: Uri) {
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: error("Missing asset name")
        require(validName(name))
        install(name, "Custom") { incoming ->
            requireNotNull(resolver.openInputStream(uri)).use { source ->
                incoming.outputStream().use { destination ->
                    val buffer = ByteArray(32 * 1024)
                    var total = 0L
                    while (true) {
                        val bytes = source.read(buffer)
                        if (bytes == -1) break
                        total += bytes
                        require(total <= 256L * 1024 * 1024)
                        destination.write(buffer, 0, bytes)
                    }
                    require(total > 0)
                }
            }
        }
    }

    fun remove(name: String) {
        require(validName(name) && name !in builtIns)
        check(File(directory, name).delete())
        versionFile(name).delete()
    }

    suspend fun update(name: String): Boolean {
        val index = builtIns.indexOf(name)
        require(index >= 0)
        val provider = providers.getOrElse(DataStore.rulesProvider) { providers.first() }
        val repository = if (index == 0) provider.first else provider.second
        val client = Libcore.newHttpClient().apply {
            modernTLS()
            keepAlive()
            trySocks5(DataStore.mixedPort)
        }
        try {
            val release = client.newRequest().apply {
                setURL("https://api.github.com/repos/$repository/releases/latest")
            }.execute()
            val json = JSONObject(Util.getStringBox(release.contentString))
            val tag = json.getString("tag_name")
            if (File(directory, name).isFile && tag == version(name)) return false
            val assets = json.getJSONArray("assets")
            val item = (0 until assets.length()).asSequence().map(assets::getJSONObject)
                .first { it.getString("name") == name }
            val url = item.getString("browser_download_url")
            require(url.startsWith("https://github.com/$repository/releases/download/"))
            install(name, tag) { incoming ->
                client.newRequest().apply { setURL(url) }.execute().writeTo(incoming.canonicalPath)
            }
            return true
        } finally {
            client.close()
        }
    }

    private fun install(name: String, version: String, load: (File) -> Unit) {
        val target = File(directory, name)
        val temp = File.createTempFile("rule-", ".tmp", directory)
        try {
            load(temp)
            check(temp.length() > 0 && temp.renameTo(target))
            versionFile(name).writeText(version)
        } finally {
            temp.delete()
        }
    }

    private fun validName(name: String) = name.matches(Regex("[A-Za-z0-9_-]{1,100}\\.db"))
    private fun versionFile(name: String) = File(directory, name.removeSuffix(".db") + ".version.txt")
    private fun version(name: String) = versionFile(name).takeIf(File::isFile)?.readText()?.trim()
}
