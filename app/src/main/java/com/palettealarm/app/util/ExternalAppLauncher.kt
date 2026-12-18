package com.palettealarm.app.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/**
 * 外部アプリ（radiko / Spotify）の検出および安全な Intent 起動ヘルパー。
 * Android 11+ のパッケージ可視性は AndroidManifest.xml の <queries> で宣言しています。
 */
object ExternalAppLauncher {

    const val RADIKO_PACKAGE = "jp.radiko.Player"
    const val SPOTIFY_PACKAGE = "com.spotify.music"

    fun isAppInstalled(context: Context, packageName: String): Boolean {
        return runCatching {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }

    /**
     * radiko 公式アプリ (jp.radiko.Player) を外部起動するだけのシンプルな導線。
     * 未インストール時はクラッシュさせず Toast で案内します。
     */
    fun openRadiko(context: Context): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(RADIKO_PACKAGE)
        if (launchIntent == null) {
            showToast(context, "radikoアプリがインストールされていません")
            return false
        }
        return runCatching {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            true
        }.getOrElse {
            showToast(context, "radikoアプリを起動できませんでした")
            false
        }
    }

    /**
     * Spotify 公式アプリ (com.spotify.music) を外部起動します。
     * spotifyUri が指定されていればその曲・プレイリストを直接開きます。
     */
    fun openSpotify(context: Context, spotifyUri: String? = null): Boolean {
        if (!isAppInstalled(context, SPOTIFY_PACKAGE)) {
            showToast(context, "Spotifyアプリがインストールされていません")
            return false
        }
        val cleanUri = spotifyUri?.trim().orEmpty()
        if (cleanUri.isNotBlank()) {
            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(cleanUri)).apply {
                setPackage(SPOTIFY_PACKAGE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val launched = runCatching {
                context.startActivity(viewIntent)
                true
            }.getOrDefault(false)
            if (launched) return true
        }

        val launchIntent = context.packageManager.getLaunchIntentForPackage(SPOTIFY_PACKAGE)
        if (launchIntent == null) {
            showToast(context, "Spotifyアプリを起動できませんでした")
            return false
        }
        return runCatching {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            true
        }.getOrElse {
            showToast(context, "Spotifyアプリを起動できませんでした")
            false
        }
    }

    private fun showToast(context: Context, message: String) {
        val appContext = context.applicationContext
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
        } else {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
            }
        }
    }
}
