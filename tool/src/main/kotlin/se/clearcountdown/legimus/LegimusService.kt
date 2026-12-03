package se.clearcountdown.legimus

import android.util.Xml
import android.text.Html
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/** A small DAISY Online Delivery Protocol v1 bookshelf client. */
data class Book(val id: String, val title: String, val author: String)
data class Chapter(val title: String, val level: Int, val trackIndex: Int, val positionMs: Long)
data class BookAudio(val urls: List<String>, val chapters: List<Chapter>)

class LegimusService {
    companion object { const val ENDPOINT = "https://dod.mtm.se/dodServices/" }
    private val cookies = linkedMapOf<String, String>()
    private var searchListId: String? = null

    suspend fun bookshelf(endpoint: String, username: String, password: String): List<Book> = withContext(Dispatchers.IO) {
        require(endpoint.startsWith("https://")) { "Använd en säker tjänsteadress (https)." }
        val uri = URI(endpoint)
        require(uri.host != null && uri.userInfo == null) { "Ogiltig tjänsteadress." }
        cookies.clear()
        searchListId = null
        val login = call(endpoint, "logOn", "<username>${escape(username)}</username><password>${escape(password)}</password>")
        if (login.first("logOnResult") != "true") error("Inloggningen misslyckades. Kontrollera dina uppgifter.")
        // DODP v1 requires service attributes before reading-system attributes.
        call(endpoint, "getServiceAttributes", "")
        val attributes = call(endpoint, "setReadingSystemAttributes", "<readingSystemAttributes><manufacturer>Light Phone</manufacturer><model>Light Phone III</model><version>0.1.0</version><config><supportsMultipleSelections>false</supportsMultipleSelections><preferredUILanguage>sv</preferredUILanguage><supportedContentFormats><contentFormat>ANSI/NISO Z39.86-2005</contentFormat></supportedContentFormats><supportedMimeTypes><mimeType type=\"audio/mpeg\"/></supportedMimeTypes><supportedInputTypes><input type=\"TEXT_ALPHANUMERIC\"/></supportedInputTypes><requiresAudioLabels>false</requiresAudioLabels></config></readingSystemAttributes>")
        if (attributes.first("setReadingSystemAttributesResult") != "true") error("Tjänsten accepterade inte spelarens inställningar.")
        val result = call(endpoint, "getContentList", "<id>issued</id><firstItem>0</firstItem><lastItem>-1</lastItem>")
        result.books()
    }

    suspend fun audio(endpoint: String, book: Book): BookAudio = withContext(Dispatchers.IO) {
        check(cookies.isNotEmpty()) { "Logga in igen för att lyssna." }
        val id = "<contentID>${escape(book.id)}</contentID>"
        call(endpoint, "getContentMetadata", id)
        check(call(endpoint, "issueContent", id).first("issueContentResult") == "true") { "Boken kunde inte öppnas." }
        val resources = call(endpoint, "getContentResources", id).resources()
        val audio = resources.filter { it.mimeType.equals("audio/mpeg", true) || it.localURI.endsWith(".mp3", true) }
            .map { it.uri }
        check(audio.isNotEmpty()) { "Boken saknar ljudfiler som spelaren kan använda." }
        runCatching { navigation(resources, audio) }.getOrNull()?.takeIf { it.chapters.isNotEmpty() }
            ?: BookAudio(audio, audio.indices.map { Chapter("Del ${it + 1}", 1, it, 0) })
    }

    suspend fun search(query: String): List<Book> = withContext(Dispatchers.IO) {
        check(cookies.isNotEmpty()) { "Logga in igen för att söka." }
        val response = call(ENDPOINT, "getQuestions", "<userResponses><userResponse questionID=\"searchFreetext\" value=\"${escape(query)}\"/></userResponses>")
        searchListId = response.first("contentListRef")
        searchMore(0)
    }

    suspend fun searchMore(firstItem: Int): List<Book> = withContext(Dispatchers.IO) {
        val listId = searchListId ?: return@withContext emptyList()
        call(ENDPOINT, "getContentList", "<id>${escape(listId)}</id><firstItem>$firstItem</firstItem><lastItem>${firstItem + 49}</lastItem>").books()
    }

    suspend fun add(book: Book): List<Book> = withContext(Dispatchers.IO) {
        check(call(ENDPOINT, "issueContent", "<contentID>${escape(book.id)}</contentID>").first("issueContentResult") == "true") { "Boken kunde inte läggas till." }
        refresh()
    }

