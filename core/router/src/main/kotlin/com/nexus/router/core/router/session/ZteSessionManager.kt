package com.nexus.router.core.router.session

import com.nexus.router.core.router.crypto.ZteCrypto
import com.nexus.router.core.router.model.RouterConnectionConfig
import com.nexus.router.core.router.model.RouterException
import com.nexus.router.core.router.xml.ZteXmlParser
import com.nexus.router.core.router.xml.ZteXmlResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Stateful ThinkLua session manager for ZTE ZXHN F670L GPON ONTs.
 *
 * Implements the verified ZTE F670L V9 session lifecycle:
 * 1. `GET /?_type=loginData&_tag=login_entry` -> acquires initial `SID` cookie & `sess_token`
 * 2. `GET /?_type=loginData&_tag=login_token` -> acquires numeric challenge salt
 * 3. `POST /?_type=loginData&_tag=login_entry` -> submits `SHA-256(password + login_token)` + `_sessionTOKEN`
 * 4. `GET /` -> initializes post-login portal session (and harvests embedded RSA public key if present)
 * 5. Before accessing `menuData`, primes `GET /?_type=menuView&_tag=<view>&Menu3Location=0` to acquire
 *    a fresh `_sessionTmpToken` (hex-escaped JS string)
 * 6. For POST mutations, signs the exact URL-encoded body + `&_sessionTOKEN=<tmpToken>` with
 *    `Check: Base64(RSA_PKCS1v15(SHA256_hex(body)))`, and encrypts secret fields with AES-256-CBC + RSA `encode`.
 * 7. Transparently re-authenticates once when `<IF_ERRORSTR>SessionTimeout</IF_ERRORSTR>` or HTTP 3xx occurs.
 */
