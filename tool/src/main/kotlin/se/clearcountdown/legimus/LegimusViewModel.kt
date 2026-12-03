package se.clearcountdown.legimus

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.audio.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

enum class Page { Shelf, Settings, TextSize, ChapterLevel, Login, InputUsername, InputPassword, Manage, Search, SearchInput, Remove, Book, Player }
enum class TextSize(val label: String, val scale: Float) { Standard("Standard", 1f), Large("Större", 1.2f), Largest("Störst", 1.4f) }

class LegimusViewModel(private val data: DataStore<Preferences>, audio: LightAudio) : LightViewModel<Unit>() {
    private val service = LegimusService()
    private val credentials = CredentialStore(data)
    private val player = audio.newPlayer(LightPlayerSpec(usage = LightAudioUsage.Speech, playback = LightAudioPlayback.Detached, cache = null))
    private val sizeKey = stringPreferencesKey("legimus_text_size")
    private val chapterKey = stringPreferencesKey("legimus_chapter_level")
    val page = MutableStateFlow(Page.Shelf)
    val size = MutableStateFlow(TextSize.Standard)
    val chapterLevel = MutableStateFlow(2)
    val books = MutableStateFlow<List<Book>>(emptyList())
    val results = MutableStateFlow<List<Book>>(emptyList())
    val hasMore = MutableStateFlow(false)
    val query = MutableStateFlow("")
    val selected = MutableStateFlow<Book?>(null)
    val removing = MutableStateFlow<Book?>(null)
    val chapters = MutableStateFlow<List<Chapter>>(emptyList())
    val loading = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    val signedIn = MutableStateFlow(false)
    val username = MutableStateFlow("")
    val password = MutableStateFlow("")
    val playing = player.isPlaying
    val position = player.positionMs
    val duration = player.durationMs
    val track = player.currentMediaItemIndex
    private var loadedBookId: String? = null
    private var chapterLevelOrigin = Page.Settings

    init {
        viewModelScope.launch { data.data.map { it[sizeKey] }.collect { saved ->
            size.value = TextSize.entries.firstOrNull { it.name == saved } ?: TextSize.Standard
        } }
        viewModelScope.launch { data.data.map { it[chapterKey] }.collect { saved ->
            chapterLevel.value = saved?.toIntOrNull()?.coerceIn(1, 6) ?: 2
        } }
        viewModelScope.launch {
            val saved = credentials.load() ?: return@launch
            username.value = saved.first
            loading.value = true
            try {
                books.value = service.bookshelf(LegimusService.ENDPOINT, saved.first, saved.second)
                signedIn.value = true
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message.value = "Automatisk inloggning misslyckades. Logga in igen." }
            finally { loading.value = false }
        }
        viewModelScope.launch {
            while (true) {
                delay(10_000)
                savePosition()
            }
        }
    }

