package com.example.call

import java.util.concurrent.ConcurrentHashMap

/**
 * Process-wide record of the chats the user currently has a call screen open for.
 * - A push for a chat the user is already in must not ring a second time.
 * - Accepting from the notification / lock screen is remembered so the call screen
 *   answers automatically instead of asking Accept/Reject a second time.
 */
object ActiveCalls {
    private val activeChats = ConcurrentHashMap<String, Boolean>()
    private val autoAccept = ConcurrentHashMap<String, Long>()

    fun enter(chatId: String) {
        if (chatId.isNotBlank()) activeChats[chatId] = true
    }

    fun leave(chatId: String) {
        activeChats.remove(chatId)
    }

    fun isActive(chatId: String): Boolean = activeChats.containsKey(chatId)

    fun markAutoAccept(chatId: String) {
        if (chatId.isNotBlank()) autoAccept[chatId] = System.currentTimeMillis() + 30_000L
    }

    /** True once, and only if the user accepted from outside the app within the last 30 seconds. */
    fun consumeAutoAccept(chatId: String): Boolean {
        val expiresAt = autoAccept.remove(chatId) ?: return false
        return expiresAt >= System.currentTimeMillis()
    }
}
