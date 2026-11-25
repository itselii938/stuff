package com.blooket.td2.neural

import kotlin.math.tanh

class NeuralAgent(val weights: NeuralWeights) {

    fun forward(inputs: FloatArray): FloatArray {
        // Adapt input size if model has 22 inputs instead of 26
        val effectiveInputs = if (weights.numInputs == 22 && inputs.size >= 26) {
            val trimmed = FloatArray(22)
            System.arraycopy(inputs, 0, trimmed, 0, 21)
            trimmed[21] = 1.0f // bias
            trimmed
        } else {
            inputs
        }

        require(effectiveInputs.size == weights.numInputs) {
            "Expected ${weights.numInputs} inputs, got ${effectiveInputs.size}"
        }

        val hidden = FloatArray(weights.numHidden)
        for (j in 0 until weights.numHidden) {
            var sum = weights.b1[j]
            for (i in 0 until weights.numInputs) {
                sum += effectiveInputs[i] * weights.w1[i][j]
            }
            hidden[j] = tanh(sum)
        }

        val outputs = FloatArray(weights.numOutputs)
        for (k in 0 until weights.numOutputs) {
            var sum = weights.b2[k]
            for (j in 0 until weights.numHidden) {
                sum += hidden[j] * weights.w2[j][k]
            }
            outputs[k] = sum
        }

        return outputs
    }
}
