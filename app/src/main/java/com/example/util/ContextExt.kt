package com.example.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper

/**
 * Safely unwraps any [ContextWrapper] chain (such as configuration/localized contexts)
 * to retrieve the hosting [Activity], or null if not hosted in an Activity.
 */
tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext?.findActivity()
    else -> null
}
