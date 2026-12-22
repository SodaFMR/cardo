package io.github.sodafmr.cardo.ui.panel.cards

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.brain.schema.UiAction

/**
 * Shows [card] with the composable for its type. [onUiAction] receives what the card itself can emit (a tapped choice
 * as [UiAction.Pick]); every other action lives in the panel's button row.
 */
@Composable
fun CardHost(card: Card, modifier: Modifier = Modifier, onUiAction: (UiAction) -> Unit = {}) {
    when (card) {
        is Card.Timers -> TimersCard(card, modifier)
        is Card.Alarm -> AlarmCard(card, modifier)
        is Card.Alarms -> AlarmsCard(card, modifier)
        is Card.Contact -> ContactCard(card, modifier)
        is Card.Message -> MessageCard(card, modifier)
        is Card.Messages -> MessagesCard(card, modifier)
        is Card.Events -> EventsCard(card, modifier)
        is Card.Reminders -> RemindersCard(card, modifier)
        is Card.Calls -> CallsCard(card, modifier)
        is Card.Reminder -> ReminderCard(card, modifier)
        is Card.Note -> NoteCard(card, modifier)
        is Card.Calc -> CalcCard(card, modifier)
        is Card.Info -> InfoCard(card, modifier)
        is Card.Weather -> WeatherCard(card, modifier)
        is Card.Fact -> FactCard(card, modifier)
        is Card.Handoff -> HandoffCard(card, modifier)
        is Card.Choices -> ChoicesCard(card, onPick = { onUiAction(UiAction.Pick(it)) }, modifier = modifier)
    }
}
