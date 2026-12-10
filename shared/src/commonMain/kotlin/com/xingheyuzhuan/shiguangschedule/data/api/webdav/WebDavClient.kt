package com.xingheyuzhuan.shiguangschedule.data.api.webdav

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.providers.BasicAuthCredentials
import io.ktor.client.plugins.auth.providers.basic
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import okio.FileSystem
import okio.Path
import okio.SYSTEM

/**
 * WebDAV 协议通信客户端
 * 职责：处理物理文件与目录的传输，支持多级目录级联创建。
 */
class WebDavClient(
    private val config: WebDavConfig
) {

    private val client by lazy {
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
                requestTimeoutMillis = 30000
                connectTimeoutMillis = 15000
            }
        }
    }

    /** 规范化基地址：缺少协议头时按 https 补全，并保证以单个斜杠结尾。 */
    private val normalizedBaseUrl: String by lazy {
        val trimmed = config.baseUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) return@lazy ""
        val withScheme = when {
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            else -> "https://" + trimmed
        }
        "$withScheme/"
    }

    /** 规范化根目录：去掉首尾斜杠，非空时以单个斜杠结尾。 */
    private val cleanRootPath: String by lazy {
        val trimmed = config.rootPath.trim().trim('/')
        if (trimmed.isEmpty()) "" else "$trimmed/"
    }

    private fun buildFullUrl(relativePath: String): String {
        val root = cleanRootPath
        val relative = relativePath.trim('/')
        return "$normalizedBaseUrl$root$relative"
    }

    suspend fun ensureRootDirectoryExists(): Boolean {
        val rootDir = cleanRootPath.trim('/')
        return ensureRemoteDirChainExists(rootDir)
    }

    private suspend fun ensureRemoteDirChainExists(relativeDirChain: String): Boolean {
        if (relativeDirChain.isEmpty()) return true

        val pathSegments = relativeDirChain.split('/').filter { it.isNotEmpty() }
        var currentPath = ""

        try {
            for (segment in pathSegments) {
                currentPath = if (currentPath.isEmpty()) segment else "$currentPath/$segment"
                val fullUrl = "$normalizedBaseUrl$currentPath/"

                val response = client.request(fullUrl) {
                    method = HttpMethod("MKCOL")
                }

                val isSuccess = response.status == HttpStatusCode.Created ||
                        response.status == HttpStatusCode.MethodNotAllowed

                if (!isSuccess) return false
            }
            return true
        } catch (e: Exception) {
            return false
        }
    }

    /**
     * 上传本地文件 (PUT)
     */
    suspend fun uploadFile(localPath: Path, remoteFileName: String): Boolean {
        if (!FileSystem.SYSTEM.exists(localPath)) return false

        val rootPrefix = cleanRootPath
        val fileRelativeDir = remoteFileName.substringBeforeLast('/', "")

        val fullRelativeDirChain = if (fileRelativeDir.isEmpty()) {
            rootPrefix.trim('/')
        } else {
            "${rootPrefix.trim('/')}/${fileRelativeDir.trim('/')}"
        }

        if (!ensureRemoteDirChainExists(fullRelativeDirChain)) return false

        return try {
            val bytes = FileSystem.SYSTEM.read(localPath) { readByteArray() }
            val fullUrl = buildFullUrl(remoteFileName)
            val response = client.put(fullUrl) {
                setBody(bytes)
            }
            response.status.isSuccess()
        } catch (e: Exception) {
            false
        }
    }

    /**
     * 下载远端文件 (GET)
     */
    suspend fun downloadFile(remoteFileName: String, targetLocalPath: Path): Boolean {
        return try {
            val fullUrl = buildFullUrl(remoteFileName)
            val response = client.get(fullUrl)

            if (response.status.isSuccess()) {
                val byteChannel = response.bodyAsChannel()
                val buffer = ByteArray(8192)
                FileSystem.SYSTEM.write(targetLocalPath) {
                    while (!byteChannel.isClosedForRead) {
                        val read = byteChannel.readAvailable(buffer)
                        if (read <= 0) break
                        write(buffer, 0, read)
                    }
                }
                true
            } else {
                false
            }
        } catch (e: Exception) {
            false
        }
    }

    fun close() = client.close()
}