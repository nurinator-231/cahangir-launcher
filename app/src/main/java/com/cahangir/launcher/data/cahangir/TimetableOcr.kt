package com.cahangir.launcher.data.cahangir

import android.content.Context
import android.net.Uri
import com.cahangir.launcher.core.cahangir.Timetable
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * On-device text recognition of a timetable photo (ML Kit Latin model via Google Play services: free, no key, the image
 * never leaves the phone). Returns lines with boxes for [Timetable.parse]. A recognised line that spans several table
 * cells is cut where the gap between words is much wider than the text height.
 */
object TimetableOcr {
    suspend fun read(context: Context, uri: Uri): List<Timetable.OcrLine> {
        val image = InputImage.fromFilePath(context, uri)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val text = suspendCancellableCoroutine { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resumeWithException(it) }
            }
            return text.textBlocks.flatMap { it.lines }.flatMap { line ->
                val words = line.elements.mapNotNull { e -> e.boundingBox?.let { e.text to it } }.sortedBy { it.second.left }
                if (words.isEmpty()) return@flatMap emptyList()
                val height = words.maxOf { it.second.height() }.coerceAtLeast(1)
                val segments = mutableListOf(mutableListOf(words.first()))
                for (w in words.drop(1)) {
                    if (w.second.left - segments.last().last().second.right > height * 2) segments += mutableListOf(w) else segments.last() += w
                }
                segments.map { seg ->
                    Timetable.OcrLine(seg.joinToString(" ") { it.first }, seg.minOf { it.second.left }, seg.minOf { it.second.top },
                        seg.maxOf { it.second.right }, seg.maxOf { it.second.bottom })
                }
            }
        } finally {
            recognizer.close()
        }
    }
}
