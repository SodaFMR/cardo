package io.github.sodafmr.cardo.ai

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.Command
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.ComposeEmail
import io.github.sodafmr.cardo.brain.schema.CreateEvent
import io.github.sodafmr.cardo.brain.schema.CreateNote
import io.github.sodafmr.cardo.brain.schema.CreateReminder
import io.github.sodafmr.cardo.brain.schema.Directions
import io.github.sodafmr.cardo.brain.schema.Recipient
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.brain.schema.SendMessage
import io.github.sodafmr.cardo.brain.schema.SetAlarm
import io.github.sodafmr.cardo.brain.schema.SetTimer
import io.github.sodafmr.cardo.net.ai.AiFailure
import io.github.sodafmr.cardo.ui.components.CardoSwitch
import io.github.sodafmr.cardo.ui.components.PillButton
import io.github.sodafmr.cardo.ui.components.PillLook
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.panel.cards.CardHeader
import io.github.sodafmr.cardo.ui.panel.cards.Hairline
import io.github.sodafmr.cardo.ui.panel.cards.PanelCard
import io.github.sodafmr.cardo.ui.panel.cards.PanelFormats
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
import io.github.sodafmr.cardo.ui.panel.cards.PanelType
import io.github.sodafmr.cardo.ui.panel.cards.rememberPanelFormats
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.Corners
import io.github.sodafmr.cardo.ui.theme.Space
import java.net.URI
import java.time.DayOfWeek
import java.time.format.TextStyle

internal object AnswerTags {
    const val SENT_TO = "ai_sent_to"
    const val NOTIFY = "ai_notify"
    const val TEXT = "ai_text"
    const val ACCEPT = "ai_accept"
    const val REFUSE = "ai_refuse"
    const val STOP = "ai_stop"
    const val SEARCH = "ai_search"

    fun step(index: Int) = "ai_step_$index"
}

/** An answer of the user's AI on the panel: where the question went, the words as they come, and what they can accept. */
@Composable
internal fun AnswerSheet(view: AnswerView, modifier: Modifier = Modifier) {
    val buttons = view.buttons
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.M)) {
        // A picture that waits for a tap has not gone anywhere.
        view.provider?.takeUnless { view.offer is Offer.Screen }?.let { SentTo(it.label) }
        if (view.startsAnew) Quiet(stringResource(R.string.ai_starts_anew))
        val status = view.provider?.label?.let { name ->
            when (view.progress) {
                Progress.WAITING -> stringResource(R.string.ai_waiting, name)
                Progress.SLOW -> stringResource(R.string.ai_slow, name)
                Progress.SEARCHING -> if (view.text.isEmpty()) stringResource(R.string.ai_searching, name) else null
                Progress.WRITING, Progress.DONE, Progress.INCOMPLETE -> null
            }
        }
        if (status != null && view.offer == null) Text(status, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, PanelPalette.Hint, style = CardoType.Reply)
        // Read out once it is whole. While it arrives a screen reader would start again with every word.
        if (view.text.isNotEmpty()) {
            Text(
                view.text,
                Modifier.testTag(AnswerTags.TEXT).then(if (view.progress == Progress.DONE) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier),
                PanelPalette.Reply, style = CardoType.Reply,
            )
        }
        if (view.progress == Progress.INCOMPLETE) Quiet(stringResource(R.string.ai_incomplete))
        val sources = view.sources.toList()
        if (sources.isNotEmpty()) Sources(sources, buttons::openLink)
        view.note?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, PanelPalette.Reply, style = CardoType.Reply) }
        view.trouble?.let { Trouble(view, it) }
        when (val offer = view.offer) {
            is Offer.Plan -> PlanCard(view, offer)
            is Offer.Alone -> AloneCard(view, offer.command)
            is Offer.Build -> SimpleCard(view, CardoIcons.Add, stringResource(R.string.ai_build_title), offer.title, offer.what, stringResource(R.string.ai_build_accept))
            is Offer.Change -> SimpleCard(view, CardoIcons.Edit, stringResource(R.string.ai_change_title, offer.title), null, offer.what, stringResource(R.string.ai_change_accept))
            is Offer.Document -> SimpleCard(view, CardoIcons.Description, stringResource(R.string.ai_document_title), offer.title, offer.text, stringResource(R.string.ai_document_save), done = offer.saved)
            is Offer.Screen -> ScreenCard(view, offer)
            null -> Unit
        }
        view.work?.let { WorkCard(view, it) }
    }
}