    fun setSize(value: TextSize) { viewModelScope.launch { data.edit { it[sizeKey] = value.name }; size.value = value; page.value = Page.Settings } }
    fun openChapterLevel() { chapterLevelOrigin = page.value; page.value = Page.ChapterLevel }
    fun setChapterLevel(value: Int) { viewModelScope.launch { data.edit { it[chapterKey] = value.toString() }; chapterLevel.value = value; page.value = chapterLevelOrigin } }
    fun login() {
        if (username.value.isBlank() || password.value.isBlank()) {
            message.value = "Fyll i användarnamn och lösenord."
            return
        }
        viewModelScope.launch {
            loading.value = true; message.value = null
            try {
                val account = username.value.trim()
                books.value = service.bookshelf(LegimusService.ENDPOINT, account, password.value)
                credentials.save(account, password.value)
                signedIn.value = true
                password.value = ""
                page.value = Page.Shelf
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message.value = e.message ?: "Kunde inte hämta bokhyllan." }
            finally { loading.value = false }
        }
    }
    fun signOut() {
        val lastBook = loadedBookId
        val lastIndex = track.value
        val lastPosition = position.value
        if (lastBook != null && lastIndex >= 0) viewModelScope.launch { savePosition(lastBook, lastIndex, lastPosition) }
        player.stop(); service.signOut(); loadedBookId = null
        books.value = emptyList(); results.value = emptyList(); signedIn.value = false
        password.value = ""; username.value = ""; page.value = Page.Settings
        viewModelScope.launch { credentials.clear() }
    }
    fun search() {
        val clean = query.value.trim()
        if (clean.length < 2) { message.value = "Skriv minst två tecken."; return }
        viewModelScope.launch {
            loading.value = true; message.value = null; results.value = emptyList(); page.value = Page.Search
            try { results.value = service.search(clean); hasMore.value = results.value.size == 50 }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { message.value = e.message ?: "Sökningen misslyckades." }
            finally { loading.value = false }
        }
    }
    fun more() { if (loading.value || !hasMore.value) return; viewModelScope.launch {
        loading.value = true; message.value = null
        try {
            val next = service.searchMore(results.value.size)
            results.value = (results.value + next).distinctBy { it.id }
            hasMore.value = next.size == 50
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { message.value = e.message ?: "Kunde inte visa fler böcker." }
        finally { loading.value = false }
    } }
    fun add(book: Book) { viewModelScope.launch {
        loading.value = true; message.value = null
        try { books.value = service.add(book); message.value = "Tillagd i bokhyllan." }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { message.value = e.message ?: "Kunde inte lägga till boken." }
        finally { loading.value = false }
    } }
    fun remove() { val book = removing.value ?: return; viewModelScope.launch {
        loading.value = true; message.value = null
        try {
            if (loadedBookId == book.id) { player.stop(); loadedBookId = null; chapters.value = emptyList() }
            books.value = service.remove(book); removing.value = null; page.value = Page.Manage
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { message.value = e.message ?: "Kunde inte ta bort boken." }
        finally { loading.value = false }
    } }
    fun open(book: Book) { selected.value = book; message.value = null; page.value = Page.Book }
    fun play() {
        val book = selected.value ?: return
        if (loadedBookId == book.id) { page.value = Page.Player; player.play(); return }
        viewModelScope.launch {
            loading.value = true; message.value = null
            try {
                val resources = service.audio(LegimusService.ENDPOINT, book)
                check(player.awaitReady()) { "Ljudspelaren är inte tillgänglig." }
                savePosition()
                val saved = data.data.first()[progressKey(book.id)]?.split(':')
                val savedIndex = saved?.getOrNull(0)?.toIntOrNull()?.takeIf { it in resources.urls.indices } ?: 0
                val savedPosition = saved?.getOrNull(1)?.toLongOrNull()?.coerceAtLeast(0) ?: 0L
                player.setMediaQueue(resources.urls.mapIndexed { index, url ->
                    LightAudioItem(id = "${book.id}:$index", source = LightAudioSource.UrlSource(url),
                        usage = LightAudioUsage.Speech, metadata = LightMediaMetadata(book.title, book.author))
                }, startIndex = savedIndex)
                if (savedPosition > 0) player.seekTo(savedIndex, savedPosition)
                chapters.value = resources.chapters
                loadedBookId = book.id
                page.value = Page.Player
                player.play()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message.value = e.message ?: "Kunde inte spela boken." }
            finally { loading.value = false }
        }
    }
    fun currentChapter(): Chapter? = chapters.value.lastOrNull { it.trackIndex < track.value ||
        (it.trackIndex == track.value && it.positionMs <= position.value) }
    fun navigateChapter(forward: Boolean) {
        val options = chapters.value.filter { it.level <= chapterLevel.value }
        if (options.isEmpty()) return
        val current = options.indexOfLast { it.trackIndex < track.value ||
            (it.trackIndex == track.value && it.positionMs <= position.value) }
        val target = if (forward) options.getOrNull(current + 1)
            else if (current >= 0 && options[current].trackIndex == track.value && position.value - options[current].positionMs > 3000) options[current]
            else options.getOrNull(current - 1)
        target?.let { player.seekTo(it.trackIndex, it.positionMs) }
    }
    fun togglePlayback() { if (playing.value) player.pause() else player.play() }
    fun seek(deltaMs: Long) { player.seekTo((position.value + deltaMs).coerceIn(0, duration.value.coerceAtLeast(0))) }
    private fun progressKey(id: String) = stringPreferencesKey("legimus_progress_$id")
    private suspend fun savePosition() {
        val id = loadedBookId ?: return
        val index = track.value.takeIf { it >= 0 } ?: return
        val at = position.value.coerceAtLeast(0)
        savePosition(id, index, at)
    }
    private suspend fun savePosition(id: String, index: Int, at: Long) {
        data.edit { it[progressKey(id)] = "$index:$at" }
    }
    override fun onBackPressed(): Boolean {
        page.value = when (page.value) {
            Page.Shelf -> return false
            Page.Settings, Page.Book -> Page.Shelf
            Page.Player -> Page.Book
            Page.TextSize, Page.Login, Page.Manage -> Page.Settings
            Page.ChapterLevel -> chapterLevelOrigin
            Page.InputUsername, Page.InputPassword -> Page.Login
            Page.Search, Page.Remove -> Page.Manage
            Page.SearchInput -> Page.Search
        }
        message.value = null
        return true
    }
    override fun onCleared() { player.release(); super.onCleared() }
}
