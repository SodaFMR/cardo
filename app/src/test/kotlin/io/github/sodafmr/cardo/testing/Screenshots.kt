package io.github.sodafmr.cardo.testing

/**
 * Screenshot naming convention shared by every Roborazzi test in :app.
 *
 * Goldens are committed under `app/src/test/screenshots/<area>/<Subject>_<variant>.png`, where
 * - `area` is the UI package under test (`theme`, `panel`, `flower`, `settings`, ...),
 * - `Subject` is PascalCase, the composable or sheet shown (`DesignSheet`, `ResultCard`),
 * - `variant` is lowercase, underscore-separated (`light`, `dark`, `font200`, `long_text`, `es`).
 *
 * Paths are relative to the `:app` project directory, which is the working directory of unit tests.
 *
 *     rule.onRoot().captureRoboImage(screenshotPath("theme", "DesignSheet", "light"))
 *
 * Record with `./gradlew :app:recordRoborazziDebug`, verify with `./gradlew :app:verifyRoborazziDebug`.
 */
fun screenshotPath(area: String, subject: String, variant: String): String =
    "src/test/screenshots/$area/${subject}_$variant.png"
