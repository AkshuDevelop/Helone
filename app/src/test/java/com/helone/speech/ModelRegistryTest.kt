package com.helone.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ModelRegistryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun registryContainsExactThreeModelLineup() {
        val models = ModelRegistry.models
        assertEquals(3, models.size)

        val expectedIds = listOf(
            "tinyasr_en",
            "zipformer_indian_en",
            "whisper_small_en"
        )
        assertEquals(expectedIds, models.map { it.id })
        assertEquals("tinyasr_en", ModelRegistry.DEFAULT_MODEL_ID)

        val tinyasr = ModelRegistry.getSpec("tinyasr_en")
        assertNotNull(tinyasr)
        assertEquals("TinyASR", tinyasr!!.shortName)
        assertEquals(32, tinyasr.approxSizeMb)
        assertFalse(tinyasr.isTransducer)
        assertTrue(tinyasr.companionUrls.isNotEmpty())

        val zipformer = ModelRegistry.getSpec("zipformer_indian_en")
        assertNotNull(zipformer)
        assertEquals("Zipformer IN", zipformer!!.shortName)
        assertEquals(68, zipformer.approxSizeMb)
        assertTrue(zipformer.isTransducer)

        val whisper = ModelRegistry.getSpec("whisper_small_en")
        assertNotNull(whisper)
        assertEquals("Whisper", whisper!!.shortName)
        assertEquals(240, whisper.approxSizeMb)
        assertFalse(whisper.isTransducer)

        assertNull(ModelRegistry.getSpec("parakeet_tdt"))
        assertNull(ModelRegistry.getSpec("moonshine_v2_small"))
        assertNull(ModelRegistry.getSpec("sensevoice_small"))
        assertNull(ModelRegistry.getSpec("nonexistent_model"))
    }

    @Test
    fun allModelSpecsHaveNonEmptyMetadataAndRequiredFiles() {
        for (spec in ModelRegistry.models) {
            assertTrue("${spec.id} displayName empty", spec.displayName.isNotBlank())
            assertTrue("${spec.id} shortName empty", spec.shortName.isNotBlank())
            assertTrue("${spec.id} approxSizeMb must be > 0", spec.approxSizeMb > 0)
            assertTrue("${spec.id} specialtyTag empty", spec.specialtyTag.isNotBlank())
            assertTrue("${spec.id} guideTitle empty", spec.guideTitle.isNotBlank())
            assertTrue("${spec.id} guideSummary empty", spec.guideSummary.isNotBlank())
            assertTrue("${spec.id} downloadUrl empty", spec.downloadUrl.startsWith("https://"))
            assertTrue("${spec.id} requiredFiles empty", spec.requiredFiles.isNotEmpty())
        }
    }

    @Test
    fun pickFallbackModelIdPrefersDefaultWhenAvailable() {
        val installed = listOf("whisper_small_en", "tinyasr_en", "zipformer_indian_en")
        assertEquals("tinyasr_en", ModelRegistry.pickFallbackModelId(installed, "whisper_small_en"))
    }

    @Test
    fun pickFallbackModelIdFallsBackInRegistryOrderWhenDefaultExcluded() {
        val installed = listOf("whisper_small_en", "zipformer_indian_en", "tinyasr_en")
        assertEquals("zipformer_indian_en", ModelRegistry.pickFallbackModelId(installed, "tinyasr_en"))
    }

    @Test
    fun pickFallbackModelIdReturnsNullWhenNoOtherModelsInstalled() {
        assertNull(ModelRegistry.pickFallbackModelId(listOf("whisper_small_en"), "whisper_small_en"))
        assertNull(ModelRegistry.pickFallbackModelId(emptyList(), "tinyasr_en"))
        assertNull(ModelRegistry.pickFallbackModelId(listOf(""), "tinyasr_en"))
    }

    @Test
    fun hasRequiredFilesInDirRejectsEmptyFilesAndValidatesPatterns() {
        val spec = ModelRegistry.getSpec("zipformer_indian_en")!!
        val modelDir = tempFolder.newFolder("zipformer")
        assertFalse(ModelRegistry.hasRequiredFilesInDir(modelDir, spec))

        // Empty files must be rejected.
        File(modelDir, "encoder.int8.onnx").createNewFile()
        File(modelDir, "decoder.int8.onnx").writeBytes(byteArrayOf(1))
        File(modelDir, "joiner.int8.onnx").writeBytes(byteArrayOf(1))
        File(modelDir, "tokens.txt").writeBytes(byteArrayOf(1))
        assertFalse(ModelRegistry.hasRequiredFilesInDir(modelDir, spec))

        // Populating encoder makes the transducer install valid.
        File(modelDir, "encoder.int8.onnx").writeBytes(byteArrayOf(1, 2, 3))
        assertTrue(ModelRegistry.hasRequiredFilesInDir(modelDir, spec))
    }

    @Test
    fun modelDownloadStateTransitionsAndProperties() {
        var state: ModelDownloadState = ModelDownloadState.Idle
        assertTrue(state is ModelDownloadState.Idle)

        state = ModelDownloadState.Downloading(progress = 0.5f, bytesRead = 500L, totalBytes = 1000L)
        assertTrue(state is ModelDownloadState.Downloading)
        val dl = state as ModelDownloadState.Downloading
        assertEquals(0.5f, dl.progress, 0.0001f)
        assertEquals(500L, dl.bytesRead)
        assertEquals(1000L, dl.totalBytes)

        state = ModelDownloadState.Extracting
        assertTrue(state is ModelDownloadState.Extracting)

        state = ModelDownloadState.Failed("Network timeout")
        assertTrue(state is ModelDownloadState.Failed)
        assertEquals("Network timeout", (state as ModelDownloadState.Failed).message)

        state = ModelDownloadState.Idle
        assertTrue(state is ModelDownloadState.Idle)
    }

    @Test
    fun benchmarkCsvUsesExpectedHeaderAndEscaping() {
        val rows = listOf(
            BenchmarkCsvRow(
                clipId = "clip_01.wav",
                condition = "city_40kmh",
                modelId = "tinyasr_en",
                denoiserEnabled = true,
                latencyMs = 245L,
                expected = "take me home",
                transcript = "take me \"home\"",
                exactMatch = false
            )
        )
        val csv = AsrBenchmarkRunner.buildCsv(rows).trimEnd().lines()
        assertEquals(
            "clip_id,condition,model_id,denoiser_enabled,latency_ms,expected,transcript,exact_match",
            csv[0]
        )
        assertEquals(
            "\"clip_01.wav\",\"city_40kmh\",\"tinyasr_en\",true,245,\"take me home\",\"take me \"\"home\"\"\",false",
            csv[1]
        )
    }
}