    suspend fun remove(book: Book): List<Book> = withContext(Dispatchers.IO) {
        check(call(ENDPOINT, "returnContent", "<contentID>${escape(book.id)}</contentID>").first("returnContentResult") == "true") { "Boken kunde inte tas bort." }
        refresh()
    }

    suspend fun refresh(): List<Book> = withContext(Dispatchers.IO) {
        call(ENDPOINT, "getContentList", "<id>issued</id><firstItem>0</firstItem><lastItem>-1</lastItem>").books()
    }

    fun signOut() { cookies.clear(); searchListId = null }

    private fun navigation(resources: List<AudioResource>, audio: List<String>): BookAudio {
        val ncc = resources.firstOrNull { it.localURI.substringAfterLast('/').equals("ncc.html", true) }
            ?: return BookAudio(audio, emptyList())
        val html = fetch(ncc.uri)
        val headings = Regex("(?is)<h([1-6])\\b[^>]*>(.*?)</h[1-6]>")
        val href = Regex("(?is)\\bhref\\s*=\\s*['\"]([^'\"]+)['\"]")
        val tags = Regex("(?s)<[^>]*>")
        val smilFiles = resources.filter { it.localURI.endsWith(".smil", true) }
            .associateBy { it.localURI.substringAfterLast('/').lowercase() }
        val audioIndices = resources.filter { it.uri in audio }.mapIndexed { index, resource ->
            resource.localURI.substringAfterLast('/').lowercase() to index
        }.toMap()
        val smilCache = mutableMapOf<String, XmlNode?>()
        val chapters = headings.findAll(html).mapNotNull { match ->
            val ref = href.find(match.groupValues[2])?.groupValues?.get(1) ?: return@mapNotNull null
            val smilName = ref.substringBefore('#').substringAfterLast('/').lowercase()
            val resource = smilFiles[smilName] ?: return@mapNotNull null
            val root = smilCache.getOrPut(smilName) { runCatching { parse(fetch(resource.uri).byteInputStream()) }.getOrNull() }
                ?: return@mapNotNull null
            val target = ref.substringAfter('#', "")
            val pars = root.all("par")
            val par = pars.firstOrNull { it.attributes["id"] == target || it.find("text")?.attributes?.get("id") == target ||
                it.find("audio")?.attributes?.get("id") == target }
                ?: root.findId(target)?.find("par")
                ?: pars.firstOrNull() ?: return@mapNotNull null
            val segment = par.find("audio") ?: return@mapNotNull null
            val audioName = segment.attributes["src"].orEmpty().substringBefore('#').substringBefore('?').substringAfterLast('/').lowercase()
            val index = audioIndices[audioName] ?: return@mapNotNull null
            val title = Html.fromHtml(tags.replace(match.groupValues[2], " "), Html.FROM_HTML_MODE_LEGACY).toString().trim()
            Chapter(title.ifBlank { "Del ${index + 1}" }, match.groupValues[1].toInt(), index,
                parseTime(segment.attributes["clip-begin"] ?: segment.attributes["clipBegin"]))
        }.distinctBy { it.trackIndex to it.positionMs }.toList()
        val audioByName = resources.filter { it.uri in audio }
            .associateBy { it.localURI.substringAfterLast('/').lowercase() }
        val orderedNames = href.findAll(html).map { it.groupValues[1].substringBefore('#').substringAfterLast('/').lowercase() }
            .filter { it in smilFiles }.distinct().flatMap { name ->
                val resource = smilFiles[name] ?: return@flatMap emptyList()
                val root = smilCache.getOrPut(name) { runCatching { parse(fetch(resource.uri).byteInputStream()) }.getOrNull() }
                    ?: return@flatMap emptyList()
                root.all("audio").map { it.attributes["src"].orEmpty().substringBefore('#').substringBefore('?').substringAfterLast('/').lowercase() }
            }.filter { it in audioByName }.distinct().toList()
        val orderedUrls = orderedNames.mapNotNull { audioByName[it]?.uri }
        if (orderedUrls.size != audio.size) return BookAudio(audio, chapters)
        val newIndices = orderedUrls.withIndex().associate { it.value to it.index }
        return BookAudio(orderedUrls, chapters.map { it.copy(trackIndex = newIndices[audio[it.trackIndex]] ?: it.trackIndex) })
    }

