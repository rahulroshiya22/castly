package com.ultratv.launcher.models

data class SettingItem(
    val title: String,
    val description: String,
    val intentAction: String,
    val iconRes: Int,
    val category: String
)
