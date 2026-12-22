package io.github.sodafmr.cardo.actions.info

import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.fail
import io.github.sodafmr.cardo.actions.stop
import io.github.sodafmr.cardo.brain.rules.Cities
import io.github.sodafmr.cardo.brain.rules.MathParser
import io.github.sodafmr.cardo.brain.rules.Units
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.ActionResult.Done
import io.github.sodafmr.cardo.brain.schema.Calculate
import io.github.sodafmr.cardo.brain.schema.ConvertUnits
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.PickRandom
import io.github.sodafmr.cardo.brain.schema.RandomKind
import io.github.sodafmr.cardo.brain.schema.TellDate
import io.github.sodafmr.cardo.brain.schema.TellTime
import java.security.SecureRandom
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/** What the phone knows by itself. */
internal class LocalAnswers(private val env: ActionEnv) {
    private val random by lazy { SecureRandom() }

    fun time(command: TellTime): ActionResult {
        val place = command.place ?: return Done(Outcome.TimeIs(ZonedDateTime.now(env.clock), null))
        val city = Cities.find(place, env.lang()) ?: fail(FailReason.NOT_FOUND, place)
        return Done(Outcome.TimeIs(ZonedDateTime.now(env.clock.withZone(city.zone)), city.name))
    }

    fun date(command: TellDate): ActionResult {
        val date = command.date
        if (!command.countdown) return Done(Outcome.DateIs(date ?: env.today))
        return Done(Outcome.DaysUntil(date ?: stop(ActionResult.NeedsSlot("datetime")), ChronoUnit.DAYS.between(env.today, date)))
    }

    fun calculate(command: Calculate): ActionResult {
        val expression = command.expression ?: stop(ActionResult.NeedsSlot("expression"))
        return Done(Outcome.Computed(expression, MathParser.evaluate(expression, env.lang()) ?: fail(FailReason.INVALID_VALUE)))
    }

    fun convert(command: ConvertUnits): ActionResult {
        val value = command.value ?: stop(ActionResult.NeedsSlot("quantity"))
        val from = Units.resolve(command.from ?: stop(ActionResult.NeedsSlot("unit_from")), env.lang()) ?: fail(FailReason.INVALID_VALUE)
        val to = Units.resolve(command.to ?: stop(ActionResult.NeedsSlot("unit_to")), env.lang()) ?: fail(FailReason.INVALID_VALUE)
        return Done(Outcome.Converted(value, from.id, Units.convert(value, from, to) ?: fail(FailReason.INVALID_VALUE), to.id))
    }

    fun random(command: PickRandom): ActionResult {
        val max = when (command.kind) {
            RandomKind.COIN -> 2
            RandomKind.DICE -> command.max ?: 6
            RandomKind.NUMBER -> command.max ?: 100
        }
        if (max < 1) fail(FailReason.INVALID_VALUE, "$max")
        return Done(Outcome.RandomPicked(command.kind, random.nextInt(max) + 1))
    }
}