/** Where the words went. It is there before they leave, and for as long as the answer is. */
@Composable
private fun SentTo(name: String) {
    Row(Modifier.testTag(AnswerTags.SENT_TO), verticalAlignment = Alignment.CenterVertically) {
        Icon(CardoIcons.ArrowUpward, contentDescription = null, tint = PanelPalette.Accent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(Space.XS))
        Text(stringResource(R.string.ai_sent_to, name), style = PanelType.Label, color = PanelPalette.Accent)
    }
}

@Composable
private fun Quiet(text: String) = Text(text, style = PanelType.BodySmall, color = PanelPalette.Secondary)

@Composable
private fun Sources(sources: List<AnswerView.Source>, onOpen: (String) -> Unit) {
    var all by remember { mutableStateOf(false) }
    Column {
        Text(stringResource(R.string.ai_sources), style = PanelType.Label, color = PanelPalette.Secondary)
        sources.take(if (all) sources.size else FEW_SOURCES).forEach { source ->
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.ai_source_open), role = Role.Button) { onOpen(source.url) }.heightIn(min = 48.dp).padding(vertical = Space.XS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(source.title.ifBlank { host(source.url) }, style = PanelType.BodySmall, color = PanelPalette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(host(source.url), style = PanelType.Caption, color = PanelPalette.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(Space.S))
                Icon(CardoIcons.OpenInNew, contentDescription = null, tint = PanelPalette.Secondary, modifier = Modifier.size(16.dp))
            }
        }
        if (!all && sources.size > FEW_SOURCES) {
            Box(Modifier.clickable(role = Role.Button) { all = true }.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                Text(stringResource(R.string.ai_more_sources), style = PanelType.Label, color = PanelPalette.Text)
            }
        }
    }
}

private const val FEW_SOURCES = 3

private fun host(url: String) = runCatching { URI(url).host }.getOrNull()?.removePrefix("www.") ?: url

/** Why there is no answer, what the user can do about it, and always the way out to the browser. */
@Composable
private fun Trouble(view: AnswerView, reason: AiFailure) {
    val buttons = view.buttons
    val provider = view.provider
    Text(
        stringResource(Talk.sentenceOf(reason), provider?.label ?: stringResource(R.string.mode_your_ai)),
        Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, PanelPalette.Reply, style = CardoType.Reply,
    )
    val main: Pair<String, () -> Unit>? = when (reason) {
        AiFailure.SIGN_IN_AGAIN -> stringResource(R.string.ai_connect_again) to buttons::openAccount
        AiFailure.LIMIT_REACHED, AiFailure.NO_CREDIT -> provider?.let { stringResource(R.string.ai_manage_usage) to { buttons.openUsage(it) } }
        AiFailure.DAILY_LIMIT, AiFailure.NO_MODEL, AiFailure.OFF, AiFailure.NOT_ELIGIBLE -> stringResource(R.string.ai_open_account) to buttons::openAccount
        AiFailure.NO_CONNECTION, AiFailure.TIMEOUT, AiFailure.BUSY, AiFailure.BAD_ANSWER -> stringResource(R.string.ai_again) to { buttons.again(view) }
        AiFailure.DECLINED -> null
    }
    val search = Press(stringResource(R.string.ai_search), AnswerTags.SEARCH) { buttons.searchTheWeb(view) }
    if (main == null) Buttons(search, null) else Buttons(Press(main.first, AnswerTags.ACCEPT, onClick = main.second), search)
}

/** One button of a pair. */
private class Press(val label: String, val tag: String, val icon: ImageVector? = null, val onClick: () -> Unit)

