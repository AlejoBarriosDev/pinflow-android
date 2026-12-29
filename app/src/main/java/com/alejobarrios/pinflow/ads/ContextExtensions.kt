package com.alejobarrios.pinflow.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper

/**
 * Safely unwraps [ContextWrapper] chains to find the hosting [Activity], or null if none exists.
 */
tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
