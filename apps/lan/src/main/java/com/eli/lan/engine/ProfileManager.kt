package com.eli.lan.engine

import android.webkit.WebView
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

object ProfileManager {
    const val INCOGNITO_PROFILE_NAME = "lan_incognito_profile"

    fun configureProfile(webView: WebView, isIncognito: Boolean) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            val profileStore = ProfileStore.getInstance()
            if (isIncognito) {
                profileStore.getOrCreateProfile(INCOGNITO_PROFILE_NAME)
                WebViewCompat.setProfile(webView, INCOGNITO_PROFILE_NAME)
            } else {
                WebViewCompat.setProfile(webView, Profile.DEFAULT_PROFILE_NAME)
            }
        }
    }

    fun clearIncognitoData() {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            val profileStore = ProfileStore.getInstance()
            val incognitoProfile = profileStore.getProfile(INCOGNITO_PROFILE_NAME)
            if (incognitoProfile != null) {
                incognitoProfile.cookieManager.removeAllCookies(null)
                incognitoProfile.webStorage.deleteAllData()
                incognitoProfile.geolocationPermissions.clearAll()
                try {
                    profileStore.deleteProfile(INCOGNITO_PROFILE_NAME)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }
}
