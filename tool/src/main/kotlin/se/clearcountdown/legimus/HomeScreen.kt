package se.clearcountdown.legimus

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.thelightphone.sdk.InitialScreen
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.audio.DefaultLightAudio
import com.thelightphone.sdk.audio.LightAudioErrorKind
import com.thelightphone.sdk.ui.*

@InitialScreen
class HomeScreen(private val activity: SealedLightActivity) : LightScreen<Unit, LegimusViewModel>(activity) {
    override val viewModelClass = LegimusViewModel::class.java
    override fun createViewModel() = LegimusViewModel(lightContext.dataStore, DefaultLightAudio(activity),
        previewMode = lightContext.filesDir.resolve("screenshot-fixture").exists())

    @Composable override fun Content() {
        val page by viewModel.page.collectAsState()
        val size by viewModel.size.collectAsState()
        val level by viewModel.chapterLevel.collectAsState()
        val books by viewModel.books.collectAsState()
        val results by viewModel.results.collectAsState()
        val hasMore by viewModel.hasMore.collectAsState()
        val query by viewModel.query.collectAsState()
        val selected by viewModel.selected.collectAsState()
        val removing by viewModel.removing.collectAsState()
        val loading by viewModel.loading.collectAsState()
        val message by viewModel.message.collectAsState()
        val signedIn by viewModel.signedIn.collectAsState()
        val playing by viewModel.playing.collectAsState()
        val playbackError by viewModel.playbackError.collectAsState()
        val position by viewModel.displayPosition.collectAsState()
        val duration by viewModel.displayDuration.collectAsState()
        val colors by LightThemeController.colors.collectAsState()
        if (page in listOf(Page.InputUsername, Page.InputPassword, Page.SearchInput)) {
            key(page) {
                LightTheme(colors = colors) {
                    SwedishInput(
                        title = when (page) { Page.InputUsername -> "Användarnamn"; Page.InputPassword -> "Lösenord"; else -> "Sök böcker" },
                        state = rememberTextFieldState(when (page) { Page.InputUsername -> viewModel.username.value; Page.InputPassword -> viewModel.password.value; else -> query }),
                        secret = page == Page.InputPassword,
                        submitLabel = if (page == Page.SearchInput) "SÖK" else "SPARA",
                        onBack = { viewModel.onBackPressed() },
                        onSave = { value ->
                            when (page) {
                                Page.InputUsername -> { viewModel.username.value = value; viewModel.page.value = Page.Login }
                                Page.InputPassword -> { viewModel.password.value = value; viewModel.page.value = Page.Login }
                                else -> { viewModel.query.value = value; viewModel.search() }
                            }
                        },
                    )
                }
            }
            return
        }
        LightTheme(colors = colors, typography = rememberLightTypography().forLegimus(size)) {
            Column(Modifier.fillMaxSize().background(LightThemeTokens.colors.background)) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(icon = LightIcons.BACK, contentDescription = "Tillbaka", onClick = {
                        if (!viewModel.onBackPressed()) goBack()
                    }),
                    rightButton = if (page == Page.Shelf) LightBarButton.LightIcon(
                        icon = LightIcons.SETTINGS, contentDescription = "Inställningar",
                        onClick = { viewModel.page.value = Page.Settings },
                    ) else null,
                    center = LightTopBarCenter.Text(when (page) {
                        Page.Shelf -> "Legimus"; Page.Settings -> "Inställningar"; Page.TextSize -> "Textstorlek"
                        Page.ChapterLevel -> "Navigeringsnivå"; Page.Login -> "Logga in"; Page.Manage -> "Hantera böcker"
                        Page.Search -> "Sök böcker"; Page.Remove -> "Ta bort"; Page.Book -> "Bok"; Page.Player -> "Spelare"
                        else -> "Legimus"
                    }),
                )
                key(page) {
                    LightScrollView(Modifier.weight(1f).padding(horizontal = 1f.gridUnitsAsDp())) {
                        when (page) {
                            Page.Shelf -> {
                                when {
                                    loading && !signedIn -> LightText("Loggar in…", variant = LightTextVariant.Copy)
                                    !signedIn -> {
                                        LightText("Din bokhylla", variant = LightTextVariant.Heading)
                                        LightText("Logga in för att se dina böcker.", variant = LightTextVariant.Copy)
                                        ShelfRow("Logga in") { viewModel.page.value = Page.Login }
                                    }
                                    books.isEmpty() -> LightText("Din bokhylla är tom.", variant = LightTextVariant.Copy)
                                    else -> books.forEach { book -> key(book.id) {
                                        ShelfRow(book.title, detail = book.author.ifBlank { null }, bold = true) { viewModel.open(book) }
                                    } }
                                }
                            }
                            Page.Settings -> {
                                ShelfRow("Textstorlek", detail = size.label) { viewModel.page.value = Page.TextSize }
                                ShelfRow("Navigeringsnivå", detail = "Nivå $level") { viewModel.openChapterLevel() }
                                ShelfRow("Hantera böcker") { viewModel.page.value = if (signedIn) Page.Manage else Page.Login }
                                ShelfRow(if (signedIn) "Logga ut" else "Logga in") {
                                    if (signedIn) viewModel.signOut() else viewModel.page.value = Page.Login
                                }
                            }
                            Page.TextSize -> TextSize.entries.forEach { option ->
                                ShelfRow(option.label, status = if (size == option) "Vald" else null) { viewModel.setSize(option) }
                            }
                            Page.ChapterLevel -> {
                                LightText("Pilarna hoppar mellan rubriker på vald nivå och högre.", variant = LightTextVariant.Detail)
                                (1..6).forEach { option -> ShelfRow("Nivå $option", status = if (level == option) "Vald" else null) {
                                    viewModel.setChapterLevel(option)
                                } }
                            }
                            Page.Login -> {
                                ShelfRow("Användarnamn", detail = viewModel.username.value.ifBlank { "Ange användarnamn" }) { viewModel.page.value = Page.InputUsername }
                                ShelfRow("Lösenord", detail = if (viewModel.password.value.isBlank()) "Ange lösenord" else "••••••") { viewModel.page.value = Page.InputPassword }
                                ShelfRow(if (loading) "Ansluter…" else "Logga in") { if (!loading) viewModel.login() }
                            }
                            Page.Manage -> {
                                ShelfRow("Sök och lägg till") { viewModel.page.value = Page.SearchInput }
                                books.forEach { book -> key(book.id) {
                                    ShelfRow(book.title, status = "Ta bort") { viewModel.removing.value = book; viewModel.page.value = Page.Remove }
                                } }
                            }
                            Page.Remove -> {
                                LightText("Ta bort ${removing?.title.orEmpty()} från bokhyllan?", variant = LightTextVariant.Copy)
                                ShelfRow(if (loading) "Tar bort…" else "Ta bort") { if (!loading) viewModel.remove() }
                                ShelfRow("Behåll") { viewModel.onBackPressed() }
                            }
                            Page.Search -> {
                                LightTextField(label = "Bok", value = query, placeholder = "Skriv en titel", onClick = { viewModel.page.value = Page.SearchInput })
                                when {
                                    loading && results.isEmpty() -> LightText("Söker…", variant = LightTextVariant.Copy)
                                    message != null && results.isEmpty() -> ShelfRow("Försök igen") { viewModel.search() }
                                    query.isNotBlank() && results.isEmpty() -> LightText("Inga träffar. Prova en annan titel.", variant = LightTextVariant.Copy)
                                }
                                results.forEach { book -> key(book.id) {
                                    val added = books.any { it.id == book.id }
                                    ShelfRow(book.title, status = if (added) "Tillagd" else "Lägg till", detail = book.author.ifBlank { null }) {
                                        if (!added && !loading) viewModel.add(book)
                                    }
                                } }
                                if (hasMore) ShelfRow(if (loading) "Hämtar…" else "Visa fler träffar") {
                                    if (!loading) viewModel.more()
                                }
                            }
                            Page.Book -> selected?.let { book ->
                                LightText(book.title, variant = LightTextVariant.Heading)
                                if (book.author.isNotBlank()) LightText(book.author, variant = LightTextVariant.Detail)
                            }
                            Page.Player -> selected?.let { book ->
                                LightText(book.title, variant = LightTextVariant.Heading)
                                if (book.author.isNotBlank()) LightText(book.author, variant = LightTextVariant.Detail)
                                viewModel.currentChapter()?.let { chapter ->
                                    LightText(chapter.title, variant = LightTextVariant.Copy,
                                        modifier = Modifier.padding(top = 1f.gridUnitsAsDp()))
                                }
                                Progress(position, duration)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    LightText(clock(position), variant = LightTextVariant.Detail)
                                    LightText(clock(duration), variant = LightTextVariant.Detail)
                                }
                                LightText(if (playing) "Spelar" else "Pausad", variant = LightTextVariant.Detail)
                                playbackError?.let { error ->
                                    LightText(when (error.kind) {
                                        LightAudioErrorKind.Source -> "Kunde inte hämta ljudet. Kontrollera anslutningen."
                                        LightAudioErrorKind.Unsupported -> "Ljudformatet kan inte spelas."
                                        LightAudioErrorKind.Output -> "Ljudutgången är inte tillgänglig."
                                        LightAudioErrorKind.Unknown -> "Uppspelningen avbröts."
                                    }, variant = LightTextVariant.Detail)
                                    ShelfRow(if (loading) "Öppnar…" else "Försök igen") {
                                        if (!loading) viewModel.retryPlayback()
                                    }
                                }
                                LightText("Navigeringsnivå $level", variant = LightTextVariant.Detail)
                            }
                            else -> Unit
                        }
                        if (page != Page.Search) message?.let { LightText(it, variant = LightTextVariant.Detail) }
                        if (page == Page.Search && message != null) LightText(message.orEmpty(), variant = LightTextVariant.Detail)
                    }
                }
                when (page) {
                    Page.Book -> LightBottomBar(items = listOf(LightBarButton.Text(
                        if (loading) "ÖPPNAR…" else "SPELA", enabled = !loading, onClick = viewModel::play,
                    )))
                    Page.Player -> {
                        LightBottomBar(items = listOf(
                            LightBarButton.Text("←", contentDescription = "Föregående kapitel", onClick = { viewModel.navigateChapter(false) }),
                            LightBarButton.Text("→", contentDescription = "Nästa kapitel", onClick = { viewModel.navigateChapter(true) }),
                        ))
                        LightBottomBar(items = listOf(
                            LightBarButton.LightIcon(LightIcons.SKIP_BACKWARD_FIFTEEN, contentDescription = "15 sekunder bakåt", onClick = { viewModel.seek(-15_000) }),
                            LightBarButton.LightIcon(if (playing) LightIcons.PAUSE else LightIcons.PLAY,
                                contentDescription = if (playing) "Pausa" else "Spela", onClick = viewModel::togglePlayback),
                            LightBarButton.LightIcon(LightIcons.SKIP_FORWARD_FIFTEEN, contentDescription = "15 sekunder framåt", onClick = { viewModel.seek(15_000) }),
                        ))
                    }
                    else -> Unit
                }
            }
        }
    }
}

