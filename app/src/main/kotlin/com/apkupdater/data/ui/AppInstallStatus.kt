package com.apkupdater.data.ui

data class AppInstallStatus(
    val success: Boolean,
    val id: Int,
    val snack: Boolean = true,
    val reason: String? = null,
    val isSignatureConflict: Boolean = false
)
