package com.blooket.td2.neural

import org.json.JSONObject

data class NeuralWeights(
    val id: String,
    val mapName: String,
    val difficulty: String,
    val w1: Array<FloatArray>, // [numInputs][32]
    val b1: FloatArray,        // [32]
    val w2: Array<FloatArray>, // [32][87]
    val b2: FloatArray         // [87]
) {
    val numInputs: Int get() = w1.size
    val numHidden: Int get() = b1.size
    val numOutputs: Int get() = b2.size

    companion object {
        fun fromJson(jsonStr: String): NeuralWeights {
            val root = JSONObject(jsonStr)
            val id = root.optString("id", "model")
            val mapName = root.optString("map", "Sunny Meadow")
            val difficulty = root.optString("difficulty", "easy")

            val jsonW1 = root.getJSONArray("w1")
            val numIn = jsonW1.length()
            val numHid = root.getJSONArray("b1").length()
            val w1 = Array(numIn) { FloatArray(numHid) }
            for (i in 0 until numIn) {
                val row = jsonW1.getJSONArray(i)
                for (j in 0 until numHid) {
                    w1[i][j] = row.getDouble(j).toFloat()
                }
            }

            val jsonB1 = root.getJSONArray("b1")
            val b1 = FloatArray(numHid)
            for (j in 0 until numHid) {
                b1[j] = jsonB1.getDouble(j).toFloat()
            }

            val jsonW2 = root.getJSONArray("w2")
            val numOut = root.getJSONArray("b2").length()
            val w2 = Array(numHid) { FloatArray(numOut) }
            for (j in 0 until numHid) {
                val row = jsonW2.getJSONArray(j)
                for (k in 0 until numOut) {
                    w2[j][k] = row.getDouble(k).toFloat()
                }
            }

            val jsonB2 = root.getJSONArray("b2")
            val b2 = FloatArray(numOut)
            for (k in 0 until numOut) {
                b2[k] = jsonB2.getDouble(k).toFloat()
            }

            return NeuralWeights(id, mapName, difficulty, w1, b1, w2, b2)
        }
    }
}