/** The main button and the other one: side by side when both fit on one line, or one under the other. */
@Composable
private fun Buttons(main: Press, other: Press?, modifier: Modifier = Modifier) {
    if (other == null) return PillButton(main.label, main.onClick, modifier.testTag(main.tag), icon = main.icon)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val share = (maxWidth - Space.M) / 2
        val fits = listOf(main, other).all { press ->
            with(density) { measurer.measure(press.label, CardoType.BodyStrong).size.width.toDp() } + Space.L * 2 + (if (press.icon != null) 28.dp else 0.dp) <= share
        }
        if (fits) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Space.M)) {
                PillButton(other.label, other.onClick, Modifier.weight(1f).fillMaxHeight().testTag(other.tag), PillLook.Tonal, other.icon)
                PillButton(main.label, main.onClick, Modifier.weight(1f).fillMaxHeight().testTag(main.tag), icon = main.icon)
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.M)) {
                PillButton(main.label, main.onClick, Modifier.testTag(main.tag), icon = main.icon)
                PillButton(other.label, other.onClick, Modifier.testTag(other.tag), PillLook.Tonal, other.icon)
            }
        }
    }
}

@Composable
private fun refuse(view: AnswerView) = Press(stringResource(R.string.ai_plan_refuse), AnswerTags.REFUSE) { view.buttons.refuse(view) }

// ---- the list ------------------------------------------------------------------------------------------------------

/** Several things for the phone, each with a switch to leave it out, and one button for all of them. */
@Composable
private fun PlanCard(view: AnswerView, plan: Offer.Plan) {
    val formats = rememberPanelFormats()
    val buttons = view.buttons
    PanelCard {
        CardHeader(CardoIcons.Smartphone, stringResource(R.string.ai_plan_title))
        Column {
            plan.rows.forEachIndexed { i, row ->
                if (i > 0) Hairline(Modifier.padding(vertical = Space.XS))
                StepLine(row, formats, Modifier.testTag(AnswerTags.step(i)), choosing = !plan.finished && plan.rows.size > 1)
            }
        }
        val wanted = plan.rows.count { it.wanted }
        val lacking = plan.permission
        when {
            !plan.finished -> if (wanted > 0) {
                Buttons(Press(if (wanted == 1) stringResource(R.string.ai_plan_accept_one) else stringResource(R.string.ai_plan_accept_many, wanted), AnswerTags.ACCEPT, CardoIcons.Check) { buttons.accept(view) }, refuse(view))
            } else {
                PillButton(stringResource(R.string.ai_plan_refuse), { buttons.refuse(view) }, Modifier.testTag(AnswerTags.REFUSE), PillLook.Tonal)
            }
            lacking != null -> PillButton(stringResource(R.string.action_allow_in_settings), { buttons.allow(lacking) }, icon = CardoIcons.Settings)
            plan.canUndo -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                PillButton(stringResource(R.string.ai_undo), { buttons.undo(view) }, look = PillLook.Tonal, icon = CardoIcons.Undo, compact = true)
            }
        }
    }
}

