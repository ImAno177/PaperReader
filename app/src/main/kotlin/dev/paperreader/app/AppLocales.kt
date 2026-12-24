package dev.paperreader.app

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import org.xmlpull.v1.XmlPullParser

private const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"

internal fun Context.withAppLocales(): Context {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return this
    val locales = AppCompatDelegate.getApplicationLocales()
    if (locales.isEmpty) return this
    val configuration = Configuration(resources.configuration).apply {
        setLocales(LocaleList.forLanguageTags(locales.toLanguageTags()))
    }
    return createConfigurationContext(configuration)
}

internal fun Context.currentAppLanguageTag(): String? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val locales = getSystemService(LocaleManager::class.java).applicationLocales
        return if (locales.isEmpty) null else locales[0].toLanguageTag()
    }
    return AppCompatDelegate.getApplicationLocales()[0]?.toLanguageTag()
}

internal fun Context.setAppLanguage(tag: String?) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getSystemService(LocaleManager::class.java).applicationLocales =
            if (tag == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
        return
    }
    AppCompatDelegate.setApplicationLocales(
        if (tag == null) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(tag)
        },
    )
}

internal fun Resources.supportedAppLanguageTags(): List<String> {
    val tags = mutableListOf<String>()
    val parser = getXml(R.xml._generated_res_locale_config)
    try {
        var event = parser.next()
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "locale") {
                parser.getAttributeValue(ANDROID_NAMESPACE, "name")?.let(tags::add)
            }
            event = parser.next()
        }
    } finally {
        parser.close()
    }
    return tags
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
