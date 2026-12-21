package com.monsteraltech.skincare.body.mole.validation

import com.monsteraltech.skincare.body.mole.model.AnalysisData
import org.junit.Assert.*
import org.junit.Test

class AnalysisDataValidatorTest {
    private fun analysisWithMetadataEntries(count: Int) = AnalysisData(
        moleId = "m-1",
        analysisResult = "informe",
        riskLevel = "LOW",
        recommendation = "vigilar",
        analysisMetadata = (1..count).associate { "key$it" to it }
    )

    @Test fun `metadata up to the limit is accepted`() {
        val validation = AnalysisDataValidator.validateAnalysisData(
            analysisWithMetadataEntries(AnalysisDataValidator.MAX_METADATA_ENTRIES))
        assertTrue(validation.getErrorMessage(), validation.isValid)
    }

    @Test fun `metadata beyond the limit is rejected with the limit in the message`() {
        val validation = AnalysisDataValidator.validateAnalysisData(
            analysisWithMetadataEntries(AnalysisDataValidator.MAX_METADATA_ENTRIES + 1))
        assertFalse(validation.isValid)
        assertTrue(validation.getErrorMessage().contains("máximo ${AnalysisDataValidator.MAX_METADATA_ENTRIES}"))
    }
}
