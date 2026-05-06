package com.gesturesair

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult

class HandDetector(
    context: Context,
    private val onCount: (Int) -> Unit   // -1 = no hand, 0-4 = finger count
) {
    // Tip / PIP pairs: index → pinky (thumb excluded)
    private val fingerPairs = listOf(8 to 6, 12 to 10, 16 to 14, 20 to 18)
    private val mainHandler  = Handler(Looper.getMainLooper())

    private val handLandmarker: HandLandmarker = HandLandmarker.createFromOptions(
        context,
        HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(
                BaseOptions.builder()
                    .setModelAssetPath("hand_landmarker.task")
                    .build()
            )
            .setNumHands(1)
            .setMinHandDetectionConfidence(0.55f)
            .setMinHandPresenceConfidence(0.55f)
            .setMinTrackingConfidence(0.55f)
            // LIVE_STREAM = temporal tracking across frames, much better than IMAGE mode
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setResultListener { result: HandLandmarkerResult, _ ->
                val count = if (result.landmarks().isEmpty()) -1
                            else countFingers(result)
                // Always deliver result on main thread
                mainHandler.post { onCount(count) }
            }
            .setErrorListener { _ -> mainHandler.post { onCount(-1) } }
            .build()
    )

    private fun countFingers(result: HandLandmarkerResult): Int {
        val lm = result.landmarks()[0]
        return fingerPairs.count { (tip, pip) ->
            lm[tip].y() < lm[pip].y() - 0.022f
        }
    }

    /** Call once per camera frame. timestampMs must be strictly increasing. */
    fun detectAsync(bitmap: Bitmap, timestampMs: Long) {
        val mpImage = BitmapImageBuilder(bitmap).build()
        handLandmarker.detectAsync(mpImage, timestampMs)
    }

    fun close() = handLandmarker.close()
}
