package com.eli.files

import android.content.Context
import android.content.SharedPreferences
import kotlin.random.Random

class IdManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)

    fun getUserId(): String {
        var id = prefs.getString("user_id", null)
        if (id == null) {
            id = generateUniqueId()
            prefs.edit().putString("user_id", id).apply()
        }
        return id
    }

    private fun generateUniqueId(): String {
        return (100000..999999).random().toString()
    }
}
