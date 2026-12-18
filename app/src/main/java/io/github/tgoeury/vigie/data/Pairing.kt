package io.github.tgoeury.vigie.data

import java.net.URI
import java.net.URLDecoder

/**
 * Lien d'appairage affiché en QR code par la page web : `vigie://pair?url=…&token=…`.
 * Renvoie null si le texte n'est pas un lien d'appairage valide.
 */
fun parsePairingLink(text: String): Session? {
    val uri = runCatching { URI(text.trim()) }.getOrNull() ?: return null
    if (uri.scheme != "vigie" || uri.host != "pair") return null
    val params = (uri.rawQuery ?: return null)
        .split("&")
        .mapNotNull { part ->
            val index = part.indexOf('=')
            if (index <= 0) null else part.substring(0, index) to URLDecoder.decode(part.substring(index + 1), "UTF-8")
        }
        .toMap()
    val url = params["url"]?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return null
    val token = params["token"]?.takeIf { it.isNotBlank() } ?: return null
    return Session(normalizeBaseUrl(url), token)
}
