package io.github.sodafmr.cardo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.LineBreak
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState

/** The dormant-but-alive resting bloom used as the calm illustration of empty lists (a pinned frame: no animation cost). */
internal val RestingFlowerFrame = FlowerFrame(FlowerState.Listening, progress = 0.35f, level = 0f)

/**
 * A list with nothing in it: the resting flower, what is missing, one line of why that is fine, and a spoken example
 * in a pill so the way to fill it is obvious ("Cardo, remind me to…"). Centred; when the page is shorter than the
 * content (large text) the caller scrolls it.
 */
@Composable
internal fun EmptyState(
    title: String,
    body: String,
    example: String,
    modifier: Modifier = Modifier,
    illustrationSize: Dp = 168.dp,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        HeroFlower(FlowerState.Listening, level = { 0f }, frame = RestingFlowerFrame, size = illustrationSize)
        Spacer(Modifier.height(12.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleLarge.copy(lineBreak = LineBreak.Heading),
            color = colors.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        Text(
            example,
            style = MaterialTheme.typography.titleSmall,
            color = colors.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .clip(CardShape)
                .background(cardoCardColor(colors))
                .border(1.dp, cardoTileBorder(), CardShape)
                .padding(horizontal = 20.dp, vertical = 12.dp),
        )
    }
}