@Composable
private fun StepLine(row: StepRow, formats: PanelFormats, modifier: Modifier, choosing: Boolean) {
    val lines = lines(row.command, formats)
    val state = when (row.state) {
        StepState.PROPOSED -> if (row.wanted) R.string.ai_step_on else R.string.ai_step_off
        StepState.DOING -> R.string.ai_step_on
        StepState.DONE -> R.string.ai_step_done
        StepState.FAILED -> R.string.ai_step_failed
        StepState.UNDONE -> R.string.ai_step_undone
    }
    val said = stringResource(state)
    Row(
        modifier
            .fillMaxWidth()
            .then(if (choosing) Modifier.toggleable(row.wanted, role = Role.Switch) { row.wanted = it } else Modifier)
            .semantics(mergeDescendants = true) { stateDescription = said }
            .heightIn(min = 56.dp)
            .padding(vertical = Space.XS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val quiet = !row.wanted || row.state == StepState.UNDONE
        Icon(lines.icon, contentDescription = null, tint = if (quiet) PanelPalette.Secondary else PanelPalette.Text, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(Space.M))
        Column(Modifier.weight(1f)) {
            Text(lines.kind, style = PanelType.Caption, color = PanelPalette.Secondary)
            Text(lines.what, style = PanelType.TitleSmall, color = if (quiet) PanelPalette.Secondary else PanelPalette.Text, maxLines = 4, overflow = TextOverflow.Ellipsis)
            if (lines.detail != null) Text(lines.detail, style = PanelType.BodySmall, color = PanelPalette.Secondary)
        }
        Spacer(Modifier.width(Space.M))
        when (row.state) {
            StepState.PROPOSED, StepState.DOING -> if (choosing) CardoSwitch(row.wanted, onChange = null)
            StepState.DONE -> Icon(CardoIcons.CheckCircle, contentDescription = null, tint = PanelPalette.Accent, modifier = Modifier.size(22.dp))
            StepState.FAILED -> Text(said, style = PanelType.Label, color = PanelPalette.Missed)
            StepState.UNDONE -> Text(said, style = PanelType.Label, color = PanelPalette.Secondary)
        }
    }
}

private class StepLines(val icon: ImageVector, val kind: String, val what: String, val detail: String?)

/** A step in Cardo's own words, from what would be done and not from what the AI says about it. */
@Composable
private fun lines(command: Command, formats: PanelFormats): StepLines {
    fun repeat(recurrence: Recurrence): String? = recurrence.days.takeIf { it.isNotEmpty() }?.let { days ->
        DayOfWeek.entries.filter { it in days }.joinToString { it.getDisplayName(TextStyle.SHORT, formats.locale) }
    }
    return when (command) {
        is CreateNote -> StepLines(CardoIcons.StickyNote2, stringResource(R.string.ai_step_note), command.text.orEmpty(), null)
        is CreateReminder -> StepLines(
            CardoIcons.Notifications, command.list?.let { stringResource(R.string.ai_step_list, it) } ?: stringResource(R.string.ai_step_reminder), command.task.orEmpty(),
            formats.joined(command.at?.let(formats::dayTime) ?: stringResource(R.string.ai_step_no_time), repeat(command.repeat)),
        )
        is SetAlarm -> StepLines(
            CardoIcons.Alarm, stringResource(R.string.ai_step_alarm), command.time?.let(formats::time).orEmpty(),
            formats.joined(command.label, command.date?.let(formats::day), repeat(command.repeat)).ifEmpty { null },
        )
        is SetTimer -> StepLines(CardoIcons.Timer, stringResource(R.string.ai_step_timer), exact(command.duration?.seconds ?: 0), command.label)
        is CreateEvent -> StepLines(
            CardoIcons.CalendarMonth, stringResource(R.string.ai_step_event), command.title.orEmpty(),
            formats.joined(
                command.start?.let { if (command.allDay) stringResource(R.string.ai_step_all_day, formats.day(it.toLocalDate())) else formats.dayTime(it) },
                command.duration?.takeUnless { command.allDay }?.let { formats.duration(it).replace(' ', '\u00A0') }, command.location,
            ),
        )
        else -> StepLines(CardoIcons.Smartphone, "", command.intent, null)
    }
}

/** "1 h 30 min 5 s": a countdown is shown to the second, so that what is accepted is what starts. */
private fun exact(seconds: Long): String =
    listOf(seconds / 3600 to "h", seconds % 3600 / 60 to "min", seconds % 60 to "s").filter { it.first > 0 }.joinToString(" ") { "${it.first}\u00A0${it.second}" }

// ---- the cards with one thing --------------------------------------------------------------------------------------

@Composable
private fun AloneCard(view: AnswerView, command: Command) = when (command) {
    is SendMessage -> SimpleCard(
        view, CardoIcons.ChatBubble, stringResource(R.string.ai_message_title), stringResource(R.string.card_message_to, (command.recipient as? Recipient.Contact)?.name.orEmpty()),
        command.body, stringResource(R.string.ai_message_open),
    )
    is ComposeEmail -> SimpleCard(
        view, CardoIcons.Send, command.recipient?.let { stringResource(R.string.ai_email_to, it) } ?: stringResource(R.string.ai_email_title), command.subject?.takeIf { it != command.body },
        command.body, stringResource(R.string.ai_email_open),
    )
    is Directions -> SimpleCard(view, CardoIcons.Place, stringResource(R.string.ai_directions_title), command.destination, null, stringResource(R.string.ai_directions_open))
    else -> Unit
}

/** Something to read and accept whole: a title, the text, and what the button does. */
@Composable
private fun SimpleCard(view: AnswerView, icon: ImageVector, header: String, title: String?, body: String?, accept: String, done: Boolean = false) {
    var open by remember(body) { mutableStateOf(false) }
    var cut by remember(body) { mutableStateOf(false) }
    PanelCard {
        CardHeader(icon, header)
        if (!title.isNullOrBlank()) Text(title, style = PanelType.TitleSmall, color = PanelPalette.Text)
        if (!body.isNullOrBlank()) {
            Text(
                body, style = PanelType.Body, color = PanelPalette.Text, maxLines = if (open) Int.MAX_VALUE else SHORT_LINES, overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!open) cut = it.hasVisualOverflow },
            )
            if (cut || open) {
                Box(Modifier.align(Alignment.End).clickable(role = Role.Button) { open = !open }.heightIn(min = 48.dp).padding(horizontal = Space.M), contentAlignment = Alignment.Center) {
                    Text(stringResource(if (open) R.string.card_show_less else R.string.card_show_more), style = PanelType.Label, color = PanelPalette.Text)
                }
            }
        }
        if (!done) Buttons(Press(accept, AnswerTags.ACCEPT) { view.buttons.accept(view) }, refuse(view))
    }
}

