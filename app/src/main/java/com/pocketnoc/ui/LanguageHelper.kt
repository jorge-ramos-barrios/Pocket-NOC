package com.pocketnoc.ui

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import com.pocketnoc.model.AppLanguage

fun applyAppLanguage(context: Context, language: AppLanguage) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val manager = context.getSystemService(LocaleManager::class.java)
        val locales = if (language.tag.isNullOrBlank()) {
            LocaleList.getEmptyLocaleList()
        } else {
            LocaleList.forLanguageTags(language.tag)
        }
        manager?.applicationLocales = locales
    }
}
