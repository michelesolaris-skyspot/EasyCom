package com.easycom.app.data

import android.content.Context
import com.easycom.app.R

object FirebaseConfigChecker {
    fun isConfigured(context: Context): Boolean {
        val resId = context.resources.getIdentifier("google_app_id", "string", context.packageName)
        if (resId == 0) return false
        val appId = context.getString(resId)
        return appId.isNotBlank() && !appId.contains("000000000000")
    }
}
