package com.example.share

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.R
import com.example.auth.findActivity
import com.example.data.model.PortalType

object ShareHelper {

    private val ALLOWED_HOSTS = setOf(
        "walkerentnet.com",
        "www.walkerentnet.com",
        "walkerentnet.blog",
        "www.walkerentnet.blog",
    )

    fun shareWalkerPage(
        context: Context,
        title: String?,
        url: String?,
    ) {
        val safeUrl = url?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
            ?: PortalType.MAIN_SITE.url
        val safeTitle = title?.takeIf { it.isNotBlank() } ?: context.getString(R.string.app_name)
        val shareText = "$safeTitle\n$safeUrl"
        launchShareChooser(
            context = context,
            subject = safeTitle,
            text = shareText,
        )
    }

    fun shareWalkerApp(context: Context) {
        val shareText = "Check out WalkerEntNet:\n" +
            "${PortalType.MAIN_SITE.url}\n" +
            PortalType.BLOG_SITE.url
        launchShareChooser(
            context = context,
            subject = context.getString(R.string.app_name),
            text = shareText,
        )
    }

    fun parseAllowedWalkerUrl(rawUrl: String?): Pair<PortalType, String>? {
        if (rawUrl.isNullOrBlank()) return null
        val uri = runCatching { Uri.parse(rawUrl.trim()) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        val host = uri.host?.lowercase() ?: return null
        if (host !in ALLOWED_HOSTS) return null
        val portal = if (host.endsWith("walkerentnet.blog")) {
            PortalType.BLOG_SITE
        } else {
            PortalType.MAIN_SITE
        }
        return portal to uri.toString()
    }

    private fun launchShareChooser(
        context: Context,
        subject: String,
        text: String,
    ) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(
            sendIntent,
            context.getString(R.string.share_chooser_title),
        )
        val activity: Activity? = context.findActivity()
        if (activity != null) {
            activity.startActivity(chooser)
        } else {
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
        }
    }
}
