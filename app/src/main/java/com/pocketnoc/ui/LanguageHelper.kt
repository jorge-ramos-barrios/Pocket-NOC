package com.pocketnoc.ui

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import com.pocketnoc.model.AppLanguage
import java.util.Locale

private const val LANG_PREFS_NAME = "pocket_noc_prefs"
private const val KEY_APP_LANGUAGE = "app_language_v1"

fun getSavedAppLanguage(context: Context): AppLanguage {
    val prefs = context.getSharedPreferences(LANG_PREFS_NAME, Context.MODE_PRIVATE)
    val saved = prefs.getString(KEY_APP_LANGUAGE, AppLanguage.EN.name)
    return runCatching { AppLanguage.valueOf(saved ?: AppLanguage.EN.name) }
        .getOrDefault(AppLanguage.EN)
}

fun saveAppLanguage(context: Context, language: AppLanguage) {
    val prefs = context.getSharedPreferences(LANG_PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putString(KEY_APP_LANGUAGE, language.name).apply()
}

fun applyAppLanguage(context: Context, language: AppLanguage, recreateIfNeeded: Boolean = true) {
    val previous = getSavedAppLanguage(context)
    saveAppLanguage(context, language)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val manager = context.getSystemService(LocaleManager::class.java) ?: return
        val targetTag = language.tag ?: ""
        val currentTag = manager.applicationLocales.toLanguageTags()
        if (currentTag != targetTag) {
            val locales = if (targetTag.isBlank()) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(targetTag)
            }
            manager.applicationLocales = locales
        }
    } else if (recreateIfNeeded && previous != language) {
        (context as? Activity)?.recreate()
    }
}

fun syncSavedAppLanguage(context: Context) {
    applyAppLanguage(context, getSavedAppLanguage(context), recreateIfNeeded = false)
}

fun wrapLanguageContext(base: Context): Context {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        return base
    }
    val tag = getSavedAppLanguage(base).tag ?: return base
    val locale = Locale.forLanguageTag(tag)
    Locale.setDefault(locale)
    val config = Configuration(base.resources.configuration)
    config.setLocale(locale)
    return base.createConfigurationContext(config)
}

fun getAppVersionLabel(context: Context): String {
    return runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        val versionName = info.versionName ?: "1.0"
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        "v$versionName (Build $versionCode)"
    }.getOrDefault("v1.0")
}
