package com.shreecast.app.domain.model

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

enum class WifiSecurity {
    WPA,
    WEP,
    NOPASS
}

sealed interface QrScanResult {
    data class WifiConfig(
        val ssid: String,
        val security: WifiSecurity,
        val password: String,
        val hidden: Boolean,
        val raw: String
    ) : QrScanResult

    data class TvPairing(
        val ipAddress: String,
        val port: Int? = null,
        val friendlyName: String? = null,
        val udn: String? = null,
        val manufacturer: String? = null,
        val modelName: String? = null,
        val descriptorUrl: String? = null,
        val raw: String
    ) : QrScanResult

    data class Invalid(
        val reason: String,
        val raw: String
    ) : QrScanResult
}

/**
 * Pure Kotlin QR payload parser (JVM unit-testable with zero Android framework stubs).
 * Supports:
 * - Standard Wi-Fi QR codes: WIFI:T:<WPA|WEP|nopass>;S:<SSID>;P:<PASSWORD>;H:<true|false>;;
 * - ShreeCast pairing URIs: shreecast://pair?ip=192.168.1.50&port=1932&name=LG%20TV&udn=uuid:...
 * - UPnP MediaRenderer descriptor URLs: http(s)://192.168.1.50:1932/MediaRenderer.xml
 * - JSON TV pairing payloads: {"ip":"192.168.1.50","port":1932,"name":"LG TV"}
 * - Bare IPv4 / IPv4:port strings
 */
object QrCodeParser {

    private val IPV4_REGEX = Regex(
        "^(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}$"
    )

    fun parse(rawInput: String): QrScanResult {
        val raw = rawInput.trim()
        if (raw.isEmpty()) {
            return QrScanResult.Invalid("QR code is empty.", raw)
        }

        if (raw.startsWith("WIFI:", ignoreCase = true)) {
            return parseWifiQr(raw)
        }

        if (raw.startsWith("shreecast://", ignoreCase = true)) {
            return parseShreeCastUri(raw)
        }

        if (raw.startsWith("http://", ignoreCase = true) ||
            raw.startsWith("https://", ignoreCase = true)
        ) {
            return parseDescriptorUrl(raw)
        }

        if (raw.startsWith("{") && raw.endsWith("}")) {
            return parseJsonPayload(raw)
        }

        return parseBareIpPort(raw)
    }

    private fun parseWifiQr(raw: String): QrScanResult {
        val body = raw.substring(5)
        val tokens = splitUnescapedSemicolons(body)

        var ssid = ""
        var password = ""
        var security = WifiSecurity.WPA
        var hidden = false

        for (token in tokens) {
            val colonIdx = token.indexOf(':')
            if (colonIdx <= 0) continue
            val key = token.substring(0, colonIdx).uppercase()
            val value = unescapeWifiField(token.substring(colonIdx + 1))
            when (key) {
                "S" -> ssid = value.trim()
                "P" -> password = value
                "T" -> {
                    security = when (value.trim().uppercase()) {
                        "WEP" -> WifiSecurity.WEP
                        "NOPASS", "NONE", "" -> WifiSecurity.NOPASS
                        else -> WifiSecurity.WPA
                    }
                }
                "H" -> hidden = value.trim().equals("true", ignoreCase = true)
            }
        }

        if (ssid.isEmpty()) {
            return QrScanResult.Invalid(
                "Wi-Fi QR code is missing a network name (SSID).",
                raw
            )
        }

        return QrScanResult.WifiConfig(
            ssid = ssid,
            security = security,
            password = password,
            hidden = hidden,
            raw = raw
        )
    }

    private fun parseShreeCastUri(raw: String): QrScanResult {
        return try {
            val uri = URI(raw)
            val params = parseQueryParams(uri.rawQuery)
            val desc = params["desc"] ?: params["descriptorUrl"]
            var ip = params["ip"]?.trim().orEmpty()
            var port = parseValidPort(params["port"])

            if (ip.isEmpty() && !desc.isNullOrBlank()) {
                val descUri = URI(desc)
                ip = descUri.host.orEmpty()
                if (port == null && descUri.port > 0) {
                    port = parseValidPort(descUri.port.toString())
                }
            }

            if (!IPV4_REGEX.matches(ip)) {
                return QrScanResult.Invalid(
                    "ShreeCast pairing QR does not contain a valid TV IPv4 address.",
                    raw
                )
            }

            QrScanResult.TvPairing(
                ipAddress = ip,
                port = port,
                friendlyName = params["name"]?.trim()?.takeIf { it.isNotEmpty() },
                udn = params["udn"]?.trim()?.takeIf { it.isNotEmpty() },
                manufacturer = params["manufacturer"]?.trim()?.takeIf { it.isNotEmpty() },
                modelName = params["model"]?.trim()?.takeIf { it.isNotEmpty() },
                descriptorUrl = desc?.takeIf { it.isNotBlank() },
                raw = raw
            )
        } catch (_: Exception) {
            QrScanResult.Invalid("Could not parse ShreeCast TV pairing URI.", raw)
        }
    }

