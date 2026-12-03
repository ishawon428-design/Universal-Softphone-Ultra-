package com.example.ui.navigation

import kotlinx.serialization.Serializable

sealed interface SoftphoneRoute {
    @Serializable data object Home : SoftphoneRoute
    @Serializable data object Contacts : SoftphoneRoute
    @Serializable data object Dialer : SoftphoneRoute
    @Serializable data object Recents : SoftphoneRoute
    @Serializable data object Profile : SoftphoneRoute
    @Serializable data object ActiveCall : SoftphoneRoute
    @Serializable data object SipAccounts : SoftphoneRoute
    @Serializable data object NetworkDashboard : SoftphoneRoute
    @Serializable data object CallStatistics : SoftphoneRoute
    @Serializable data object Settings : SoftphoneRoute
    @Serializable data object PrivacySecurity : SoftphoneRoute
    @Serializable data object BackupRestore : SoftphoneRoute
}

enum class BottomNavTab(val label: String) {
    HOME("Home"),
    CONTACTS("Contacts"),
    DIALER("Dialer"),
    RECENTS("Recents"),
    PROFILE("Profile")
}
