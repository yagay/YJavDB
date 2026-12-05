package com.yagay.yjavdb

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.view.ContextThemeWrapper
import android.webkit.WebSettings
import android.webkit.WebView

/**
 * Web content is kept in a light-themed context independently of the Compose
 * color scheme. Disable platform Force Dark as well as WebView darkening.
 */
@Suppress("DEPRECATION")
internal fun createLightWebView(context: Context): WebView {
    val configuration = Configuration(context.resources.configuration).apply {
        uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_NO
    }
    val lightContext = ContextThemeWrapper(
        context.createConfigurationContext(configuration), R.style.Theme_YJavDB
    )
    return WebView(lightContext).apply {
        setBackgroundColor(Color.WHITE)
        if (Build.VERSION.SDK_INT >= 29) {
            isForceDarkAllowed = false
            if (Build.VERSION.SDK_INT < 33) {
                settings.forceDark = WebSettings.FORCE_DARK_OFF
            }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            settings.setAlgorithmicDarkeningAllowed(false)
        }
    }
}