private const val SHORT_LINES = 8

/** The picture exactly as it would go. */
@Composable
private fun ScreenCard(view: AnswerView, offer: Offer.Screen) {
    val picture = remember(offer) { BitmapFactory.decodeByteArray(offer.picture, 0, offer.picture.size)?.asImageBitmap() }
    PanelCard {
        CardHeader(CardoIcons.Smartphone, stringResource(R.string.ai_screen_title))
        if (picture != null) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Image(picture, stringResource(R.string.ai_screen_description), Modifier.heightIn(max = 280.dp).clip(RoundedCornerShape(Corners.Small)))
            }
        }
        Text(stringResource(R.string.ai_screen_body, view.provider?.label.orEmpty()), style = PanelType.BodySmall, color = PanelPalette.Secondary)
        Buttons(Press(stringResource(R.string.ai_screen_send), AnswerTags.ACCEPT, CardoIcons.ArrowUpward) { view.buttons.accept(view) }, refuse(view))
    }
}

/** A creation being written, with how far it is and the button that stops it. */
@Composable
private fun WorkCard(view: AnswerView, work: Work) {
    val state by work.state.collectAsState()
    if (state !is WorkState.Writing && state !is WorkState.Repairing) return
    PanelCard {
        CardHeader(CardoIcons.Edit, work.title)
        Text(WorkService.line(LocalContext.current, work.lang, work, state), style = PanelType.Body, color = PanelPalette.Text)
        if (view.mute) {
            Quiet(stringResource(R.string.ai_work_mute))
            Buttons(
                Press(stringResource(R.string.ai_work_notify), AnswerTags.NOTIFY) { view.buttons.allow(CardoPermission.NOTIFICATIONS_POST) },
                Press(stringResource(R.string.ai_work_stop), AnswerTags.STOP, CardoIcons.Stop, view.buttons::stopWork),
            )
        } else {
            PillButton(stringResource(R.string.ai_work_stop), view.buttons::stopWork, Modifier.testTag(AnswerTags.STOP), PillLook.Tonal, CardoIcons.Stop)
        }
    }
}
