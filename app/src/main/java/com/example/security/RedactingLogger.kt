package com.example.security

import android.util.Log

/**
 * Redacts phone numbers, SIP URIs, and credentials before writing diagnostic logs.
 */
object RedactingLogger {
    @Volatile
    var redactionEnabled: Boolean = true

    private val sipUriRegex = Regex("(sip[s]?:)([^@\\s>]+)(@[^\\s>;]+)", RegexOption.IGNORE_CASE)
    private val phoneRegex = Regex("(\\+?\\d[\\d\\s\\-()]{5,}\\d)")
    private val authHeaderRegex = Regex("(Authorization|Proxy-Authorization|password|secret)\\s*[:=]\\s*[^\\r\\n]+", RegexOption.IGNORE_CASE)

    fun sanitize(message: String): String {
        if (!redactionEnabled) return message
        return message
            .replace(authHeaderRegex) { "${it.groupValues[1]}: [REDACTED]" }
            .replace(sipUriRegex) { match ->
                val user = match.groupValues[2]
                val masked = if (user.length > 2) "${user.take(2)}***" else "***"
                "${match.groupValues[1]}$masked${match.groupValues[3]}"
            }
            .replace(phoneRegex) { match ->
                val digits = match.value.filter { it.isDigit() }
                if (digits.length >= 6) "***${digits.takeLast(4)}" else "***"
            }
    }

    fun d(tag: String, message: String) {
        Log.d(tag, sanitize(message))
    }

    fun i(tag: String, message: String) {
        Log.i(tag, sanitize(message))
    }

    fun w(tag: String, message: String) {
        Log.w(tag, sanitize(message))
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) {
            Log.e(tag, sanitize(message), throwable)
        } else {
            Log.e(tag, sanitize(message))
        }
    }
}
