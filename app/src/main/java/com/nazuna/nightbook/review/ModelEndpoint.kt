package com.nazuna.nightbook.review

import okhttp3.HttpUrl
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal fun modelServiceUrl(baseUrl: String, resource: String): HttpUrl {
    val url = baseUrl.toHttpUrlOrNull() ?: throw IllegalArgumentException("Invalid model endpoint")
    require(url.isHttps && url.username.isEmpty() && url.password.isEmpty() &&
        url.query == null && url.fragment == null)
    return url.newBuilder().encodedPath(url.encodedPath.trimEnd('/') + "/" + resource).build()
}

internal fun modelRequest(baseUrl: String, apiKey: String, resource: String): Request.Builder =
    Request.Builder().url(modelServiceUrl(baseUrl, resource))
        .header("Authorization", "Bearer ${apiKey.trim()}")
        .header("Accept", "application/json")

internal fun deepSeekBalanceRequest(baseUrl: String, apiKey: String): Request? =
    if (!isDeepSeekEndpoint(baseUrl) || apiKey.isBlank()) null
    else modelRequest("https://api.deepseek.com", apiKey, "user/balance").get().build()

internal fun isDeepSeekEndpoint(baseUrl: String): Boolean {
    val url = baseUrl.toHttpUrlOrNull() ?: return false
    return url.isHttps && url.host == "api.deepseek.com" && url.port == 443 &&
        url.username.isEmpty() && url.password.isEmpty() && url.query == null && url.fragment == null &&
        url.encodedPath.trimEnd('/') in setOf("", "/v1")
}
