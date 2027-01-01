package org.calamares.miga.data.ai

import kotlinx.coroutines.Dispatchers
import org.calamares.miga.ui.common.showNotice
import org.calamares.miga.data.local.SmallPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.calamares.miga.L10n
import org.calamares.miga.R
import org.calamares.miga.data.support.AppDispatchers
import kotlin.io.encoding.Base64
import org.calamares.miga.appServices
import org.calamares.miga.data.io.IOException
import org.calamares.miga.data.io.secureRandom
import org.calamares.miga.data.io.urlDecode
import org.calamares.miga.data.io.urlEncode
import org.calamares.miga.sha256Hex
import kotlinx.coroutines.withContext

/**
 * "Connect with OpenRouter": instead of copying a key, the user logs in to OpenRouter in the
 * browser and authorises Miga, which gets a key of its own (OAuth PKCE, see
 * https://openrouter.ai/docs/use-cases/oauth-pkce).
 *
 * OpenRouter only redirects to https or localhost, so its callback is a page of the Miga website
 * that hands the code back to the app as `miga://openrouter?code=...&state=...` (see [open]),
 * and also shows it to paste by hand ([connectWithCode]). The code is worthless without the
 * verifier, which never leaves the app. Verifier and state survive the app being closed while the
 * browser is open.
 */
object OpenRouterConnect {
    const val CALLBACK_URL = "https://miga.calamares.org/openrouter/"
    private const val AUTH_URL = "https://openrouter.ai/auth"
    private const val KEYS_URL = "https://openrouter.ai/api/v1/auth/keys"
    private const val RETURN_URL = "miga://openrouter"
    private const val KEY_VERIFIER = "verifier"
    private const val KEY_STATE = "state"
    private const val TIMEOUT_MILLIS = 30_000

    sealed interface Status {
        data object Idle : Status
        data object Connecting : Status
        data object Connected : Status
        data class Failed(val reason: String) : Status
    }

    private val _status = MutableStateFlow<Status>(Status.Idle)
    val status: StateFlow<Status> = _status

    private val scope = CoroutineScope(SupervisorJob() + AppDispatchers.io)
    private val prefs = SmallPrefs("openrouter_connect")

    /** Page where the user authorises Miga; a new verifier and state are kept for the answer. */
    fun authorizationUrl(): String {
        val verifier = randomToken(48)
        val state = randomToken(16)
        prefs.put(KEY_VERIFIER, verifier)
        prefs.put(KEY_STATE, state)
        _status.value = Status.Idle
        return AUTH_URL + "?callback_url=" + urlEncode(CALLBACK_URL) +
            "&code_challenge=" + codeChallenge(verifier) + "&code_challenge_method=S256&key_label=Miga&state=" + state
    }

    /** Handles `miga://openrouter?code=...`; true when [link] was that one. */
    fun open(link: String?): Boolean {
        if (link == null || link.substringBefore('?').removeSuffix("/") != RETURN_URL) return false
        val answer = link.substringAfter('?', "").substringBefore('#').split('&').associate { it.substringBefore('=') to urlDecode(it.substringAfter('=', "")) }
        val code = answer["code"]
        val state = answer["state"]
        when {
            code.isNullOrBlank() -> _status.value = Status.Failed(L10n.str(R.string.openrouter_connect_denied))
            // A link this app did not start (or an old one): not used.
            state != null && state != prefs.string(KEY_STATE) -> _status.value = Status.Failed(L10n.str(R.string.openrouter_connect_expired))
            else -> connectWithCode(code)
        }
        return true
    }

    /** Exchanges a code (from the link or pasted by the user) for a key and saves it. */
    fun connectWithCode(code: String) {
        val verifier = prefs.string(KEY_VERIFIER)
        if (verifier == null) {
            _status.value = Status.Failed(L10n.str(R.string.openrouter_connect_expired))
            return
        }
        _status.value = Status.Connecting
        scope.launch {
            val status = when (val result = exchange(code.trim(), verifier)) {
                is Exchange.Key -> {
                    val settings = appServices.settingsRepository
                    settings.setApiKey(AiProvider.OPENROUTER, result.key)
                    settings.setProviderEnabled(AiProvider.OPENROUTER, true)
                    prefs.remove(KEY_VERIFIER)
                    prefs.remove(KEY_STATE)
                    Status.Connected
                }
                is Exchange.Error -> Status.Failed(result.reason)
            }
            _status.value = status
            // The app may have opened on another screen: say how it went wherever the user is.
            withContext(Dispatchers.Main) { showNotice(if (status is Status.Failed) status.reason else L10n.str(R.string.openrouter_connected)) }
        }
    }

    fun clearStatus() {
        _status.value = Status.Idle
    }

    sealed interface Exchange {
        data class Key(val key: String) : Exchange
        data class Error(val reason: String) : Exchange
    }

    suspend fun exchange(code: String, verifier: String, url: String = KEYS_URL): Exchange {
        val body = buildJsonObject {
            put("code", code)
            put("code_verifier", verifier)
            put("code_challenge_method", "S256")
        }.toString()
        val response = try {
            postJson(url, body, emptyMap(), TIMEOUT_MILLIS)
        } catch (e: IOException) {
            return Exchange.Error(L10n.str(R.string.openrouter_connect_network))
        }
        if (response.code == 403 || response.code == 400) return Exchange.Error(L10n.str(R.string.openrouter_connect_expired))
        if (!response.isSuccessful) return Exchange.Error(L10n.str(R.string.openrouter_connect_failed_x, response.code))
        val key = runCatching { aiJson.parseToJsonElement(response.body).jsonObject["key"]?.jsonPrimitive?.content }.getOrNull()
        return if (key.isNullOrBlank()) Exchange.Error(L10n.str(R.string.openrouter_connect_failed_x, response.code)) else Exchange.Key(key)
    }

    /** S256 code challenge: base64url (no padding) of the SHA-256 of [verifier]. */
    fun codeChallenge(verifier: String): String = BASE64.encode(sha256Hex(verifier.encodeToByteArray()).hexToByteArray())

    private fun randomToken(bytes: Int): String = BASE64.encode(secureRandom(bytes))

    private val BASE64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
}
