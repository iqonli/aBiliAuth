// SPDX-License-Identifier: GPL-3.0-only
package io.github.iqonli.abiliauth.network

import io.github.iqonli.abiliauth.data.CookieRecord
import okhttp3.Cookie
import okhttp3.HttpUrl

fun parseCookieHeader(raw: String): List<CookieRecord> = raw.trim().removePrefix("Cookie:").removePrefix("cookie:")
    .split(';').mapNotNull { item ->
        val p = item.trim().split('=',limit=2)
        if (p.size != 2 || p[0].isBlank()) null else CookieRecord(p[0].trim(),p[1].trim())
    }.also { require(it.isNotEmpty()) { "Cookie 为空" } }

fun cookieHeader(records: List<CookieRecord>, url: HttpUrl): String = records
    .filter { record ->
        val domain = record.domain.removePrefix(".")
        (if (record.hostOnly) url.host == domain else url.host == domain || url.host.endsWith(".$domain")) &&
            (!record.secure || url.isHttps) && (record.expiresAt == null || record.expiresAt > System.currentTimeMillis()) &&
            (url.encodedPath == record.path || (url.encodedPath.startsWith(record.path) && (record.path.endsWith('/') || url.encodedPath.getOrNull(record.path.length) == '/')))
    }.sortedByDescending { it.path.length }.joinToString("; ") { "${it.name}=${it.value}" }

fun mergeCookies(old: List<CookieRecord>, fresh: List<CookieRecord>): List<CookieRecord> {
    val map = old.associateBy { Triple(it.name,it.domain.removePrefix("."),it.path) }.toMutableMap()
    fresh.forEach { map[Triple(it.name,it.domain.removePrefix("."),it.path)] = it }
    return map.values.filter { it.expiresAt == null || it.expiresAt > System.currentTimeMillis() }
}
fun responseCookies(url: HttpUrl, values: List<String>): List<CookieRecord> = values.mapNotNull { raw ->
    Cookie.parse(url,raw)?.let { CookieRecord(it.name,it.value,it.domain,it.path,
        if (it.persistent) it.expiresAt else null,it.secure,it.httpOnly,it.hostOnly) }
}