    private fun fetch(uri: String): String {
        check(uri.startsWith("https://")) { "Ogiltig bokresurs." }
        val connection = URL(uri).openConnection() as HttpURLConnection
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        try {
            check(connection.responseCode in 200..299) { "Bokresursen kunde inte hämtas." }
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally { connection.disconnect() }
    }

    private fun parseTime(value: String?): Long {
        val clean = value.orEmpty().removePrefix("npt=").removeSuffix("s")
        val parts = clean.split(':')
        val seconds = when (parts.size) {
            1 -> parts[0].toDoubleOrNull()
            2 -> parts[0].toDoubleOrNull()?.times(60)?.plus(parts[1].toDoubleOrNull() ?: return 0)
            3 -> parts[0].toDoubleOrNull()?.times(3600)?.plus((parts[1].toDoubleOrNull() ?: return 0) * 60)?.plus(parts[2].toDoubleOrNull() ?: return 0)
            else -> null
        }
        return ((seconds ?: 0.0) * 1000).toLong().coerceAtLeast(0)
    }

    private fun call(endpoint: String, operation: String, args: String): XmlNode {
        val body = """<?xml version="1.0" encoding="utf-8"?><soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/"><soap:Body><$operation xmlns="http://www.daisy.org/ns/daisy-online/">$args</$operation></soap:Body></soap:Envelope>"""
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 20000
            doOutput = true
            setRequestProperty("Content-Type", "text/xml; charset=utf-8")
            setRequestProperty("SOAPAction", "\"/$operation\"")
            if (cookies.isNotEmpty()) setRequestProperty("Cookie", cookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            connection.headerFields.entries.filter { it.key?.equals("Set-Cookie", ignoreCase = true) == true }
                .flatMap { it.value.orEmpty() }.forEach { header ->
                    val pair = header.substringBefore(';').split('=', limit = 2)
                    if (pair.size == 2 && pair[0].isNotBlank()) cookies[pair[0]] = pair[1]
                }
            val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
            val root = stream?.use { parse(it) } ?: error("Tjänsten svarade inte.")
            root.find("Fault")?.let { error(it.first("faultstring") ?: "DAISY Online-fel") }
            if (connection.responseCode !in 200..299) error("Tjänsten svarade med ${connection.responseCode}.")
            return root
        } finally { connection.disconnect() }
    }
}

private fun escape(value: String) = value.replace("&", "&amp;").replace("<", "&lt;")
    .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")

private data class AudioResource(val uri: String, val localURI: String, val mimeType: String)

private data class XmlNode(val name: String, val attributes: Map<String, String> = emptyMap(), val children: MutableList<XmlNode> = mutableListOf(), var text: String = "") {
    fun find(target: String): XmlNode? = if (name == target) this else children.firstNotNullOfOrNull { it.find(target) }
    fun findId(id: String): XmlNode? = if (id.isNotEmpty() && attributes["id"] == id) this
        else children.firstNotNullOfOrNull { it.findId(id) }
    fun all(target: String): List<XmlNode> = (if (name == target) listOf(this) else emptyList()) + children.flatMap { it.all(target) }
    fun first(target: String): String? = find(target)?.text?.trim()?.ifBlank { null }
    fun books(): List<Book> {
        val items = mutableListOf<XmlNode>()
        fun visit(node: XmlNode) { if (node.name == "contentItem") items += node else node.children.forEach(::visit) }
        visit(this)
        return items.mapNotNull { item ->
            val id = item.attributes["id"] ?: item.first("id") ?: item.first("contentID") ?: return@mapNotNull null
            Book(id, item.find("label")?.first("text") ?: item.first("title") ?: id, item.first("creator") ?: item.first("author") ?: "")
        }.distinctBy { it.id }
    }
    fun resources(): List<AudioResource> {
        val result = mutableListOf<AudioResource>()
        fun visit(node: XmlNode) {
            if (node.name == "resource") {
                val uri = node.attributes["uri"].orEmpty()
                if (uri.startsWith("https://")) result += AudioResource(uri, node.attributes["localURI"].orEmpty(), node.attributes["mimeType"].orEmpty())
            } else node.children.forEach(::visit)
        }
        visit(this)
        return result
    }
}

private fun parse(stream: java.io.InputStream): XmlNode {
    val parser = Xml.newPullParser().apply { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true); setInput(stream, "UTF-8") }
    val root = XmlNode("root")
    val stack = mutableListOf(root)
    while (parser.eventType != XmlPullParser.END_DOCUMENT) {
        when (parser.eventType) {
            XmlPullParser.START_TAG -> {
                val node = XmlNode(parser.name, (0 until parser.attributeCount).associate { parser.getAttributeName(it) to parser.getAttributeValue(it) })
                stack.last().children += node
                stack += node
            }
            XmlPullParser.TEXT -> stack.last().text += parser.text
            XmlPullParser.END_TAG -> if (stack.size > 1) stack.removeAt(stack.lastIndex)
        }
        parser.next()
    }
    return root
}
