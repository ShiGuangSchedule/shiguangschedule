package com.xingheyuzhuan.shiguangschedule.data.api.caldav

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.providers.BasicAuthCredentials
import io.ktor.client.plugins.auth.providers.basic
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.put
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import nl.adaptivity.xmlutil.core.XmlVersion
import nl.adaptivity.xmlutil.serialization.XML
import nl.adaptivity.xmlutil.serialization.XmlElement
import nl.adaptivity.xmlutil.serialization.XmlSerialName
import kotlin.time.Duration.Companion.milliseconds

const val DAV_NS = "DAV:"
const val CALDAV_NS = "urn:ietf:params:xml:ns:caldav"
/** XmlSerialName 的 prefix 参数：空串表示用默认命名空间声明，不输出元素前缀。 */
const val PREFIX_WILDCARD = ""

// WebDAV / CalDAV XML 模型
@Serializable
@XmlSerialName("propfind", DAV_NS, PREFIX_WILDCARD)
data class PropfindRequest(
    @XmlElement @XmlSerialName("prop", DAV_NS, PREFIX_WILDCARD) val prop: PropRequest,
)
@Serializable
@XmlSerialName("prop", DAV_NS, PREFIX_WILDCARD)
data class PropRequest(
    @XmlElement @XmlSerialName("getetag", DAV_NS, PREFIX_WILDCARD) val getetag: String,
)
@Serializable
@XmlSerialName("supported-calendar-component-set", CALDAV_NS, PREFIX_WILDCARD)
data class SupportedComp(
    @XmlElement @XmlSerialName("comp", CALDAV_NS, PREFIX_WILDCARD) val comps: List<Comp>,
)
@Serializable
@XmlSerialName("comp", CALDAV_NS, PREFIX_WILDCARD)
data class Comp(val name: String)

/** CalDAV 引擎：HTTP 原语与 XML 编解码。 */
class CalDavClient(
    val config: CalDavConfig,
) {
    /** 供上层编解码 XML 模型。 */
    val xml: XML = XML.v1 {
        xmlVersion = XmlVersion.XML10
    }

    private val httpClient by lazy {
        HttpClient {
            install(Auth) {
                basic {
                    credentials {
                        BasicAuthCredentials(username = config.username, password = config.password)
                    }
                    sendWithoutRequest { true }
                }
            }
            install(HttpTimeout) {
                requestTimeoutMillis = 30_000
                connectTimeoutMillis = 15_000
            }
        }
    }

    /** 复用同一个引擎与配置，只关闭重定向，用于直接读取 3xx 的 Location。 */
    private val discoveryHttpClient by lazy { httpClient.config { followRedirects = false } }

    /**
     * 规范化后的基地址：缺少协议头时按 https 补全，去掉末尾斜杠。
     * 用户可直接填写 "calendar.example.com" 这类裸域名。
     */
    val baseUrl: String by lazy {
        val trimmed = config.url.trim().trimEnd('/')
        when {
            trimmed.isEmpty() -> ""
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            else -> "https://$trimmed"
        }
    }

    val origin: String by lazy {
        val parsed = Url(baseUrl)
        val portPart = if (parsed.port == parsed.protocol.defaultPort) "" else ":" + parsed.port
        parsed.protocol.name + "://" + parsed.host + portPart
    }

    /**
     * 通过 /.well-known/caldav 获取服务地址，失败返回 null。
     */
    suspend fun discoverCalDavContextPath(): String? = try {
        val response = discoveryHttpClient.get("$origin/.well-known/caldav")
        val location = response.headers[HttpHeaders.Location]
        if (location.isNullOrBlank()) return null
        // 仅取 Location 的路径，保留用户输入的主机与端口。
        val path = when {
            location.startsWith("http://", ignoreCase = true) ||
                location.startsWith("https://", ignoreCase = true) -> {
                val parsed = Url(location)
                buildString {
                    append(parsed.encodedPath)
                    if (parsed.encodedQuery.isNotEmpty()) append('?').append(parsed.encodedQuery)
                }
            }
            location.startsWith("/") -> location
            else -> return null
        }
        origin + path
    } catch (e: Exception) {
        null
    }

    /** 相对 href 转绝对 URL。 */
    fun resolveHref(href: String): String {
        if (href.startsWith("http://", ignoreCase = true) || href.startsWith("https://", ignoreCase = true)) return href
        return if (href.startsWith("/")) origin + href else origin + "/" + href.trimStart('/')
    }

    /** PROPFIND，返回原始 XML 文本。 */
    suspend fun propfind(url: String, depth: String, body: String): Result<String> = runCatching {
        val response = httpClient.request(url) {
            method = HttpMethod("PROPFIND")
            header("Depth", depth)
            contentType(ContentType.Application.Xml)
            setBody(body)
        }
        if (!response.status.isSuccess() && response.status != HttpStatusCode.MultiStatus) {
            val text = runCatching { response.bodyAsText() }.getOrDefault("")
            error("CalDAV PROPFIND 请求失败: " + response.status + " " + text.take(200))
        }
        response.bodyAsText()
    }

    /** MKCALENDAR，body 由调用方提供。 */
    suspend fun mkCalendar(url: String, body: String): Result<Unit> = runCatching {
        val response = httpClient.request(url) {
            method = HttpMethod("MKCALENDAR")
            contentType(ContentType.Application.Xml)
            setBody(body)
        }
        if (!response.status.isSuccess()) {
            val text = runCatching { response.bodyAsText() }.getOrDefault("")
            error("CalDAV MKCALENDAR 请求失败: " + response.status + " " + text.take(200))
        }
    }

    /** DELETE，404 视为成功。 */
    suspend fun delete(url: String): Boolean = try {
        val response = httpClient.delete(url)
        response.status.isSuccess() || response.status == HttpStatusCode.NotFound
    } catch (e: Exception) {
        false
    }

    /** PUT .ics 资源。 */
    suspend fun put(url: String, ics: String): Boolean = putWithReason(url, ics).first

    /** PUT .ics 资源，返回 (是否成功, 失败原因)。 */
    suspend fun putWithReason(url: String, ics: String): Pair<Boolean, String?> {
        repeat(3) { attempt ->
            try {
                val response = httpClient.put(url) {
                    header(HttpHeaders.ContentType, "text/calendar; charset=utf-8")
                    setBody(ics.encodeToByteArray())
                }
                if (response.status.isSuccess()) return true to null

                val text = runCatching { response.bodyAsText() }.getOrDefault("")
                val retryable = response.status.value == 429 || response.status.value in 500..504
                if (retryable && attempt < 2) {
                    delay((200L * (1 shl attempt)).milliseconds)
                    return@repeat
                }
                return false to (response.status.toString() + " " + text.take(200))
            } catch (e: Exception) {
                if (attempt < 2) {
                    delay((200L * (1 shl attempt)).milliseconds)
                    return@repeat
                }
                return false to (e.message ?: e.toString())
            }
        }
        return false to "重试后仍失败"
    }
}
