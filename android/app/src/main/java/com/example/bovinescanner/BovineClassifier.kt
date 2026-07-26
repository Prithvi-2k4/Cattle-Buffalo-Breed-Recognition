package com.example.bovinescanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.exp
import kotlin.math.min

class BovineClassifier(context: Context) {
    private var interpreter: Interpreter
    private var labels: List<String>
    private val imageSize = 480 // EfficientNet-V2-M

    // ImageNet normalization values — matches Kaggle training transforms exactly:
    // T.Normalize(mean=[0.485, 0.456, 0.406], std=[0.229, 0.224, 0.225])
    private val mean = floatArrayOf(0.485f, 0.456f, 0.406f)
    private val std = floatArrayOf(0.229f, 0.224f, 0.225f)

    // Temporal Smoothing: Keeps track of the last 5 frames to prevent UI jitter
    private val historySize = 5
    private val predictionHistory = mutableListOf<FloatArray>()

    init {
        val assetManager = context.assets
        val fileDescriptor = assetManager.openFd("model_float32.tflite")
        val inputStream = FileInputStream(fileDescriptor.fileDescriptor)
        val fileChannel = inputStream.channel
        val modelBuffer = fileChannel.map(FileChannel.MapMode.READ_ONLY, fileDescriptor.startOffset, fileDescriptor.declaredLength)

        val options = Interpreter.Options().apply { numThreads = 4 }
        interpreter = Interpreter(modelBuffer, options)

        labels = assetManager.open("labels_v6.txt").bufferedReader().readLines()

        val outputShape = interpreter.getOutputTensor(0).shape()
        val numOutputs = outputShape[outputShape.size - 1]
        android.util.Log.d("BOVINE_DEBUG", "Model loaded - Labels: ${labels.size}, Outputs: $numOutputs, File: ${fileDescriptor.declaredLength / 1024}KB")
    }

    fun predict(bitmap: Bitmap, rotationDegrees: Int): List<Pair<String, Float>> {
        // 1. Auto-Rotation & Center Crop
        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        val rotatedBitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)

        val dimension = minOf(rotatedBitmap.width, rotatedBitmap.height)
        val xOffset = (rotatedBitmap.width - dimension) / 2
        val yOffset = (rotatedBitmap.height - dimension) / 2
        val croppedBitmap = Bitmap.createBitmap(rotatedBitmap, xOffset, yOffset, dimension, dimension)

        // 2. Resize to 480x480
        val resizedBitmap = Bitmap.createScaledBitmap(croppedBitmap, imageSize, imageSize, true)

        // 3. Convert Bitmap to ByteBuffer with ImageNet Normalization
        //    Model input: NHWC [1, 480, 480, 3] — pixels interleaved as R,G,B per pixel
        //    Preprocessing replicates the Kaggle training pipeline:
        //      T.ToTensor()   -> pixel / 255.0  (scales 0-255 to 0.0-1.0)
        //      T.Normalize()  -> (scaled - mean) / std
        val byteBuffer = ByteBuffer.allocateDirect(4 * imageSize * imageSize * 3)
        byteBuffer.order(ByteOrder.nativeOrder())
        byteBuffer.rewind()

        val intValues = IntArray(imageSize * imageSize)
        resizedBitmap.getPixels(intValues, 0, resizedBitmap.width, 0, 0, resizedBitmap.width, resizedBitmap.height)

        for (pixel in intValues) {
            byteBuffer.putFloat(((pixel shr 16 and 0xFF) / 255.0f - mean[0]) / std[0])
            byteBuffer.putFloat(((pixel shr 8 and 0xFF) / 255.0f - mean[1]) / std[1])
            byteBuffer.putFloat(((pixel and 0xFF) / 255.0f - mean[2]) / std[2])
        }

        // 4. Run Inference
        val outputShape = interpreter.getOutputTensor(0).shape()
        val numOutputs = outputShape[outputShape.size - 1]
        val output = Array(1) { FloatArray(numOutputs) }
        interpreter.run(byteBuffer, output)
        val rawLogits = output[0]

        val topLogit = rawLogits.maxOrNull() ?: 0f
        android.util.Log.d("BOVINE_DEBUG", "Top Raw Logit: $topLogit | spread: ${topLogit - (rawLogits.minOrNull() ?: 0f)}")

        // 5. Apply Softmax
        var sumExp = 0f
        val currentProbabilities = FloatArray(numOutputs)
        for (i in rawLogits.indices) {
            val e = exp((rawLogits[i] - topLogit).toDouble()).toFloat()
            currentProbabilities[i] = e
            sumExp += e
        }
        for (i in currentProbabilities.indices) {
            currentProbabilities[i] /= sumExp
        }

        // 6. Smart Bouncer on raw current frame — fires immediately, no smoothing delay
        val rawSorted = currentProbabilities.sortedDescending()
        val rawFirst = rawSorted.getOrElse(0) { 0f }
        val rawSecond = rawSorted.getOrElse(1) { 0f }
        val rawMargin = if (rawSecond > 0f) rawFirst / rawSecond else 10f

        android.util.Log.d("BOVINE_DEBUG", "Bouncer: top=${(rawFirst * 100).toInt()}% margin=${String.format("%.1f", rawMargin)}x")

        if (rawFirst < 0.25f || rawMargin < 2.0f) {
            predictionHistory.clear()
            return listOf(
                Pair("Scanning for Cattle...", 0f),
                Pair("Please center the subject", 0f),
                Pair("", 0f)
            )
        }

        // 7. Temporal Smoothing — only runs when a bovine is confidently detected
        if (predictionHistory.size >= historySize) {
            predictionHistory.removeAt(0)
        }
        predictionHistory.add(currentProbabilities)

        val averagedProbabilities = FloatArray(numOutputs)
        for (historyArray in predictionHistory) {
            for (i in historyArray.indices) {
                averagedProbabilities[i] += historyArray[i]
            }
        }
        for (i in averagedProbabilities.indices) {
            averagedProbabilities[i] /= predictionHistory.size.toFloat()
        }

        // 8. Map to Labels and Sort
        val limit = min(labels.size, numOutputs)
        val topResults = (0 until limit).map { index ->
            Pair(labels[index], averagedProbabilities[index])
        }.sortedByDescending { it.second }.take(3)

        android.util.Log.d("BOVINE_DEBUG", topResults.joinToString(" | ") { "${it.first}=${(it.second * 100).toInt()}%" })

        return topResults
    }

    fun reset() {
        predictionHistory.clear()
    }

    fun close() {
        interpreter.close()
    }
}