    private fun parseDescriptorUrl(raw: String): QrScanResult {
        return try {
            val uri = URI(raw)
            val host = uri.host?.trim().orEmpty()
            if (host.isEmpty()) {
                return QrScanResult.Invalid("Descriptor URL is missing a host address.", raw)
            }
            val port = if (uri.port > 0) parseValidPort(uri.port.toString()) else null
            QrScanResult.TvPairing(
                ipAddress = host,
                port = port,
                descriptorUrl = raw,
                raw = raw
            )
        } catch (_: Exception) {
            QrScanResult.Invalid("Invalid TV descriptor URL in QR code.", raw)
        }
    }

    private fun parseJsonPayload(raw: String): QrScanResult {
        val desc = extractJsonString(raw, "descriptorUrl") ?: extractJsonString(raw, "desc")
        var ip = (extractJsonString(raw, "ip") ?: extractJsonString(raw, "ipAddress"))?.trim().orEmpty()
        var port = extractJsonPort(raw, "port")

        if (ip.isEmpty() && !desc.isNullOrBlank()) {
            try {
                val descUri = URI(desc)
                ip = descUri.host.orEmpty()
                if (port == null && descUri.port > 0) {
                    port = parseValidPort(descUri.port.toString())
                }
            } catch (_: Exception) {
                return QrScanResult.Invalid("Invalid descriptorUrl in JSON QR code.", raw)
            }
        }

        if (!IPV4_REGEX.matches(ip)) {
            return QrScanResult.Invalid(
                "JSON TV pairing QR is missing a valid IPv4 address.",
                raw
            )
        }

        val name = (extractJsonString(raw, "name") ?: extractJsonString(raw, "friendlyName"))
            ?.trim()?.takeIf { it.isNotEmpty() }

        return QrScanResult.TvPairing(
            ipAddress = ip,
            port = port,
            friendlyName = name,
            udn = extractJsonString(raw, "udn")?.trim()?.takeIf { it.isNotEmpty() },
            manufacturer = extractJsonString(raw, "manufacturer")?.trim()?.takeIf { it.isNotEmpty() },
            modelName = extractJsonString(raw, "modelName")?.trim()?.takeIf { it.isNotEmpty() },
            descriptorUrl = desc?.takeIf { it.isNotBlank() },
            raw = raw
        )
    }

    private fun parseBareIpPort(raw: String): QrScanResult {
        val colonIdx = raw.lastIndexOf(':')
        if (colonIdx > 0) {
            val ip = raw.substring(0, colonIdx)
            val port = parseValidPort(raw.substring(colonIdx + 1))
            if (IPV4_REGEX.matches(ip) && port != null) {
                return QrScanResult.TvPairing(
                    ipAddress = ip,
                    port = port,
                    raw = raw
                )
            }
        } else if (IPV4_REGEX.matches(raw)) {
            return QrScanResult.TvPairing(
                ipAddress = raw,
                raw = raw
            )
        }

        return QrScanResult.Invalid(
            "Unsupported QR code. Scan a Wi-Fi QR (WIFI:...) or a TV pairing QR.",
            raw
        )
    }

    private fun splitUnescapedSemicolons(input: String): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '\\' && i + 1 < input.length) {
                current.append(ch).append(input[i + 1])
                i += 2
            } else if (ch == ';') {
                if (current.isNotEmpty()) {
                    parts.add(current.toString())
                    current.setLength(0)
                }
                i++
            } else {
                current.append(ch)
                i++
            }
        }
        if (current.isNotEmpty()) {
            parts.add(current.toString())
        }
        return parts
    }

    private fun unescapeWifiField(value: String): String {
        val out = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) {
                out.append(value[i + 1])
                i += 2
            } else {
                out.append(ch)
                i++
            }
        }
        return out.toString()
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrEmpty()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val idx = pair.indexOf('=')
            val key = if (idx >= 0) pair.substring(0, idx) else pair
            val rawVal = if (idx >= 0) pair.substring(idx + 1) else ""
            val decodedKey = URLDecoder.decode(key, StandardCharsets.UTF_8.name())
            val decodedVal = URLDecoder.decode(rawVal, StandardCharsets.UTF_8.name())
            result[decodedKey] = decodedVal
        }
        return result
    }

    private fun parseValidPort(raw: String?): Int? {
        val num = raw?.trim()?.toIntOrNull() ?: return null
        return if (num in 1..65535) num else null
    }

    private fun extractJsonString(json: String, key: String): String? {
        val pattern = Regex(""""${Regex.escape(key)}"\s*:\s*"((?:\\.|[^"\\])*)"""")
        val match = pattern.find(json) ?: return null
        return match.groupValues[1]
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
            .replace("\\/", "/")
    }

    private fun extractJsonPort(json: String, key: String): Int? {
        val numPattern = Regex(""""${Regex.escape(key)}"\s*:\s*"?(\d{1,5})"?""")
        val match = numPattern.find(json) ?: return null
        return parseValidPort(match.groupValues[1])
    }
}
