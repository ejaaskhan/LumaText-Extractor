package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import com.example.data.settings.OcrLanguage
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

sealed interface OcrOutcome {
    data class Success(
        val text: String,
        val language: OcrLanguage,
        val durationMs: Long
    ) : OcrOutcome

    data class Empty(
        val language: OcrLanguage,
        val durationMs: Long
    ) : OcrOutcome

    data class MissingBengaliData(
        val expectedPath: String
    ) : OcrOutcome

    data class Error(
        val message: String
    ) : OcrOutcome
}

class OcrManager(private val context: Context) {

    private val latinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val tessRootDir: File
        get() = File(context.filesDir, "tesseract")

    private val tessDataDir: File
        get() = File(tessRootDir, "tessdata")

    fun bengaliTrainedDataFile(): File = File(tessDataDir, "ben.traineddata")

    fun isBengaliModelReady(): Boolean {
        val localFile = bengaliTrainedDataFile()
        if (localFile.exists() && localFile.length() > 100_000L) return true
        return tryCopyAssetTrainedData("ben.traineddata", localFile)
    }

    suspend fun importBengaliTrainedData(uri: Uri): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            tessDataDir.mkdirs()
            val target = bengaliTrainedDataFile()
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output)
                }
            } ?: error("Unable to read selected file")
            require(target.length() > 50_000L) {
                "Selected file is too small to be a valid ben.traineddata model."
            }
            target
        }
    }

    suspend fun recognize(
        bitmap: Bitmap,
        language: OcrLanguage
    ): OcrOutcome = withContext(Dispatchers.Default) {
        val startMs = SystemClock.elapsedRealtime()
        val prepared = prepareBitmapForOcr(bitmap)
        try {
            when (language) {
                OcrLanguage.ENGLISH -> runMlKitEnglish(prepared, startMs)
                OcrLanguage.BENGALI -> runTesseractBengali(prepared, startMs)
            }
        } catch (t: Throwable) {
            OcrOutcome.Error(t.localizedMessage ?: "Offline OCR failed unexpectedly.")
        } finally {
            if (prepared !== bitmap && !prepared.isRecycled) {
                prepared.recycle()
            }
        }
    }

    private suspend fun runMlKitEnglish(bitmap: Bitmap, startMs: Long): OcrOutcome {
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        val visionText = latinRecognizer.process(inputImage).await()

        val wordBoxes = mutableListOf<OcrWordBox>()
        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                if (line.elements.isNotEmpty()) {
                    for (element in line.elements) {
                        val rect = element.boundingBox ?: continue
                        wordBoxes.add(
                            OcrWordBox(
                                text = element.text,
                                left = rect.left.toFloat(),
                                top = rect.top.toFloat(),
                                right = rect.right.toFloat(),
                                bottom = rect.bottom.toFloat()
                            )
                        )
                    }
                } else {
                    val rect = line.boundingBox ?: continue
                    wordBoxes.add(
                        OcrWordBox(
                            text = line.text,
                            left = rect.left.toFloat(),
                            top = rect.top.toFloat(),
                            right = rect.right.toFloat(),
                            bottom = rect.bottom.toFloat()
                        )
                    )
                }
            }
        }

        val formatted = if (wordBoxes.isNotEmpty()) {
            PowerToysTextFormatter.format(wordBoxes)
        } else {
            visionText.text.trim()
        }

        val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
        return if (formatted.isBlank()) {
            OcrOutcome.Empty(language = OcrLanguage.ENGLISH, durationMs = elapsed)
        } else {
            OcrOutcome.Success(
                text = formatted,
                language = OcrLanguage.ENGLISH,
                durationMs = elapsed
            )
        }
    }

    private fun runTesseractBengali(bitmap: Bitmap, startMs: Long): OcrOutcome {
        if (!isBengaliModelReady()) {
            return OcrOutcome.MissingBengaliData(bengaliTrainedDataFile().absolutePath)
        }

        val argbBitmap = if (bitmap.config != Bitmap.Config.ARGB_8888) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }

        val tess = TessBaseAPI()
        return try {
            val initialized = tess.init(tessRootDir.absolutePath, OcrLanguage.BENGALI.tessCode)
            if (!initialized) {
                return OcrOutcome.Error(
                    "Failed to initialize offline Tesseract Bengali engine. Re-import ben.traineddata in Settings."
                )
            }
            tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
            tess.setImage(argbBitmap)
            val fallbackText = tess.utF8Text.orEmpty().trim()

            val wordBoxes = mutableListOf<OcrWordBox>()
            val iterator = tess.resultIterator
            if (iterator != null) {
                iterator.begin()
                do {
                    val word = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                    val box = iterator.getBoundingBox(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                    if (!word.isNullOrBlank() && box != null && box.size >= 4) {
                        wordBoxes.add(
                            OcrWordBox(
                                text = word,
                                left = box[0].toFloat(),
                                top = box[1].toFloat(),
                                right = box[2].toFloat(),
                                bottom = box[3].toFloat()
                            )
                        )
                    }
                } while (iterator.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
                iterator.delete()
            }

            val formatted = if (wordBoxes.isNotEmpty()) {
                PowerToysTextFormatter.format(wordBoxes)
            } else {
                fallbackText
            }
            val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
            if (formatted.isBlank()) {
                OcrOutcome.Empty(language = OcrLanguage.BENGALI, durationMs = elapsed)
            } else {
                OcrOutcome.Success(
                    text = formatted,
                    language = OcrLanguage.BENGALI,
                    durationMs = elapsed
                )
            }
        } finally {
            tess.recycle()
            if (argbBitmap !== bitmap && !argbBitmap.isRecycled) {
                argbBitmap.recycle()
            }
        }
    }

    private fun tryCopyAssetTrainedData(fileName: String, target: File): Boolean {
        return try {
            context.assets.open("tessdata/$fileName").use { input ->
                tessDataDir.mkdirs()
                FileOutputStream(target).use { output ->
                    input.copyTo(output)
                }
            }
            target.exists() && target.length() > 100_000L
        } catch (_: Exception) {
            false
        }
    }

    private fun prepareBitmapForOcr(source: Bitmap): Bitmap {
        val longest = max(source.width, source.height)
        val scale = when {
            longest > 2200 -> 2200f / longest
            longest in 1..320 -> 2.0f
            else -> 1.0f
        }
        if (scale == 1.0f) return source
        val newW = (source.width * scale).roundToInt().coerceAtLeast(1)
        val newH = (source.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, newW, newH, true)
    }
}
