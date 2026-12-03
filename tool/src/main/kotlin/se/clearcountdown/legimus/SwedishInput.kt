package se.clearcountdown.legimus

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.edit
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.thelightphone.sdk.ui.*

/** Swedish QWERTY entry for the Light keyboard surface, including Å, Ä and Ö. */
@Composable
fun SwedishInput(
    title: String,
    state: TextFieldState,
    secret: Boolean,
    onBack: () -> Unit,
    onSave: (String) -> Unit,
) {
    var symbols by remember { mutableStateOf(false) }
    var capitals by remember { mutableStateOf(false) }
    val rows = if (symbols) listOf("1234567890", "@:/.-_+&=", "!?,'\"()#%")
        else listOf("qwertyuiopå", "asdfghjklö", "zxcvbnmä")
    Column(Modifier.fillMaxSize()) {
        LightTopBar(leftButton = LightBarButton.LightIcon(LightIcons.BACK, onClick = onBack),
            center = LightTopBarCenter.Text(title))
        LightText(if (secret) "•".repeat(state.text.length) else state.text.toString(),
            variant = LightTextVariant.Heading,
            modifier = Modifier.fillMaxWidth().padding(16.dp))
        Spacer(Modifier.weight(1f))
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                row.forEach { char ->
                    Key(if (capitals && !symbols) char.uppercase() else char.toString(), Modifier.weight(1f)) {
                        val value = if (capitals && !symbols) char.uppercase() else char.toString()
                        state.edit { append(value) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Key(if (symbols) "ABC" else "123", Modifier.weight(1f)) { symbols = !symbols }
            Key("⇧", Modifier.weight(1f)) { capitals = !capitals }
            Key("MELLANSLAG", Modifier.weight(3f)) { state.edit { append(" ") } }
            Key("⌫", Modifier.weight(1f)) { state.edit { if (length > 0) delete(length - 1, length) } }
        }
        LightBottomBar(items = listOf(LightBarButton.Text("SPARA", onClick = { onSave(state.text.toString()) })))
    }
}

@Composable private fun Key(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.heightIn(min = 45.dp).lightClickable(onClick = onClick), contentAlignment = Alignment.Center) {
        LightText(label, variant = LightTextVariant.Copy)
    }
}
