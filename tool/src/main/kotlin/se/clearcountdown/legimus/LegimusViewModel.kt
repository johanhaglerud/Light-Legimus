package se.clearcountdown.legimus

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.audio.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

enum class Page { Shelf, Settings, TextSize, Login, InputEndpoint, InputUsername, InputPassword, Book, Player }
enum class TextSize(val label: String, val scale: Float) { Standard("Standard", 1f), Large("Större", 1.2f), Largest("Störst", 1.4f) }

class LegimusViewModel(private val data: DataStore<Preferences>, audio: LightAudio) : LightViewModel<Unit>() {
    private val service = LegimusService()
    private val player = audio.newPlayer(LightPlayerSpec(usage = LightAudioUsage.Speech, playback = LightAudioPlayback.Detached, cache = null))
    private val sizeKey = stringPreferencesKey("legimus_text_size")
    val page = MutableStateFlow(Page.Shelf)
    val size = MutableStateFlow(TextSize.Standard)
    val books = MutableStateFlow<List<Book>>(emptyList())
    val selected = MutableStateFlow<Book?>(null)
    val loading = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    val signedIn = MutableStateFlow(false)
    val endpoint = MutableStateFlow("https://dod.mtm.se/dodServices/")
    val username = MutableStateFlow("")
    val password = MutableStateFlow("")
    val playing = player.isPlaying
    val position = player.positionMs
    val duration = player.durationMs
    val track = player.currentMediaItemIndex

    init {
        viewModelScope.launch { data.data.map { it[sizeKey] }.collect { saved ->
            size.value = TextSize.entries.firstOrNull { it.name == saved } ?: TextSize.Standard
        } }
    }

    fun setSize(value: TextSize) { viewModelScope.launch { data.edit { it[sizeKey] = value.name }; size.value = value; page.value = Page.Settings } }
    fun login() {
        if (endpoint.value.isBlank() || username.value.isBlank() || password.value.isBlank()) {
            message.value = "Fyll i tjänsteadress, användarnamn och lösenord."
            return
        }
        viewModelScope.launch {
            loading.value = true; message.value = null
            try {
                books.value = service.bookshelf(endpoint.value.trim(), username.value.trim(), password.value)
                signedIn.value = true
                password.value = ""
                page.value = Page.Shelf
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message.value = e.message ?: "Kunde inte hämta bokhyllan." }
            finally { loading.value = false }
        }
    }
    fun signOut() { books.value = emptyList(); signedIn.value = false; password.value = ""; page.value = Page.Settings }
    fun open(book: Book) { selected.value = book; message.value = null; page.value = Page.Book }
    fun play() {
        val book = selected.value ?: return
        viewModelScope.launch {
            loading.value = true; message.value = null
            try {
                val resources = service.audio(endpoint.value, book)
                check(player.awaitReady()) { "Ljudspelaren är inte tillgänglig." }
                player.setMediaQueue(resources.urls.mapIndexed { index, url ->
                    LightAudioItem(id = "${book.id}:$index", source = LightAudioSource.UrlSource(url),
                        usage = LightAudioUsage.Speech, metadata = LightMediaMetadata(book.title, book.author))
                })
                page.value = Page.Player
                player.play()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message.value = e.message ?: "Kunde inte spela boken." }
            finally { loading.value = false }
        }
    }
    fun togglePlayback() { if (playing.value) player.pause() else player.play() }
    fun seek(deltaMs: Long) { player.seekTo((position.value + deltaMs).coerceIn(0, duration.value.coerceAtLeast(0))) }
    override fun onBackPressed(): Boolean {
        page.value = when (page.value) {
            Page.Shelf -> return false
            Page.Settings, Page.Book -> Page.Shelf
            Page.Player -> Page.Book
            Page.TextSize, Page.Login -> Page.Settings
            Page.InputEndpoint, Page.InputUsername, Page.InputPassword -> Page.Login
        }
        message.value = null
        return true
    }
    override fun onCleared() { player.release(); super.onCleared() }
}
