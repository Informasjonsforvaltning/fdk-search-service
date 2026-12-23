package no.digdir.fdk.searchservice.unit

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import no.digdir.fdk.searchservice.data.EU_HVD_DATASET_TYPE
import no.digdir.fdk.searchservice.data.NATIONAL_BASIC_DATA_TYPE
import no.digdir.fdk.searchservice.data.TEST_CONCEPT_HIT_ALL_FIELDS
import no.digdir.fdk.searchservice.data.TEST_DATASET_FILTERS
import no.digdir.fdk.searchservice.data.TEST_DATASET_HIT_ALL_FIELDS
import no.digdir.fdk.searchservice.data.TEST_DATASET_HIT_IS_OPEN
import no.digdir.fdk.searchservice.data.TEST_NULL_CONCEPT
import no.digdir.fdk.searchservice.mapper.toSearchObject
import no.digdir.fdk.searchservice.model.Concept
import no.digdir.fdk.searchservice.model.LocalizedStrings
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

@Tag("unit")
class MappingTest {
    @Test
    fun `hiddenTerm and altTerm relations to searchObject additionalTitle`() {
        assertEquals(
            expectedAdditionalTitles,
            TEST_CONCEPT_HIT_ALL_FIELDS.toSearchObject(id = "1234", timestamp = 1727765537686).additionalTitles,
        )
    }

    @Test
    fun `dcatProfiles from the parsed dataset are kept in the search object`() {
        assertEquals(
            setOf("MOBILITY_DCAT_AP"),
            TEST_DATASET_FILTERS.toSearchObject(id = "1234", timestamp = 1727765537686).dcatProfiles,
        )
    }

    @Test
    fun `dctType from the parsed dataset is mapped to datasetType`() {
        assertEquals(
            setOf(EU_HVD_DATASET_TYPE, NATIONAL_BASIC_DATA_TYPE),
            TEST_DATASET_FILTERS.toSearchObject(id = "1234", timestamp = 1727765537686).datasetType?.map { it.uri }?.toSet(),
        )
    }

    @Test
    fun `wasGeneratedBy from the parsed dataset is mapped`() {
        assertEquals(
            setOf("collecting-from-user", "ai-creation"),
            TEST_DATASET_HIT_IS_OPEN.toSearchObject(id = "1234", timestamp = 1727765537686).wasGeneratedBy?.map { it.code }?.toSet(),
        )
    }

    @Test
    fun `datasets without dcatProfiles map to null`() {
        assertEquals(
            null,
            TEST_DATASET_HIT_ALL_FIELDS.toSearchObject(id = "1234", timestamp = 1727765537686).dcatProfiles,
        )
    }

    @Test
    fun `concept status is mapped to conceptStatus`() {
        assertEquals(
            LocalizedStrings(nb = "gjeldende", nn = "gjeldande", no = "gjeldende", en = "current"),
            TEST_CONCEPT_HIT_ALL_FIELDS.toSearchObject(id = "1234", timestamp = 1727765537686).conceptStatus,
        )
    }

    @Test
    fun `concept without status has no conceptStatus`() {
        assertEquals(null, TEST_NULL_CONCEPT.toSearchObject(id = "1234", timestamp = 1727765537686).conceptStatus)
    }

    @Test
    fun `status in the parse event is read into the concept`() {
        val concept: Concept = jacksonObjectMapper().readValue(
            """{"identifier":"concept.uri","status":{"nb":"utkast","en":"draft"}}""",
        )
        assertEquals(
            LocalizedStrings(nb = "utkast", nn = null, no = null, en = "draft"),
            concept.toSearchObject(id = "1234", timestamp = 1727765537686).conceptStatus,
        )
    }

    @Test
    fun `datasets have no conceptStatus`() {
        assertEquals(null, TEST_DATASET_HIT_ALL_FIELDS.toSearchObject(id = "1234", timestamp = 1727765537686).conceptStatus)
    }
}

val expectedAdditionalTitles =
    setOf(
        LocalizedStrings(
            "NB: Frarådet term",
            "NN: Fråråda term",
            "NO: Frarådet term",
            "EN: Hidden term",
        ),
        LocalizedStrings(
            "NB: Tillatt term",
            "NN: Tillatt term",
            "NO: Tillatt term",
            "EN: Alternative term",
        ),
    )
