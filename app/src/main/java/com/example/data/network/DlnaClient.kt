package com.example.data.network

import android.content.Context
import android.net.wifi.WifiManager
import android.util.Xml
import com.example.data.model.DlnaDevice
import com.example.data.model.DlnaMediaEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.TimeUnit

object DlnaClient {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun discoverMediaServers(context: Context, timeoutMs: Int = 3500): List<DlnaDevice> =
        withContext(Dispatchers.IO) {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val multicastLock = runCatching {
                wifiManager?.createMulticastLock("AuraPlayDlnaLock")?.apply {
                    setReferenceCounted(true)
                    acquire()
                }
            }.getOrNull()

            val discoveredLocations = linkedSetOf<String>()
            try {
                val searchPacket = (
                    "M-SEARCH * HTTP/1.1\r\n" +
                        "HOST: 239.255.255.250:1900\r\n" +
                        "MAN: \"ssdp:discover\"\r\n" +
                        "MX: 2\r\n" +
                        "ST: urn:schemas-upnp-org:device:MediaServer:1\r\n\r\n"
                    ).toByteArray(Charsets.UTF_8)

                DatagramSocket().use { socket ->
                    socket.soTimeout = 700
                    val group = InetAddress.getByName("239.255.255.250")
                    val sendPacket = DatagramPacket(searchPacket, searchPacket.size, group, 1900)
                    socket.send(sendPacket)

                    val deadline = System.currentTimeMillis() + timeoutMs
                    val buffer = ByteArray(4096)
                    while (System.currentTimeMillis() < deadline) {
                        val recv = DatagramPacket(buffer, buffer.size)
                        try {
                            socket.receive(recv)
                            val response = String(recv.data, 0, recv.length, Charsets.UTF_8)
                            val location = response.lines()
                                .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
                                ?.substringAfter(":")
                                ?.trim()
                            if (!location.isNullOrBlank()) {
                                discoveredLocations.add(location)
                            }
                        } catch (_: SocketTimeoutException) {
                            // Continue until deadline
                        }
                    }
                }
            } catch (_: Exception) {
                // Network may not support multicast in emulator/offline environments
            } finally {
                runCatching { multicastLock?.release() }
            }

            discoveredLocations.mapNotNull { loc -> fetchDeviceDescription(loc) }
        }

    private fun fetchDeviceDescription(locationUrl: String): DlnaDevice? {
        return runCatching {
            val request = Request.Builder().url(locationUrl).get().build()
            val xmlBody = httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string() ?: return null
            }

            var friendlyName = ""
            var manufacturer = ""
            var udn = locationUrl
            var inContentDir = false
            var controlUrlPath = ""
            var currentTag = ""

            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(xmlBody))

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> currentTag = parser.name.orEmpty()
                    XmlPullParser.TEXT -> {
                        val text = parser.text?.trim().orEmpty()
                        if (text.isNotEmpty()) {
                            when (currentTag) {
                                "friendlyName" -> if (friendlyName.isEmpty()) friendlyName = text
                                "manufacturer" -> if (manufacturer.isEmpty()) manufacturer = text
                                "UDN" -> udn = text
                                "serviceType" -> if (text.contains("ContentDirectory", ignoreCase = true)) {
                                    inContentDir = true
                                }
                                "controlURL" -> if (inContentDir && controlUrlPath.isEmpty()) {
                                    controlUrlPath = text
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name == "service") inContentDir = false
                        currentTag = ""
                    }
                }
                event = parser.next()
            }

            if (controlUrlPath.isBlank()) return null
            val base = URL(locationUrl)
            val resolvedControlUrl = URL(base, controlUrlPath).toString()
            DlnaDevice(
                id = udn,
                friendlyName = friendlyName.ifBlank { base.host },
                manufacturer = manufacturer.ifBlank { "UPnP Media Server" },
                locationUrl = locationUrl,
                controlUrl = resolvedControlUrl
            )
        }.getOrNull()
    }

    suspend fun browseContainer(
        device: DlnaDevice,
        objectId: String = "0"
    ): Result<List<DlnaMediaEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val soapBody = """
                <?xml version="1.0" encoding="utf-8"?>
                <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
                  <s:Body>
                    <u:Browse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1">
                      <ObjectID>$objectId</ObjectID>
                      <BrowseFlag>BrowseDirectChildren</BrowseFlag>
                      <Filter>*</Filter>
                      <StartingIndex>0</StartingIndex>
                      <RequestedCount>100</RequestedCount>
                      <SortCriteria></SortCriteria>
                    </u:Browse>
                  </s:Body>
                </s:Envelope>
            """.trimIndent()

            val request = Request.Builder()
                .url(device.controlUrl)
                .header("SOAPACTION", "\"urn:schemas-upnp-org:service:ContentDirectory:1#Browse\"")
                .post(soapBody.toRequestBody("text/xml; charset=utf-8".toMediaType()))
                .build()

            val responseXml = httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) error("DLNA server returned HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }

            val didlXml = extractResultTag(responseXml)
            parseDidlLite(didlXml)
        }
    }

    private fun extractResultTag(soapXml: String): String {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(soapXml))
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name.equals("Result", ignoreCase = true)) {
                return parser.nextText().orEmpty()
            }
            event = parser.next()
        }
        return ""
    }

    private fun parseDidlLite(didlXml: String): List<DlnaMediaEntry> {
        if (didlXml.isBlank()) return emptyList()
        val entries = mutableListOf<DlnaMediaEntry>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(didlXml))

        var isContainer = false
        var objId = ""
        var parentId = ""
        var title = ""
        var streamUrl = ""
        var mimeType = ""
        var duration = ""
        var size = 0L
        var currentTag = ""

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name.orEmpty().substringAfter(":")
                    currentTag = name
                    if (name == "container" || name == "item") {
                        isContainer = name == "container"
                        objId = parser.getAttributeValue(null, "id").orEmpty()
                        parentId = parser.getAttributeValue(null, "parentID").orEmpty()
                        title = ""
                        streamUrl = ""
                        mimeType = ""
                        duration = ""
                        size = 0L
                    } else if (name == "res") {
                        val protocolInfo = parser.getAttributeValue(null, "protocolInfo").orEmpty()
                        val parts = protocolInfo.split(":")
                        if (parts.size >= 3) mimeType = parts[2]
                        duration = parser.getAttributeValue(null, "duration").orEmpty()
                        size = parser.getAttributeValue(null, "size")?.toLongOrNull() ?: 0L
                    }
                }
                XmlPullParser.TEXT -> {
                    val text = parser.text?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        when (currentTag) {
                            "title" -> title = text
                            "res" -> if (streamUrl.isEmpty()) streamUrl = text
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val name = parser.name.orEmpty().substringAfter(":")
                    if (name == "container" || name == "item") {
                        if (title.isNotBlank() && (isContainer || streamUrl.isNotBlank())) {
                            entries.add(
                                DlnaMediaEntry(
                                    objectId = objId,
                                    parentId = parentId,
                                    title = title,
                                    isContainer = isContainer,
                                    streamUrl = streamUrl,
                                    mimeType = mimeType,
                                    durationLabel = duration,
                                    sizeBytes = size
                                )
                            )
                        }
                    }
                    currentTag = ""
                }
            }
            event = parser.next()
        }
        return entries.sortedWith(compareByDescending<DlnaMediaEntry> { it.isContainer }.thenBy { it.title.lowercase() })
    }
}
