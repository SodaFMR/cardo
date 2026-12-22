package io.github.sodafmr.cardo.brain.nlu

import java.io.File
import java.time.Clock
import org.junit.jupiter.api.Assumptions.assumeTrue

/** The model the app ships, for the tests of what it does. A test that opens it is skipped where it is not present. */
internal object TrainedModel {
    val dir = File(System.getProperty("cardo.models.nlu.dir") ?: "../models/nlu")

    fun open(): OrtIntentModel {
        assumeTrue(File(dir, "model.onnx").isFile, "the trained model is not present")
        return OrtIntentModel(File(dir, "model.onnx").readBytes())
    }

    fun understanding(model: IntentModel, clock: Clock) =
        ModelUnderstanding(model, UnigramTokenizer.fromTsv(File(dir, "vocab.tsv").readText()), NluLabels.fromJson(File(dir, "labels.json").readText()), CommandBuilder(clock))
}
