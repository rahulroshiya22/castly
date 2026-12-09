package com.ultratv.launcher.models

enum class InputType {
    AV,
    HDMI1,
    HDMI2,
    HDMI3,
    USB,
    COMPONENT
}

data class InputSourceInfo(
    val id: String,
    val name: String,
    val type: InputType,
    val iconRes: Int,
    val intentAction: String?
)
