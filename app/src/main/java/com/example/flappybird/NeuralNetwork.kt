package com.example.flappybird

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Feedforward neural network for NEAT/Genetic Algorithm.
 *
 * WARNING: predict() returns an internal buffer to avoid GC.
 * Read the value immediately after calling, do NOT store the reference across frames.
 * Correct usage: val shouldJump = brain.predict(inputs)[0] > 0f
 */
class NeuralNetwork(
    private val inputNodes: Int = 4,
    private val hiddenNodes: Int = 4,
    private val outputNodes: Int = 1
) {
    // He Initialization - separate scale per layer
    private val scaleIH = sqrt(2f / inputNodes)
    private val scaleHO = sqrt(2f / hiddenNodes)

    var weightsIH = Array(hiddenNodes) { FloatArray(inputNodes) { (Random.nextFloat() * 2 - 1) * scaleIH } }
    var weightsHO = Array(outputNodes) { FloatArray(hiddenNodes) { (Random.nextFloat() * 2 - 1) * scaleHO } }

    // Bias initialized to 0 (best practice - lambda unnecessary)
    var biasH = FloatArray(hiddenNodes)
    var biasO = FloatArray(outputNodes)

    // Pre-allocated buffers to avoid GC every frame
    private val hiddenBuf = FloatArray(hiddenNodes)
    private val outputBuf = FloatArray(outputNodes)

    // Fast sigmoid approximation: x / (1 + |x|), range (-1, 1)
    // ~3x faster than exp()-based sigmoid, accurate enough for game AI
    private fun fastActivation(x: Float): Float = x / (1f + abs(x))

    fun predict(inputs: FloatArray): FloatArray {
        for (i in 0 until hiddenNodes) {
            var sum = biasH[i]
            for (j in 0 until inputNodes) sum += inputs[j] * weightsIH[i][j]
            hiddenBuf[i] = fastActivation(sum)
        }
        for (i in 0 until outputNodes) {
            var sum = biasO[i]
            for (j in 0 until hiddenNodes) sum += hiddenBuf[j] * weightsHO[i][j]
            outputBuf[i] = fastActivation(sum)
        }
        return outputBuf
    }

    fun copy(): NeuralNetwork {
        val clone = NeuralNetwork(inputNodes, hiddenNodes, outputNodes)
        clone.weightsIH = Array(hiddenNodes) { i -> weightsIH[i].copyOf() }
        clone.weightsHO = Array(outputNodes) { i -> weightsHO[i].copyOf() }
        clone.biasH = biasH.copyOf()
        clone.biasO = biasO.copyOf()
        return clone
    }

    fun mutate(rate: Float, step: Float = 0.2f) {
        // scale = 0f for bias: bias resets to 0, not He-scaled value
        fun mutateVal(v: Float, scale: Float): Float {
            if (Random.nextFloat() > rate) return v
            return if (Random.nextFloat() < 0.1f) {
                // Full reset (10% chance) - reinitialize with original scale
                (Random.nextFloat() * 2 - 1) * scale
            } else {
                // Gaussian perturbation using Box-Muller transform
                // (nextGaussian not available in Kotlin/Android stdlib)
                val u1 = Random.nextFloat().coerceAtLeast(1e-6f)
                val u2 = Random.nextFloat()
                val gaussian = kotlin.math.sqrt(-2f * kotlin.math.ln(u1)) *
                        kotlin.math.cos(2f * kotlin.math.PI.toFloat() * u2)
                v + gaussian * step
            }
        }

        for (i in weightsIH.indices)
            for (j in weightsIH[i].indices)
                weightsIH[i][j] = mutateVal(weightsIH[i][j], scaleIH)

        for (i in weightsHO.indices)
            for (j in weightsHO[i].indices)
                weightsHO[i][j] = mutateVal(weightsHO[i][j], scaleHO)

        // Bias resets to 0 on full reset, so scale = 0f
        for (i in biasH.indices) biasH[i] = mutateVal(biasH[i], 0f)
        for (i in biasO.indices) biasO[i] = mutateVal(biasO[i], 0f)
    }
}