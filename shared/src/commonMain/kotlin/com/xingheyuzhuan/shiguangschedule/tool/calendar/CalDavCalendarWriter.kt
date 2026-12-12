package com.xingheyuzhuan.shiguangschedule.tool.calendar

import com.xingheyuzhuan.shiguangschedule.data.api.caldav.CALDAV_NS
import com.xingheyuzhuan.shiguangschedule.data.api.caldav.CalDavClient
import com.xingheyuzhuan.shiguangschedule.data.api.caldav.CalDavConfig
import com.xingheyuzhuan.shiguangschedule.data.api.caldav.Comp
import com.xingheyuzhuan.shiguangschedule.data.api.caldav.DAV_NS
import com.xingheyuzhuan.shiguangschedule.data.api.caldav.PREFIX_WILDCARD
import com.xingheyuzhuan.shiguangschedule.data.api.caldav.PropRequest
import com.xingheyuzhuan.shiguangschedule.data.api.caldav.PropfindRequest
import com.xingheyuzhuan.shiguangschedule.data.api.caldav.SupportedComp
import kotlinx.serialization.Serializable
import nl.adaptivity.xmlutil.EventType
import nl.adaptivity.xmlutil.ExperimentalXmlUtilApi
import nl.adaptivity.xmlutil.core.KtXmlReader
import nl.adaptivity.xmlutil.serialization.XmlElement
import nl.adaptivity.xmlutil.serialization.XmlSerialName
import nl.adaptivity.xmlutil.serialization.XmlValue
import kotlin.uuid.Uuid

private const val COLLECTION_PREFIX = "shiguangschedule_" // 本软件创建的集合前缀

// MKCALENDAR 请求模型（RFC 4791）
@Serializable
@XmlSerialName("prop", DAV_NS, PREFIX_WILDCARD)
private data class WriterMkCalendarProp(
    @XmlElement @XmlSerialName("displayname", DAV_NS, PREFIX_WILDCARD) val displayName: String,
    @XmlElement @XmlSerialName("supported-calendar-component-set", CALDAV_NS, PREFIX_WILDCARD) val supported: SupportedComp,
)
@Serializable
@XmlSerialName("set", DAV_NS, PREFIX_WILDCARD)
private data class WriterSetProp(
    @XmlElement @XmlSerialName("prop", DAV_NS, PREFIX_WILDCARD) val prop: WriterMkCalendarProp,
)
@Serializable
@XmlSerialName("mkcalendar", CALDAV_NS, PREFIX_WILDCARD)
private data class WriterMkCalendarRequest(
    @XmlElement @XmlSerialName("set", DAV_NS, PREFIX_WILDCARD) val set: WriterSetProp,
)

// current-user-principal 请求与响应模型
@Serializable
@XmlSerialName("propfind", DAV_NS, PREFIX_WILDCARD)
private data class PrincipalPropfindRequest(
    @XmlElement @XmlSerialName("prop", DAV_NS, PREFIX_WILDCARD) val prop: PrincipalPropRequest,
)
@Serializable
@XmlSerialName("prop", DAV_NS, PREFIX_WILDCARD)
private data class PrincipalPropRequest(
    @XmlElement @XmlSerialName("current-user-principal", DAV_NS, PREFIX_WILDCARD) val principal: String,
)
@Serializable
@XmlSerialName("multistatus", DAV_NS, PREFIX_WILDCARD)
private data class PrincipalMultiStatus(
    @XmlElement @XmlSerialName("response", DAV_NS, PREFIX_WILDCARD) val responses: List<PrincipalResponse>,
)
@Serializable
@XmlSerialName("response", DAV_NS, PREFIX_WILDCARD)
private data class PrincipalResponse(
    @XmlElement @XmlSerialName("href", DAV_NS, PREFIX_WILDCARD) val href: String? = null,
    @XmlElement @XmlSerialName("propstat", DAV_NS, PREFIX_WILDCARD) val propstats: List<PrincipalPropStat> = emptyList(),
)
@Serializable
@XmlSerialName("propstat", DAV_NS, PREFIX_WILDCARD)
private data class PrincipalPropStat(
    @XmlElement @XmlSerialName("prop", DAV_NS, PREFIX_WILDCARD) val prop: PrincipalReadProp,
)
@Serializable
@XmlSerialName("prop", DAV_NS, PREFIX_WILDCARD)
private data class PrincipalReadProp(
    @XmlElement @XmlSerialName("current-user-principal", DAV_NS, PREFIX_WILDCARD) val principal: HrefHolder? = null,
)
@Serializable
@XmlSerialName("href", DAV_NS, PREFIX_WILDCARD)
private data class HrefHolder(@XmlValue val value: String)

