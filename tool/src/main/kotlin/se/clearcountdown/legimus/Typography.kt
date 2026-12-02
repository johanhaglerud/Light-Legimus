package se.clearcountdown.legimus

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import com.thelightphone.sdk.ui.LightTypography

internal fun LightTypography.forLegimus(size: TextSize): LightTypography {
    fun TextStyle.scaled() = copy(
        fontSize = if (fontSize == TextUnit.Unspecified) fontSize else fontSize * size.scale,
        lineHeight = if (lineHeight == TextUnit.Unspecified) lineHeight else lineHeight * size.scale,
    )
    return copy(title = title.scaled(), subtitle = subtitle.scaled(), heading = heading.scaled(),
        subheading = subheading.scaled(), copy = copy.scaled(), button = button.scaled(),
        paragraph = paragraph.scaled(), paragraphWide = paragraphWide.scaled(),
        detail = detail.scaled(), fine = fine.scaled(), superfine = superfine.scaled(), micro = micro.scaled())
}