class ZteSessionManager(
    initialConfig: RouterConnectionConfig = RouterConnectionConfig(),
    customClient: OkHttpClient? = null
) {
    private val mutex = Mutex()
    private val cookieJar = InMemoryCookieJar()

    @Volatile
    var config: RouterConnectionConfig = initialConfig
        private set

    private var httpClient: OkHttpClient = customClient ?: buildClient(initialConfig)
    private val useCustomClient: Boolean = customClient != null

    private var username: String? = null
    private var password: String? = null
    private var authenticated: Boolean = false
    private var activeView: String? = null
    private var sessionTmpToken: String? = null
    private var rsaPublicKeyPem: String? = null

    val currentSessionToken: String?
        get() = sessionTmpToken

    val isAuthenticated: Boolean
        get() = authenticated

    fun updateConfig(newConfig: RouterConnectionConfig) {
        config = newConfig
        if (!useCustomClient) {
            httpClient = buildClient(newConfig)
        }
        invalidateSession()
    }

    fun invalidateSession() {
        authenticated = false
        activeView = null
        sessionTmpToken = null
        cookieJar.clear()
    }

    fun logout() {
        val wasAuth = authenticated
        invalidateSession()
        username = null
        password = null
        if (wasAuth) {
            runCatching {
                val req = Request.Builder()
                    .url("${config.baseUrl}/?_type=loginData&_tag=logout_entry")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .post("IF_LogOff=1".toRequestBody(FORM_MEDIA_TYPE))
                    .build()
                httpClient.newCall(req).execute().close()
            }
        }
    }

    suspend fun login(user: String, pass: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            performLoginLocked(user, pass)
        }
    }

    private fun performLoginLocked(user: String, pass: String): Boolean {
        invalidateSession()
        username = user
        password = pass

        val base = config.baseUrl

        // Step 1: GET login_entry for initial sess_token and SID cookie
        val entryBody = executeGetText("$base/?_type=loginData&_tag=login_entry")
        val entryJson = parseJsonSafe(entryBody)
            ?: throw RouterException.ProtocolError("Unexpected response from router login_entry (is this a ZTE F670L?)")

        val initialToken = entryJson.optString("sess_token", "")
        if (entryJson.optInt("lockingTime", 0) > 0) {
            val secs = entryJson.optInt("lockingTime")
            throw RouterException.AuthFailed("Router login temporarily locked for ${secs}s due to failed attempts")
        }

        // Step 2: GET login_token challenge
        val tokenBody = executeGetText("$base/?_type=loginData&_tag=login_token")
        val loginToken = ZteXmlParser.parseLoginToken(tokenBody)
            ?: throw RouterException.ProtocolError("Could not extract login challenge token from router")

        // Step 3: POST login_entry with SHA-256(password + login_token)
        val hashedPassword = ZteCrypto.loginPasswordHash(pass, loginToken)
        val formBuilder = FormBody.Builder()
            .add("action", "login")
            .add("Username", user)
            .add("Password", hashedPassword)
        if (initialToken.isNotEmpty()) {
            formBuilder.add("_sessionTOKEN", initialToken)
        }

        val loginReq = Request.Builder()
            .url("$base/?_type=loginData&_tag=login_entry")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", "$base/")
            .post(formBuilder.build())
            .build()

        val loginRespBody = executeCallText(loginReq)
        val loginJson = parseJsonSafe(loginRespBody)
            ?: throw RouterException.ProtocolError("Invalid JSON response during authentication")

        val errMsg = loginJson.optString("loginErrMsg", "")
        val lockingTime = loginJson.optInt("lockingTime", 0)
        val needRefresh = loginJson.optBoolean("login_need_refresh", false)
        val returnedToken = loginJson.optString("sess_token", "")

        if (lockingTime > 0) {
            throw RouterException.AuthFailed("Router locked login for ${lockingTime}s. Please wait before retrying.")
        }
        if (errMsg.isNotBlank() && !errMsg.equals("SUCC", ignoreCase = true) && !needRefresh) {
            throw RouterException.AuthFailed(mapLoginError(errMsg))
        }
        if (!needRefresh && returnedToken.isBlank() && loginJson.optInt("login_err_num", 0) > 0) {
            throw RouterException.AuthFailed("Invalid username or password")
        }

        // Step 4: GET root page to complete session handshake & harvest RSA key if served
        val rootHtml = runCatching { executeGetText("$base/") }.getOrDefault("")
        ZteCrypto.extractPublicKeyPem(rootHtml)?.let { rsaPublicKeyPem = it }
        ZteCrypto.extractSessionTmpToken(rootHtml)?.let { sessionTmpToken = it }

        authenticated = true
        activeView = null
        return true
    }

    /**
     * Fetches a primed `menuData` XML payload for `(viewTag, dataTag)`.
     * Automatically re-authenticates once if the session timed out.
     */
    suspend fun getMenuData(
        viewTag: String,
        dataTag: String,
        extraParams: Map<String, String> = emptyMap(),
        forceReprime: Boolean = false
    ): ZteXmlResponse = withContext(Dispatchers.IO) {
        mutex.withLock {
            var attempt = 0
            while (attempt < 2) {
                ensureAuthenticatedLocked()
                try {
                    if (forceReprime || activeView != viewTag || sessionTmpToken.isNullOrBlank()) {
                        primeViewLocked(viewTag)
                    }
                    val xmlText = fetchDataOnceLocked(dataTag, extraParams)
                    val parsed = ZteXmlParser.parse(xmlText)
                    if (parsed.isSessionExpired) {
                        if (attempt == 0 && canReauthLocked()) {
                            performLoginLocked(username!!, password!!)
                            attempt++
                            continue
                        }
                        throw RouterException.SessionExpired()
                    }
                    if (!parsed.isSuccess) {
                        throw RouterException.RouterRejected(
                            message = "Router returned error '${parsed.errorStr}' reading $dataTag",
                            errorId = parsed.errorId,
                            errorParam = parsed.errorParam
                        )
                    }
                    return@withLock parsed
                } catch (e: RouterException.SessionExpired) {
                    if (attempt == 0 && canReauthLocked()) {
                        performLoginLocked(username!!, password!!)
                        attempt++
                        continue
                    }
                    throw e
                }
            }
            throw RouterException.SessionExpired()
        }
    }

    /**
     * Posts a signed ThinkLua configuration mutation to `/?_type=menuData&_tag=<dataTag>`.
     *
     * Follows the exact ZTE web UI flow:
     * 1. Prime `menuView` to acquire a fresh `_sessionTmpToken`
     * 2. Perform preliminary `GET menuData` (as the router UI does to initialize Lua context)
     * 3. Encrypt any `secretFields` using AES-256-CBC + RSA `encode` key+IV
     * 4. Build exact URL-encoded form body ending with `&_sessionTOKEN=<token>`
     * 5. Compute RSA-PKCS1v1.5 `Check` header over SHA-256(body)
     * 6. POST and verify `<IF_ERRORSTR>SUCC</IF_ERRORSTR>`
     */
    suspend fun postMenuData(
        viewTag: String,
        dataTag: String,
        fields: List<Pair<String, String>>,
        secretFields: Map<String, String> = emptyMap(),
        extraQueryParams: Map<String, String> = emptyMap(),
        allowMidFlightReset: Boolean = false
    ): ZteXmlResponse = withContext(Dispatchers.IO) {
        mutex.withLock {
            var attempt = 0
            while (attempt < 2) {
                ensureAuthenticatedLocked()
                try {
                    // Always prime fresh token right before a mutation
                    primeViewLocked(viewTag)
                    // Match browser UI sequence by touching the data tag before POST
                    runCatching { fetchDataOnceLocked(dataTag, extraQueryParams) }

                    val token = sessionTmpToken
                        ?: throw RouterException.SessionExpired("Missing _sessionTmpToken for $viewTag")

                    val finalFields = fields.toMutableList()
                    if (secretFields.isNotEmpty()) {
                        val keySeed = ZteCrypto.randomDigits(16)
                        val ivSeed = ZteCrypto.randomDigits(16)
                        for ((k, plaintext) in secretFields) {
                            finalFields.add(k to ZteCrypto.aesEncryptSecret(plaintext, keySeed, ivSeed))
                        }
                        finalFields.add(
                            "encode" to ZteCrypto.rsaEncryptBase64("$keySeed+$ivSeed", rsaPublicKeyPem)
                        )
                    }

                    val body = ZteCrypto.buildFormBody(finalFields, token)
                    val checkHeader = ZteCrypto.computeCheckHeader(body, rsaPublicKeyPem)

                    val url = buildMenuDataUrl(dataTag, extraQueryParams)
                    val req = Request.Builder()
                        .url(url)
                        .header("X-Requested-With", "XMLHttpRequest")
                        .header("Referer", "${config.baseUrl}/")
                        .header("Check", checkHeader)
                        .post(body.toRequestBody(FORM_MEDIA_TYPE))
                        .build()

                    val responseText = try {
                        executeCallText(req)
                    } catch (e: RouterException.Unreachable) {
                        if (allowMidFlightReset) {
                            activeView = null
                            sessionTmpToken = null
                            return@withLock ZteXmlResponse(
                                errorId = "0",
                                errorStr = "SUCC",
                                errorParam = "MID_FLIGHT_RESET",
                                errorType = "SUCC",
                                encodedFields = emptySet(),
                                objects = emptyMap(),
                                rawText = ""
                            )
                        }
                        throw e
                    }

                    // Router invalidates single-use token after a mutation
                    activeView = null

                    val parsed = ZteXmlParser.parse(responseText)
                    if (parsed.isSessionExpired) {
                        if (attempt == 0 && canReauthLocked()) {
                            performLoginLocked(username!!, password!!)
                            attempt++
                            continue
                        }
                        throw RouterException.SessionExpired()
                    }
                    if (!parsed.isSuccess) {
                        val paramDetail = if (parsed.errorParam.isNotBlank() && parsed.errorParam != "SUCC") {
                            " (field: ${parsed.errorParam})"
                        } else ""
                        throw RouterException.RouterRejected(
                            message = "Router refused update on $dataTag$paramDetail: ${parsed.errorStr} [${parsed.errorId}]",
                            errorId = parsed.errorId,
                            errorParam = parsed.errorParam
                        )
                    }
                    return@withLock parsed
                } catch (e: RouterException.SessionExpired) {
                    if (attempt == 0 && canReauthLocked()) {
                        performLoginLocked(username!!, password!!)
                        attempt++
                        continue
                    }
                    throw e
                }
            }
            throw RouterException.SessionExpired()
        }
    }

    /**
     * Decrypts a secret field returned by the router using the active `_sessionTmpToken`.
     */
    fun decryptRouterSecret(encryptedValue: String): String {
        val token = sessionTmpToken ?: return ""
        if (encryptedValue.isBlank()) return ""
        return runCatching {
            ZteCrypto.aesDecryptSecret(encryptedValue, token, token.reversed())
        }.getOrDefault("")
    }

    private fun primeViewLocked(viewTag: String): String {
        val url = "${config.baseUrl}/?_type=menuView&_tag=$viewTag&Menu3Location=0"
        val html = executeGetText(url)
        ZteCrypto.extractPublicKeyPem(html)?.let { rsaPublicKeyPem = it }
        val token = ZteCrypto.extractSessionTmpToken(html)
        if (token == null) {
            activeView = null
            if (html.contains("login_entry", ignoreCase = true) || html.contains("Frm_Username", ignoreCase = true)) {
                throw RouterException.SessionExpired("Session expired while opening $viewTag")
            }
            throw RouterException.PermissionDenied(
                "View '$viewTag' is unavailable for this account privilege level or firmware build"
            )
        }
        sessionTmpToken = token
        activeView = viewTag
        return html
    }

    private fun fetchDataOnceLocked(dataTag: String, extraParams: Map<String, String>): String {
        val url = buildMenuDataUrl(dataTag, extraParams)
        return executeGetText(url)
    }

    private fun buildMenuDataUrl(dataTag: String, extraParams: Map<String, String>): String {
        val base = "${config.baseUrl}/?_type=menuData&_tag=$dataTag"
        if (extraParams.isEmpty()) return base
        val suffix = extraParams.entries.joinToString("&") { (k, v) ->
            "$k=${ZteCrypto.encodeUriComponent(v)}"
        }
        return "$base&$suffix"
    }

    private fun ensureAuthenticatedLocked() {
        if (!authenticated) {
            if (canReauthLocked()) {
                performLoginLocked(username!!, password!!)
            } else {
                throw RouterException.SessionExpired("Not logged in to router")
            }
        }
    }

    private fun canReauthLocked(): Boolean = !username.isNullOrBlank() && password != null

    private fun executeGetText(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", "${config.baseUrl}/")
            .get()
            .build()
        return executeCallText(req)
    }

    private fun executeCallText(request: Request): String {
        try {
            httpClient.newCall(request).execute().use { resp ->
                val code = resp.code
                val body = resp.body?.string().orEmpty()
                return when {
                    code in 200..299 -> body
                    code in 300..399 -> throw RouterException.SessionExpired("Redirected (HTTP $code)")
                    code == 401 || code == 403 -> throw RouterException.PermissionDenied("HTTP $code on ${request.url.encodedQuery}")
                    code == 404 -> throw RouterException.UnsupportedFeature("Endpoint not present on firmware (HTTP 404)")
                    else -> throw RouterException.ProtocolError("Unexpected HTTP $code from router")
                }
            }
        } catch (e: RouterException) {
            throw e
        } catch (e: IOException) {
            throw RouterException.Unreachable(
                "Unable to reach router at ${config.baseUrl}: ${e.message ?: "network error"}",
                e
            )
        }
    }

    private fun parseJsonSafe(raw: String): JSONObject? = runCatching {
        JSONObject(raw.trim())
    }.getOrNull()

    private fun mapLoginError(raw: String): String = when {
        raw.contains("Err", ignoreCase = true) || raw.contains("Fail", ignoreCase = true) ->
            "Incorrect administrator username or password"
        raw.contains("Lock", ignoreCase = true) ->
            "Account temporarily locked by router"
        raw.contains("Max", ignoreCase = true) || raw.contains("Online", ignoreCase = true) ->
            "Maximum concurrent router admin sessions reached. Log out of the web UI and retry."
        else -> raw
    }

    private fun buildClient(cfg: RouterConnectionConfig): OkHttpClient {
        val timeout = cfg.timeoutSeconds.coerceIn(3, 60).toLong()
        return OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(timeout, TimeUnit.SECONDS)
            .readTimeout(timeout, TimeUnit.SECONDS)
            .writeTimeout(timeout, TimeUnit.SECONDS)
            .build()
    }

    companion object {
        private val FORM_MEDIA_TYPE = "application/x-www-form-urlencoded; charset=UTF-8".toMediaType()
    }
}

private class InMemoryCookieJar : CookieJar {
    private val store = ConcurrentHashMap<String, MutableMap<String, Cookie>>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val hostMap = store.getOrPut(url.host) { ConcurrentHashMap() }
        for (cookie in cookies) {
            if (cookie.expiresAt < System.currentTimeMillis()) {
                hostMap.remove(cookie.name)
            } else {
                hostMap[cookie.name] = cookie
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        val hostMap = store[url.host] ?: return emptyList()
        return hostMap.values.filter { it.expiresAt >= now }
    }

    fun clear() {
        store.clear()
    }
}