// calendar-home-set 请求与响应模型
@Serializable
@XmlSerialName("propfind", DAV_NS, PREFIX_WILDCARD)
private data class HomeSetPropfindRequest(
    @XmlElement @XmlSerialName("prop", DAV_NS, PREFIX_WILDCARD) val prop: HomeSetPropRequest,
)
@Serializable
@XmlSerialName("prop", DAV_NS, PREFIX_WILDCARD)
private data class HomeSetPropRequest(
    @XmlElement @XmlSerialName("calendar-home-set", CALDAV_NS, PREFIX_WILDCARD) val homeSet: String,
)
@Serializable
@XmlSerialName("multistatus", DAV_NS, PREFIX_WILDCARD)
private data class HomeSetMultiStatus(
    @XmlElement @XmlSerialName("response", DAV_NS, PREFIX_WILDCARD) val responses: List<HomeSetResponse>,
)
@Serializable
@XmlSerialName("response", DAV_NS, PREFIX_WILDCARD)
private data class HomeSetResponse(
    @XmlElement @XmlSerialName("href", DAV_NS, PREFIX_WILDCARD) val href: String? = null,
    @XmlElement @XmlSerialName("propstat", DAV_NS, PREFIX_WILDCARD) val propstats: List<HomeSetPropStat> = emptyList(),
)
@Serializable
@XmlSerialName("propstat", DAV_NS, PREFIX_WILDCARD)
private data class HomeSetPropStat(
    @XmlElement @XmlSerialName("prop", DAV_NS, PREFIX_WILDCARD) val prop: HomeSetReadProp,
)
@Serializable
@XmlSerialName("prop", DAV_NS, PREFIX_WILDCARD)
private data class HomeSetReadProp(
    @XmlElement @XmlSerialName("calendar-home-set", CALDAV_NS, PREFIX_WILDCARD) val homeSet: HrefHolder? = null,
)

