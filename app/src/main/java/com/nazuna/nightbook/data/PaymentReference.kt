package com.nazuna.nightbook.data

import java.security.MessageDigest

internal fun paymentReferenceKey(channel: String, raw: String?): String? {
    val reference = raw?.trim()?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{12,64}")) } ?: return null
    if (channel.isBlank()) return null
    val digest = MessageDigest.getInstance("SHA-256").digest("$channel:$reference".toByteArray())
    return "payment:" + digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
