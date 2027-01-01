package com.example.ui

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.example.R

object I18n {
    fun applyLanguage(lang: String) {
        val tag = if (lang == "en") "en" else "vi"
        val locales = LocaleListCompat.forLanguageTags(tag)
        if (AppCompatDelegate.getApplicationLocales().toLanguageTags() != locales.toLanguageTags()) {
            AppCompatDelegate.setApplicationLocales(locales)
        }
    }

    fun localizeDeviceType(context: Context, canonical: String): String {
        return when (canonical) {
            "Router / Gateway" -> context.getString(R.string.dtype_router_gateway)
            "Router / Gateway (Wi-Fi)" -> context.getString(R.string.dtype_router_wifi)
            "Router / Gateway (Optical Modem)" -> context.getString(R.string.dtype_router_modem)
            "Access Point / Router" -> context.getString(R.string.dtype_ap_router)
            "Camera / NVR" -> context.getString(R.string.dtype_camera)
            "NAS Storage" -> context.getString(R.string.dtype_nas)
            "Network Printer" -> context.getString(R.string.dtype_printer)
            "Windows PC / Server" -> context.getString(R.string.dtype_windows_pc)
            "Windows PC / Laptop" -> context.getString(R.string.dtype_windows_laptop)
            "Laptop / PC" -> context.getString(R.string.dtype_laptop_pc)
            "Mac Computer" -> context.getString(R.string.dtype_mac)
            "Phone (iPhone)" -> context.getString(R.string.dtype_iphone)
            "Tablet (iPad)" -> context.getString(R.string.dtype_ipad)
            "Apple Device" -> context.getString(R.string.dtype_apple)
            "Android Phone / Tablet" -> context.getString(R.string.dtype_android_phone)
            "Android Tablet" -> context.getString(R.string.dtype_android_tablet)
            "Smart TV" -> context.getString(R.string.dtype_smart_tv)
            "Smart TV / Media" -> context.getString(R.string.dtype_smart_tv_media)
            "Smart TV / Cast" -> context.getString(R.string.dtype_smart_tv_cast)
            "IoT Device" -> context.getString(R.string.dtype_iot)
            "Linux / Server" -> context.getString(R.string.dtype_linux_server)
            else -> if (canonical.isBlank()) context.getString(R.string.dtype_network_device) else canonical
        }
    }
}
