package com.example.data.local

import android.content.Context
import android.content.SharedPreferences

/**
 * Durable local session & UI state persistence using SharedPreferences.
 * Uses synchronous commit() on auth transitions so auto-login, active conversation,
 * and draft state survive immediate process termination and app reopens.
 */
class SessionManager(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("shipu_ai_session_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_IS_LOGGED_IN = "is_logged_in"
        private const val KEY_USER_ID = "active_user_id"
        private const val KEY_SESSION_TOKEN = "active_session_token"
        private const val KEY_USER_NAME = "active_user_name"
        private const val KEY_USER_EMAIL = "active_user_email"
        private const val KEY_USER_ROLE = "active_user_role"
        private const val KEY_ACTIVE_CONV_PREFIX = "active_conv_"
        private const val KEY_DRAFT_PROMPT_PREFIX = "draft_prompt_"
    }

    fun saveSession(
        userId: String,
        token: String,
        name: String,
        email: String,
        role: String = "USER"
    ) {
        prefs.edit()
            .putBoolean(KEY_IS_LOGGED_IN, true)
            .putString(KEY_USER_ID, userId)
            .putString(KEY_SESSION_TOKEN, token)
            .putString(KEY_USER_NAME, name)
            .putString(KEY_USER_EMAIL, email)
            .putString(KEY_USER_ROLE, role)
            .commit()
    }

    fun isLoggedIn(): Boolean =
        prefs.getBoolean(KEY_IS_LOGGED_IN, false) || !getActiveUserId().isNullOrBlank()

    fun getActiveUserId(): String? = prefs.getString(KEY_USER_ID, null)
    fun getActiveToken(): String? = prefs.getString(KEY_SESSION_TOKEN, null)
    fun getActiveUserName(): String? = prefs.getString(KEY_USER_NAME, null)
    fun getActiveUserEmail(): String? = prefs.getString(KEY_USER_EMAIL, null)
    fun getActiveUserRole(): String = prefs.getString(KEY_USER_ROLE, "USER") ?: "USER"

    fun saveActiveConversationId(userId: String, conversationId: String?) {
        val editor = prefs.edit()
        if (conversationId.isNullOrBlank()) {
            editor.remove("$KEY_ACTIVE_CONV_PREFIX$userId")
        } else {
            editor.putString("$KEY_ACTIVE_CONV_PREFIX$userId", conversationId)
        }
        editor.apply()
    }

    fun getActiveConversationId(userId: String): String? =
        prefs.getString("$KEY_ACTIVE_CONV_PREFIX$userId", null)

    fun saveDraftPrompt(userId: String, draft: String) {
        val editor = prefs.edit()
        if (draft.isEmpty()) {
            editor.remove("$KEY_DRAFT_PROMPT_PREFIX$userId")
        } else {
            editor.putString("$KEY_DRAFT_PROMPT_PREFIX$userId", draft)
        }
        editor.apply()
    }

    fun getDraftPrompt(userId: String): String =
        prefs.getString("$KEY_DRAFT_PROMPT_PREFIX$userId", "") ?: ""

    fun clearSession() {
        prefs.edit().clear().commit()
    }
}
