package io.jarvis.mobile.openai

import android.content.Context
import android.content.Intent
import android.net.Uri
import io.jarvis.mobile.storage.TokenVault
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

class OpenAiAuthManager(private val context: Context) {
    private val vault = TokenVault(context)
    private val hostPrefs = context.getSharedPreferences("jarvis_openai_host", Context.MODE_PRIVATE)

    fun existingSession(): OpenAiSession? = vault.load()

    fun signOut() = vault.clear()

    fun beginSignIn(onComplete: (Result<OpenAiSession>) -> Unit) {
        Thread {
            runCatching {
                LoopbackCallbackServer().use { callbackServer ->
                    val verifier = Pkce.randomUrlSafe(48)
                    val state = Pkce.randomUrlSafe(24)
                    val nonce = Pkce.randomUrlSafe(24)
                    val existing = vault.load()
                    val requestedClientId = existing?.clientId ?: "dynamic_agent_client"
                    val hostId = getOrCreateHostId()

                    val query = linkedMapOf(
                        "client_id" to requestedClientId,
                        "ext_agent_host_id" to hostId,
                        "response_type" to "code",
                        "redirect_uri" to callbackServer.redirectUri,
                        "scope" to "openid profile email offline_access resource.invoke chatgpt.tokens.use.direct",
                        "resource" to "https://api.openai.com/v1",
                        "state" to state,
                        "nonce" to nonce,
                        "code_challenge_method" to "S256",
                        "code_challenge" to Pkce.challenge(verifier)
                    ).apply {
                        if (existing == null) put("agent_name_hint", "Jarvis Mobile")
                        existing?.idToken?.takeIf { it.isNotBlank() }?.let { put("id_token_hint", it) }
                    }

                    val authorizeUrl = "https://auth.openai.com/api/accounts/authorize?" +
                        query.entries.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }

                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(authorizeUrl))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )

                    val callback = callbackServer.awaitCallback()
                    require(callback["state"] == state) { "OAuth state mismatch" }
                    callback["error"]?.let { error("OpenAI sign-in failed: $it") }
                    val code = callback["code"] ?: error("Authorization code missing")
                    val issuedClientId = callback["client_id"] ?: existing?.clientId
                        ?: error("Issued OpenAI client ID missing")
                    if (existing != null) {
                        require(issuedClientId == existing.clientId) { "OpenAI client ID changed unexpectedly" }
                    }

                    val tokenJson = exchangeCode(
                        clientId = issuedClientId,
                        code = code,
                        verifier = verifier,
                        redirectUri = callbackServer.redirectUri
                    )
                    val scope = tokenJson.optString("scope")
                    require(scope.split(' ').contains("chatgpt.tokens.use.direct")) {
                        "ChatGPT plan usage permission was not granted"
                    }

                    val idToken = tokenJson.getString("id_token")
                    val claims = JwksValidator.validateIdToken(idToken, issuedClientId, nonce)
                    val subject = claims.getString("sub")
                    if (existing != null) {
                        require(subject == existing.subject) {
                            "OpenAI account identity changed unexpectedly"
                        }
                    }

                    val session = OpenAiSession(
                        subject = subject,
                        clientId = issuedClientId,
                        accessToken = tokenJson.getString("access_token"),
                        refreshToken = tokenJson.optString("refresh_token").takeIf { it.isNotBlank() },
                        idToken = idToken,
                        scope = scope,
                        expiresAtEpochSeconds = System.currentTimeMillis() / 1000L + tokenJson.optLong("expires_in", 3600L)
                    )
                    vault.save(session)
                    session
                }
            }.also(onComplete)
        }.start()
    }

    private fun exchangeCode(clientId: String, code: String, verifier: String, redirectUri: String): JSONObject {
        val body = form(
            "grant_type" to "authorization_code",
            "client_id" to clientId,
            "code" to code,
            "code_verifier" to verifier,
            "redirect_uri" to redirectUri,
            "resource" to "https://api.openai.com/v1"
        )
        return postForm("https://auth.openai.com/api/accounts/oauth/token", body)
    }

    @Synchronized
    fun refresh(session: OpenAiSession): OpenAiSession {
        val refreshToken = session.refreshToken ?: error("No refresh token")
        val tokenJson = postForm(
            "https://auth.openai.com/api/accounts/oauth/token",
            form(
                "grant_type" to "refresh_token",
                "client_id" to session.clientId,
                "refresh_token" to refreshToken,
                "resource" to "https://api.openai.com/v1"
            )
        )
        val updated = session.copy(
            accessToken = tokenJson.getString("access_token"),
            refreshToken = tokenJson.optString("refresh_token").takeIf { it.isNotBlank() } ?: refreshToken,
            idToken = tokenJson.optString("id_token").takeIf { it.isNotBlank() } ?: session.idToken,
            scope = tokenJson.optString("scope").takeIf { it.isNotBlank() } ?: session.scope,
            expiresAtEpochSeconds = System.currentTimeMillis() / 1000L + tokenJson.optLong("expires_in", 3600L)
        )
        vault.save(updated)
        return updated
    }

    private fun postForm(endpoint: String, body: String): JSONObject {
        val conn = URL(endpoint).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val text = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (conn.responseCode !in 200..299) error("OpenAI token exchange HTTP ${conn.responseCode}: $text")
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun form(vararg pairs: Pair<String, String>): String =
        pairs.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }

    private fun enc(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())

    private fun getOrCreateHostId(): String {
        hostPrefs.getString("ext_agent_host_id", null)?.let { return it }
        val id = "urn:uuid:${UUID.randomUUID()}"
        hostPrefs.edit().putString("ext_agent_host_id", id).apply()
        return id
    }
}
