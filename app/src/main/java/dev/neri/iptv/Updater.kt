package dev.neri.iptv

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

const val UPDATE_URL = "https://telvo.nerifilho.com.br/iptv.apk"

data class UpdateInfo(val code: Long, val name: String, val sha256: String)

sealed interface UpdateState {
    val info: UpdateInfo
    data class Available(override val info: UpdateInfo) : UpdateState
    data class Downloading(override val info: UpdateInfo, val percent: Int) : UpdateState
    data class Failed(override val info: UpdateInfo) : UpdateState
}

/**
 * Atualização pelo próprio app. A versão publicada vem nos metadados do APK no S3
 * (x-amz-meta-*, gravados pelo publicar.sh), então basta um HEAD para saber se há versão nova.
 * O Android só aceita a instalação se a assinatura for a mesma do app instalado.
 */
class Updater(private val context: Context, private val url: String = UPDATE_URL) {
    private val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
    private val installedCode = PackageInfoCompat.getLongVersionCode(packageInfo)
    val installedName: String = packageInfo.versionName.orEmpty()

    // Versão mais nova que a instalada, ou null.
    fun check(): UpdateInfo? {
        val conn = connect("HEAD")
        try {
            val code = conn.getHeaderField("x-amz-meta-version-code")?.toLongOrNull() ?: return null
            val name = conn.getHeaderField("x-amz-meta-version-name") ?: return null
            val sha = conn.getHeaderField("x-amz-meta-sha256")?.lowercase() ?: return null
            return UpdateInfo(code, name, sha).takeIf { code > installedCode }
        } finally {
            conn.disconnect()
        }
    }

    // Baixa e confere o SHA-256. Reaproveita o arquivo se ele já tiver sido baixado inteiro.
    fun download(info: UpdateInfo, onProgress: (Int) -> Unit): File {
        val dir = File(context.cacheDir, "atualizacao").apply { mkdirs() }
        val file = File(dir, "telvo-${info.code}.apk")
        if (file.exists() && sha256(file) == info.sha256) return file
        dir.listFiles()?.forEach { it.delete() }
        val part = File(dir, "telvo.part")
        val conn = connect("GET")
        try {
            val total = conn.contentLengthLong
            var read = 0L
            conn.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        read += n
                        if (total > 0) onProgress((read * 100 / total).toInt())
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        if (sha256(part) != info.sha256) {
            part.delete()
            error("o arquivo baixado veio incompleto")
        }
        check(part.renameTo(file)) { "não consegui salvar o arquivo" }
        return file
    }

    // Abre a tela de instalação da TV. Na primeira vez, é ela que pede a permissão para o Telvo instalar apps.
    fun install(file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.arquivos", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }

    private fun connect(method: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        val code = conn.responseCode
        if (code != 200) {
            conn.disconnect()
            error("o servidor respondeu HTTP $code")
        }
        return conn
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