/** 管理日历集合与 .ics 资源（RFC 4791）。 */
class CalDavCalendarWriter(
    private val config: CalDavConfig,
) {
    private val client = CalDavClient(config)

    private var discoveredHome: String? = null
    private var cachedOwnedCollections: List<String>? = null

    /** 两步自动发现 calendar home，任一步失败则退回配置中的地址。 */
    private suspend fun discoverCalendarHome(): String {
        discoveredHome?.let { return it }
        val input = client.baseUrl
        require(input.isNotEmpty()) { "CalDAV 服务器地址为空" }
        val home = resolveHomeViaDiscovery(input) ?: input
        discoveredHome = home
        return home
    }

    private suspend fun resolveHomeViaDiscovery(startUrl: String): String? {
        val principalUrl = try {
            val body = client.xml.encodeToString(
                PrincipalPropfindRequest.serializer(),
                PrincipalPropfindRequest(PrincipalPropRequest("")),
            )
            val xmlText = client.propfind(startUrl, "0", body).getOrNull() ?: return null
            val href = runCatching {
                client.xml.decodeFromString(PrincipalMultiStatus.serializer(), xmlText)
                    .responses.flatMap { it.propstats }.mapNotNull { it.prop.principal?.value }
                    .firstOrNull { it.isNotBlank() }
            }.getOrNull() ?: extractHref(xmlText, "current-user-principal")
            if (href == null) return null
            client.resolveHref(href.trim())
        } catch (e: Exception) {
            return null
        }

        return try {
            val body = client.xml.encodeToString(
                HomeSetPropfindRequest.serializer(),
                HomeSetPropfindRequest(HomeSetPropRequest("")),
            )
            val xmlText = client.propfind(principalUrl, "0", body).getOrNull() ?: return null
            val href = runCatching {
                client.xml.decodeFromString(HomeSetMultiStatus.serializer(), xmlText)
                    .responses.flatMap { it.propstats }.mapNotNull { it.prop.homeSet?.value }
                    .firstOrNull { it.isNotBlank() }
            }.getOrNull() ?: extractHref(xmlText, "calendar-home-set")
            if (href == null) return null
            client.resolveHref(href.trim()).let { if (it.endsWith("/")) it else it + "/" }
        } catch (e: Exception) {
            null
        }
    }

    /** 生成随机命名的合集 URL。 */
    private suspend fun newCollectionUrl(): String =
        discoverCalendarHome().trimEnd('/') + "/" + COLLECTION_PREFIX + "cal_" + safeName(Uuid.random().toString()) + "/"

    private fun safeName(value: String): String =
        value.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "default" }

    /** 收集 XML 中所有 href 元素的文本，按 localName 匹配以忽略命名空间前缀。 */
    @OptIn(ExperimentalXmlUtilApi::class)
    private fun hrefsFromXml(xmlText: String): List<String> {
        val result = mutableListOf<String>()
        runCatching {
            val reader = KtXmlReader(xmlText, false, false)
            var inHref = false
            while (reader.hasNext()) {
                when (reader.next()) {
                    EventType.START_ELEMENT -> inHref = reader.localName == "href"
                    EventType.TEXT -> if (inHref) reader.text.trim().takeIf { it.isNotEmpty() }?.let { result += it }
                    EventType.END_ELEMENT -> inHref = false
                    else -> Unit
                }
            }
        }
        return result
    }

    /** 在指定元素内提取第一个 href 元素的文本。 */
    @OptIn(ExperimentalXmlUtilApi::class)
    private fun extractHref(xmlText: String, contextTag: String): String? {
        runCatching {
            val reader = KtXmlReader(xmlText, false, false)
            var inContext = false
            var contextDepth = 0
            while (reader.hasNext()) {
                when (reader.next()) {
                    EventType.START_ELEMENT -> {
                        if (!inContext && reader.localName == contextTag) {
                            inContext = true
                            contextDepth = reader.depth
                        }
                    }
                    EventType.TEXT -> if (inContext) {
                        val text = reader.text.trim()
                        if (text.isNotEmpty()) return text
                    }
                    EventType.END_ELEMENT -> if (inContext && reader.depth <= contextDepth) inContext = false
                    else -> Unit
                }
            }
        }
        return null
    }

    private val propfindBody: String by lazy {
        client.xml.encodeToString(PropfindRequest.serializer(), PropfindRequest(PropRequest("")))
    }

    /** 列出本软件创建的所有合集。 */
    suspend fun listOwnedCollections(forceRefresh: Boolean = false): List<String> {
        if (!forceRefresh && cachedOwnedCollections != null) {
            return cachedOwnedCollections!!
        }
        val home = discoverCalendarHome()
        val xmlText = client.propfind(home, "1", propfindBody).getOrNull() ?: return emptyList()
        val homeTrimmed = home.trimEnd('/')
        val own = hrefsFromXml(xmlText)
            .map { client.resolveHref(it).trimEnd('/') }
            .filter { href ->
                href != homeTrimmed &&
                    !href.endsWith(".ics", ignoreCase = true) &&
                    href.substringAfterLast('/').startsWith(COLLECTION_PREFIX)
            }
            .distinct()

        cachedOwnedCollections = own
        return own
    }

    /** 创建随机命名的日历集合，返回其 URL。 */
    suspend fun createCollection(displayName: String): Result<String> = runCatching {
        val url = newCollectionUrl()
        val body = client.xml.encodeToString(
            WriterMkCalendarRequest.serializer(),
            WriterMkCalendarRequest(
                WriterSetProp(
                    WriterMkCalendarProp(displayName, SupportedComp(listOf(Comp("VEVENT")))),
                ),
            ),
        )
        client.mkCalendar(url, body).getOrThrow()
        url
    }

    /** 列出合集下的 .ics 资源。 */
    suspend fun listIcsInCollection(collectionUrl: String): List<String> {
        val xmlText = client.propfind(collectionUrl, "1", propfindBody).getOrNull() ?: return emptyList()
        val base = collectionUrl.trimEnd('/')
        return hrefsFromXml(xmlText)
            .map { client.resolveHref(it) }
            .filter { href ->
                href.endsWith(".ics", ignoreCase = true) &&
                    href.substringBeforeLast('/').trimEnd('/').equals(base, ignoreCase = true)
            }
            .distinct()
    }

    /** 删除合集内的 .ics 后再删除合集，返回删除的 .ics 数。 */
    suspend fun clearCollection(url: String): Result<Int> = runCatching {
        val trimmed = url.trimEnd('/') + "/"
        val ics = listIcsInCollection(trimmed)
        var deleted = 0
        ics.forEach { href -> if (client.delete(href)) deleted++ }
        client.delete(trimmed)
        deleted
    }

    /** 上传 .ics 到指定 URL，返回 (是否成功, 失败原因)。 */
    suspend fun putEventWithReason(url: String, ics: String): Pair<Boolean, String?> =
        client.putWithReason(url, ics)
}
