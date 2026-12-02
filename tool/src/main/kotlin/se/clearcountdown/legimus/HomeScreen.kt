package se.clearcountdown.legimus

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.thelightphone.sdk.InitialScreen
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.rememberKeyboardOptions
import com.thelightphone.sdk.ui.*

@InitialScreen
class HomeScreen(private val activity: SealedLightActivity) : LightScreen<Unit, LegimusViewModel>(activity) {
    override val viewModelClass = LegimusViewModel::class.java
    override fun createViewModel() = LegimusViewModel(lightContext.dataStore)

    @Composable override fun Content() {
        val page by viewModel.page.collectAsState()
        val size by viewModel.size.collectAsState()
        val books by viewModel.books.collectAsState()
        val selected by viewModel.selected.collectAsState()
        val loading by viewModel.loading.collectAsState()
        val message by viewModel.message.collectAsState()
        val signedIn by viewModel.signedIn.collectAsState()
        val colors by LightThemeController.colors.collectAsState()
        if (page in listOf(Page.InputEndpoint, Page.InputUsername, Page.InputPassword)) {
            val current = when (page) {
                Page.InputEndpoint -> viewModel.endpoint.value
                Page.InputUsername -> viewModel.username.value
                else -> viewModel.password.value
            }
            key(page) {
            val input = rememberTextFieldState(current)
            LightTheme(colors = colors) {
                LightTextInputEditor(
                    title = when (page) { Page.InputEndpoint -> "Tjänsteadress"; Page.InputUsername -> "Användarnamn"; else -> "Lösenord" },
                    state = input, keyboardOptionsFlow = rememberKeyboardOptions(), singleLine = true,
                    initialCaps = false, obscureText = page == Page.InputPassword,
                    submitLabel = "SPARA", onBack = { viewModel.onBackPressed() },
                    onSubmit = { value ->
                        when (page) {
                            Page.InputEndpoint -> viewModel.endpoint.value = value.toString()
                            Page.InputUsername -> viewModel.username.value = value.toString()
                            else -> viewModel.password.value = value.toString()
                        }
                        viewModel.page.value = Page.Login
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
                    center = LightTopBarCenter.Text(when (page) {
                        Page.Shelf -> "Legimus"; Page.Settings -> "Inställningar"; Page.TextSize -> "Textstorlek"
                        Page.Login -> "Logga in"; Page.Book -> "Bok"; else -> "Legimus"
                    }),
                    rightButton = if (page == Page.Shelf) LightBarButton.LightIcon(
                        icon = LightIcons.SETTINGS, contentDescription = "Inställningar", onClick = { viewModel.page.value = Page.Settings }) else null,
                )
                LightScrollView(Modifier.weight(1f).padding(horizontal = 1f.gridUnitsAsDp())) {
                    when (page) {
                        Page.Shelf -> {
                            if (!signedIn) {
                                LightText("Din bokhylla", variant = LightTextVariant.Heading)
                                LightText("Logga in för att se dina böcker.", variant = LightTextVariant.Copy)
                                ShelfRow("Logga in") { viewModel.page.value = Page.Login }
                            } else if (books.isEmpty()) {
                                LightText("Din bokhylla är tom.", variant = LightTextVariant.Copy)
                            } else books.forEach { book ->
                                ShelfRow(book.title, book.author.ifBlank { null }) {
                                    viewModel.selected.value = book; viewModel.page.value = Page.Book
                                }
                            }
                        }
                        Page.Settings -> {
                            ShelfRow("Textstorlek", size.label) { viewModel.page.value = Page.TextSize }
                            ShelfRow(if (signedIn) "Logga ut" else "Logga in") {
                                if (signedIn) viewModel.signOut() else viewModel.page.value = Page.Login
                            }
                        }
                        Page.TextSize -> TextSize.entries.forEach { option ->
                            ShelfRow(option.label, if (size == option) "Vald" else null) { viewModel.setSize(option) }
                        }
                        Page.Login -> {
                            ShelfRow("Tjänsteadress", viewModel.endpoint.value.ifBlank { "Ange adress" }) { viewModel.page.value = Page.InputEndpoint }
                            ShelfRow("Användarnamn", viewModel.username.value.ifBlank { "Ange användarnamn" }) { viewModel.page.value = Page.InputUsername }
                            ShelfRow("Lösenord", if (viewModel.password.value.isBlank()) "Ange lösenord" else "••••••") { viewModel.page.value = Page.InputPassword }
                            ShelfRow(if (loading) "Ansluter…" else "Logga in") { if (!loading) viewModel.login() }
                        }
                        Page.Book -> selected?.let { book ->
                            LightText(book.title, variant = LightTextVariant.Heading)
                            if (book.author.isNotBlank()) LightText(book.author, variant = LightTextVariant.Detail)
                        }
                        else -> Unit
                    }
                    message?.let { LightText(it, variant = LightTextVariant.Detail) }
                }
            }
        }
    }
}

@Composable private fun ShelfRow(label: String, detail: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { role = Role.Button }
        .lightClickable(onClick = onClick).heightIn(min = 4f.gridUnitsAsDp())
        .padding(horizontal = 1f.gridUnitsAsDp(), vertical = 0.5f.gridUnitsAsDp()),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            LightText(label, variant = LightTextVariant.Copy)
            detail?.let { LightText(it, variant = LightTextVariant.Detail) }
        }
    }
}
