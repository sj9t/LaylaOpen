package com.laylaopen.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelCatalogTest {

    @Test
    fun catalogIsUniqueAndWellFormed() {
        val ids = ModelCatalog.models.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        ModelCatalog.models.forEach { model ->
            assertTrue(model.url.startsWith("https://"))
            assertTrue(model.approxSizeBytes > 0)
            assertTrue(model.targetPath.isNotBlank())
            model.extraFiles.forEach { assertTrue(it.url.startsWith("https://")) }
        }
    }

    @Test
    fun exactlyOneLanguageAndOneImageModelAreRecommended() {
        assertEquals(3, ModelCatalog.models.count { it.kind == ModelKind.LLM })
        assertEquals(1, ModelCatalog.models.count { it.kind == ModelKind.SD })
        assertEquals(1, ModelCatalog.models.count { it.kind == ModelKind.STT })
        assertEquals(1, ModelCatalog.models.count { it.kind == ModelKind.EMBEDDING })
    }

    @Test
    fun formatsSizesReadably() {
        assertEquals("512 B", ModelCatalog.formatBytes(512))
        assertEquals("1 KB", ModelCatalog.formatBytes(1024))
        assertEquals("1 MB", ModelCatalog.formatBytes(1024L * 1024))
    }
}
