package com.ultratv.launcher.utils

import com.ultratv.launcher.R
import com.ultratv.launcher.models.SettingItem

object Constants {

    const val APP_NAME = "TV Launcher"
    const val DEVELOPER_NAME = "Rahul OP"
    const val APPLICATION_ID = "com.rahulop.tvlauncher"

    const val WEB_SERVER_PORT = 8899
    const val WEBSOCKET_PORT = 8900

    const val PREFS_NAME = "ultratv_prefs"
    const val KEY_FAVORITES = "favorites"
    const val KEY_WALLPAPER = "wallpaper_path"
    const val KEY_THEME = "theme_mode"

    // Local broadcast actions
    const val ACTION_APPS_CHANGED = "com.ultratv.launcher.APPS_CHANGED"
    const val ACTION_PHONE_CONTROL = "com.ultratv.launcher.PHONE_CONTROL"
    const val EXTRA_CONTROL_COMMAND = "command"
    const val EXTRA_CONTROL_PAYLOAD = "payload"

    // WebSocket command types for phone remote control
    const val WS_CMD_KEY = "key"
    const val WS_CMD_KEY_EVENT = "key_event"
    const val WS_CMD_TEXT = "text"
    const val WS_CMD_VOLUME = "volume"
    const val WS_CMD_LAUNCH_APP = "launch_app"
    const val WS_CMD_KILL_APP = "kill_app"
    const val WS_CMD_CLEAN_RAM = "clean_ram"
    const val WS_CMD_GET_APPS = "get_apps"
    const val WS_CMD_GET_STATUS = "get_status"
    const val WS_CMD_SCREENSHOT = "screenshot"
    const val WS_CMD_SWITCH_INPUT = "switch_input"
    const val WS_CMD_OPEN_URL = "open_url"
    const val WS_CMD_MOUSE_MOVE = "mouse_move"
    const val WS_CMD_MOUSE_CLICK = "mouse_click"
    const val WS_CMD_HOME = "home"
    const val WS_CMD_BACK = "back"
    const val WS_CMD_POWER = "power"
    const val WS_CMD_MEDIA = "media"
    const val WS_CMD_PING = "ping"
    const val WS_CMD_PONG = "pong"

    /** All hidden / system settings intent actions exposed in the Settings Explorer. */
    val HIDDEN_SETTINGS: List<SettingItem> = listOf(
        // ---- Network ----
        SettingItem(
            title = "Wi-Fi Settings",
            description = "Connect to wireless networks",
            intentAction = "android.settings.WIFI_SETTINGS",
            iconRes = R.drawable.ic_settings,
            category = "Network"
        ),
        SettingItem(
            title = "Ethernet Settings",
            description = "Configure wired network",
            intentAction = "android.settings.ETHERNET_SETTINGS",
            iconRes = R.drawable.ic_settings,
            category = "Network"
        ),
        SettingItem(
            title = "Bluetooth Settings",
            description = "Pair and manage Bluetooth devices",
            intentAction = "android.settings.BLUETOOTH_SETTINGS",
            iconRes = R.drawable.ic_settings,
            category = "Network"
        ),
        SettingItem(
            title = "Airplane Mode",
            description = "Toggle airplane mode",
            intentAction = "android.settings.AIRPLANE_MODE_SETTINGS",
            iconRes = R.drawable.ic_settings,
            category = "Network"
        ),

        // ---- Display ----
        SettingItem(
            title = "Display Settings",
            description = "Resolution, density and font size",
            intentAction = "android.settings.DISPLAY_SETTINGS",
            iconRes = R.drawable.ic_settings,
            category = "Display"
        ),
        SettingItem(
            title = "Sound Settings",
            description = "Volume, ringtone and notification sounds",
            intentAction = "android.settings.SOUND_SETTINGS",
            iconRes = R.drawable.ic_settings,
            category = "Display"
        ),

        // ---- Apps ----
        SettingItem(
            title = "Application Settings",
            description = "Manage installed applications",
            intentAction = "android.settings.APPLICATION_SETTINGS",
            iconRes = R.drawable.ic_apps,
            category = "Apps"
        ),
        SettingItem(
            title = "App Details",
            description = "Manage app permissions and storage",
            intentAction = "android.settings.APPLICATION_DEVELOPMENT_SETTINGS",
            iconRes = R.drawable.ic_apps,
            category = "Apps"
        ),
        SettingItem(
            title = "Default Apps",
            description = "Choose default launcher, browser etc.",
            intentAction = "android.settings.MANAGE_DEFAULT_APPS_SETTINGS",
            iconRes = R.drawable.ic_apps,
            category = "Apps"
        ),

        // ---- Storage & Memory ----
        SettingItem(
            title = "Storage Settings",
            description = "Internal storage and USB drives",
            intentAction = "android.settings.INTERNAL_STORAGE_SETTINGS",
            iconRes = R.drawable.ic_storage,
            category = "Storage"
        ),
        SettingItem(
            title = "Memory Settings",
            description = "RAM usage by apps",
            intentAction = "android.settings.MEMORY_CARD_SETTINGS",
            iconRes = R.drawable.ic_ram,
            category = "Storage"
        ),

        // ---- Security ----
        SettingItem(
            title = "Security Settings",
            description = "Screen lock, encryption and credentials",
            intentAction = "android.settings.SECURITY_SETTINGS",
            iconRes = R.drawable.ic_settings,
            category = "Security"
        ),
        SettingItem(
            title = "Unknown Sources",
            description = "Allow installing from unknown sources",
            intentAction = "android.settings.MANAGE_UNKNOWN_APP_SOURCES",
            iconRes = R.drawable.ic_settings,
            category = "Security"
        ),

        // ---- System ----
        SettingItem(
            title = "Date & Time",
            description = "Set date, time and timezone",
            intentAction = "android.settings.DATE_SETTINGS",
            iconRes = R.drawable.ic_settings,
            category = "System"
        ),
        SettingItem(
            title = "Language & Input",
            description = "Language, keyboard and input methods",
            intentAction = "android.settings.INPUT_METHOD_SETTINGS",
            iconRes = R.drawable.ic_keyboard,
            category = "System"
        ),
        SettingItem(
            title = "Accessibility",
            description = "Accessibility services and display",
            intentAction = "android.settings.ACCESSIBILITY_SETTINGS",
            iconRes = R.drawable.ic_settings,
            category = "System"
        ),
        SettingItem(
            title = "Developer Options",
            description = "ADB, debug and advanced settings",
            intentAction = "android.settings.APPLICATION_DEVELOPMENT_SETTINGS",
            iconRes = R.drawable.ic_settings,
            category = "System"
        ),
        SettingItem(
            title = "Device Info",
            description = "Model, Android version and build number",
            intentAction = "android.settings.DEVICE_INFO_SETTINGS",
            iconRes = R.drawable.ic_info,
            category = "System"
        ),
        SettingItem(
            title = "Factory Reset",
            description = "Erase all data and reset device",
            intentAction = "android.settings.PRIVACY_SETTINGS",
            iconRes = R.drawable.ic_settings,
            category = "System"
        )
    )
}