@Composable private fun Progress(position: Long, duration: Long) {
    val fraction = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Box(Modifier.fillMaxWidth().padding(top = 2f.gridUnitsAsDp(), bottom = 0.5f.gridUnitsAsDp())
        .height(3.dp).background(LightThemeTokens.colors.contentSecondary)) {
        Box(Modifier.fillMaxWidth(fraction).height(3.dp).background(LightThemeTokens.colors.content))
    }
}

private fun clock(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

@Composable private fun ShelfRow(label: String, status: String? = null, detail: String? = null,
                                  bold: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { role = Role.Button }
        .lightClickable(onClick = onClick).heightIn(min = 4f.gridUnitsAsDp())
        .padding(horizontal = 1f.gridUnitsAsDp(), vertical = 0.5f.gridUnitsAsDp()),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f)) {
            val typography = LightThemeTokens.typography
            LightTheme(colors = LightThemeTokens.colors,
                typography = if (bold) typography.copy(copy = typography.copy.copy(fontWeight = FontWeight.Bold)) else typography) {
                LightText(label, variant = LightTextVariant.Copy)
            }
            detail?.let { LightText(it, variant = LightTextVariant.Detail) }
        }
        status?.let { LightText(it, variant = LightTextVariant.Fine,
            modifier = Modifier.padding(start = 0.5f.gridUnitsAsDp())) }
    }
}
