package com.flowlink.controller

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Atualização direta pelo GitHub Releases. Consulta a release mais recente,
 * compara com a versão instalada, baixa o APK e chama o instalador do Android.
 */
object UpdateManager {
    private const val REPO = "subsoloundergroundx-sudo/flowlink-etapa1"
    private const val APK_PREFIX = "flowlink-mobile-"
    private val io = Executors.newSingleThreadExecutor()

    @Volatile private var pending: File? = null

    /** Ao voltar ao app, retoma a instalação que aguardava a permissão de fonte desconhecida. */
    fun resumePending(activity: Activity) {
        val file = pending ?: return
        if (Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) return
        install(activity, file)
    }

    private fun toast(activity: Activity, msg: String) {
        activity.runOnUiThread { android.widget.Toast.makeText(activity, msg, android.widget.Toast.LENGTH_LONG).show() }
    }

    fun checkAndPrompt(activity: Activity, installedVersion: String) {
        toast(activity, "Verificando atualização (instalada: $installedVersion)...")
        io.execute {
            try {
                val json = JSONObject(get("https://api.github.com/repos/$REPO/releases/latest"))
                val tag = json.getString("tag_name").removePrefix("v")
                if (tag == installedVersion) {
                    toast(activity, "Já está na versão mais recente ($installedVersion)")
                    return@execute
                }
                val assets = json.getJSONArray("assets")
                var apkUrl: String? = null
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.getString("name").startsWith(APK_PREFIX)) apkUrl = a.getString("browser_download_url")
                }
                val notes = json.optString("body", "").take(400)
                val url = apkUrl
                if (url == null) {
                    toast(activity, "Release $tag sem APK do celular")
                    return@execute
                }
                activity.runOnUiThread {
                    AlertDialog.Builder(activity)
                        .setTitle("Nova versão $tag")
                        .setMessage(notes.ifBlank { "Há uma atualização disponível." })
                        .setPositiveButton("Atualizar") { _, _ -> download(activity, url) }
                        .setNegativeButton("Depois", null)
                        .show()
                }
            } catch (e: Exception) {
                toast(activity, "Erro ao checar atualização: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    private fun download(activity: Activity, url: String) {
        io.execute {
            try {
                val file = File(activity.cacheDir, "update.apk")
                URL(url).openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
                activity.runOnUiThread { install(activity, file) }
            } catch (e: Exception) {
                toast(activity, "Falha ao baixar a atualização: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    private fun install(activity: Activity, file: File) {
        // Android 8+: é preciso permitir "instalar apps desconhecidos" para este app.
        if (Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) {
            pending = file
            toast(activity, "Ative 'Instalar apps desconhecidos' e volte ao FlowLink")
            val settings = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${activity.packageName}"))
            activity.startActivity(settings)
            return
        }
        pending = null
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        activity.startActivity(intent)
    }

    private fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        return conn.inputStream.bufferedReader().use { it.readText() }
    }
}
