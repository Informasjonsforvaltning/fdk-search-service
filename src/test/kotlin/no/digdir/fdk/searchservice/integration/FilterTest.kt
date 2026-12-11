package no.digdir.fdk.searchservice.integration

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import no.digdir.fdk.searchservice.data.NATIONAL_BASIC_DATA_TYPE
import no.digdir.fdk.searchservice.data.NATIONAL_HVD_TYPE
import no.digdir.fdk.searchservice.data.TEST_DATASET_FILTERS
import no.digdir.fdk.searchservice.data.TEST_DATASET_HIT_ALL_FIELDS
import no.digdir.fdk.searchservice.model.SearchFilter
import no.digdir.fdk.searchservice.model.SearchFilters
import no.digdir.fdk.searchservice.model.SearchOperation
import no.digdir.fdk.searchservice.model.SearchResult
import no.digdir.fdk.searchservice.model.SearchType
import no.digdir.fdk.searchservice.model.SortDirection
import no.digdir.fdk.searchservice.model.SortField
import no.digdir.fdk.searchservice.model.SortFieldEnum
import no.digdir.fdk.searchservice.utils.ApiTestContext
import no.digdir.fdk.searchservice.utils.createEmptySearchFilters
import no.digdir.fdk.searchservice.utils.requestApi
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.HttpMethod
import org.springframework.test.context.ContextConfiguration

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(
    properties = ["spring.profiles.active=test"],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
)
@ContextConfiguration(initializers = [ApiTestContext.Initializer::class])
@Tag("integration")
class FilterTest : ApiTestContext() {
    private val mapper = jacksonObjectMapper()
    private val searchFilter = createEmptySearchFilters()
    private val datasetsPath = "/search/datasets"
    private val dataservicesPath = "/search/dataservices"
    private val allResourcesPath = "/search"

    private fun search(operation: SearchOperation, path: String = datasetsPath): SearchResult {
        val searchBody = mapper.writeValueAsString(operation)
        val response = requestApi(path, port, searchBody, HttpMethod.POST)
        Assertions.assertEquals(200, response["status"])
        return mapper.readValue(response["body"] as String)
    }

    private fun searchWithFilters(filters: SearchFilters, path: String = datasetsPath): SearchResult =
        search(SearchOperation(filters = filters), path)

    @Nested
    inner class IsOpen {
        @Test
        fun `filter datasets on isOpen = true`() {
            val result = searchWithFilters(searchFilter.copy(openData = SearchFilter(true)))
            Assertions.assertNotEquals(0, result.hits.size)

            for (dataset in result.hits) {
                Assertions.assertTrue(dataset.isOpenData ?: false)
            }
        }

        @Test
        fun `filter datasets on isOpen = false`() {
            val result = searchWithFilters(searchFilter.copy(openData = SearchFilter(false)))
            Assertions.assertNotEquals(0, result.hits.size)

            for (dataset in result.hits) {
                Assertions.assertTrue(dataset.isOpenData == false)
            }
        }

        @Test
        fun `openData and accessRights are OR'd with each other`() {
            val result =
                searchWithFilters(
                    searchFilter.copy(
                        openData = SearchFilter(true),
                        accessRights = SearchFilter(listOf("PUBLIC")),
                    ),
                    allResourcesPath,
                )
            Assertions.assertTrue(result.hits.isNotEmpty())
            Assertions.assertTrue(
                result.hits.all { it.isOpenData == true || it.accessRights?.code?.contains("PUBLIC") == true },
            )
            val matchingBoth =
                result.hits.count {
                    it.isOpenData == true && it.accessRights?.code?.contains("PUBLIC") == true
                }
            Assertions.assertTrue(result.hits.size > matchingBoth)
        }
    }

    @Nested
    inner class AccessRight {
        @Test
        fun `filter datasets on accessRight = 'PUBLIC'`() {
            val result = searchWithFilters(searchFilter.copy(accessRights = SearchFilter(listOf("PUBLIC"))))
            Assertions.assertNotEquals(0, result.hits.size)

            for (dataset in result.hits) {
                Assertions.assertTrue(dataset.accessRights?.code?.contains("PUBLIC") ?: false)
            }
        }

        @Test
        fun `filter datasets on non valid accessRight returns empty list`() {
            val result = searchWithFilters(searchFilter.copy(accessRights = SearchFilter(listOf(""))))
            Assertions.assertEquals(0, result.hits.size)
        }

        @Test
        fun `filter datasets on multiple accessRights matches any selected value`() {
            val validValues = listOf("PUBLIC", "accessRights > code")
            val result = searchWithFilters(searchFilter.copy(accessRights = SearchFilter(validValues)))
            Assertions.assertTrue(result.hits.isNotEmpty())
            Assertions.assertTrue(
                result.hits.all { dataset -> dataset.accessRights?.code in validValues },
            )
        }

        @Test
        fun `filter on accessRights null matches missing field`() {
            val result =
                searchWithFilters(searchFilter.copy(accessRights = SearchFilter(listOf("null"))), allResourcesPath)
            Assertions.assertTrue(result.hits.isNotEmpty())
            Assertions.assertTrue(result.hits.all { it.accessRights == null })
        }

        @Test
        fun `filter on accessRights PUBLIC or null matches either`() {
            val result =
                searchWithFilters(
                    searchFilter.copy(accessRights = SearchFilter(listOf("PUBLIC", "null"))),
                    allResourcesPath,
                )
            Assertions.assertTrue(result.hits.isNotEmpty())
            Assertions.assertTrue(
                result.hits.all { it.accessRights?.code == "PUBLIC" || it.accessRights == null },
            )
            Assertions.assertTrue(result.hits.any { it.accessRights?.code == "PUBLIC" })
            Assertions.assertTrue(result.hits.any { it.accessRights == null })
        }
    }

    @Nested
    inner class DataTheme {
        @Test
        fun `filter datasets on one theme, theme = 'REGI'`() {
            val result = searchWithFilters(searchFilter.copy(dataTheme = SearchFilter(listOf("REGI"))))
            Assertions.assertTrue(result.hits.isNotEmpty())

            val validValues = listOf("REGI")
            val allThemesValid =
                result.hits.all { dataset ->
                    dataset.dataTheme?.map { it.code }?.containsAll(validValues) ?: false
                }
            Assertions.assertTrue(allThemesValid)
        }

        @Test
        fun `filter datasets on multiple themes, theme = 'ENVI,REGI'`() {
            val result = searchWithFilters(searchFilter.copy(dataTheme = SearchFilter(listOf("ENVI", "REGI"))))
            Assertions.assertNotEquals(0, result.hits.size)

            val validValues = listOf("ENVI", "REGI")
            val allThemesValid =
                result.hits.all { dataset ->
                    dataset.dataTheme?.map { it.code }?.any { it in validValues } ?: false
                }
            Assertions.assertTrue(allThemesValid)
        }

        @Test
        fun `filter datasets on non-existing theme = '1234' should return nothing`() {
            val result = searchWithFilters(searchFilter.copy(dataTheme = SearchFilter(listOf("1234"))))
            Assertions.assertEquals(0, result.hits.size)
        }
    }

    @Nested
    inner class Provenance {
        @Test
        fun `filter datasets on provenance = 'BRUKER'`() {
            val result = searchWithFilters(searchFilter.copy(provenance = SearchFilter(listOf("BRUKER"))))
            Assertions.assertNotEquals(0, result.hits.size)

            for (dataset in result.hits) {
                Assertions.assertEquals("BRUKER", dataset.provenance?.code)
            }
        }

        @Test
        fun `filter datasets on non valid provenance = '1234' should return nothing`() {
            val result = searchWithFilters(searchFilter.copy(provenance = SearchFilter(listOf("1234"))))
            Assertions.assertEquals(0, result.hits.size)
        }

        @Test
        fun `filter datasets on multiple provenances matches any selected value`() {
            val validValues = listOf("BRUKER", "Test provenance > code")
            val result = searchWithFilters(searchFilter.copy(provenance = SearchFilter(validValues)))
            Assertions.assertTrue(result.hits.isNotEmpty())
            Assertions.assertTrue(
                result.hits.all { dataset -> dataset.provenance?.code in validValues },
            )
        }

        @Test
        fun `filter datasets on a provenance activity type from wasGeneratedBy`() {
            val result = searchWithFilters(searchFilter.copy(provenance = SearchFilter(listOf("ai-creation"))))
            Assertions.assertEquals(listOf("dataset.uri.2"), result.hits.map { it.uri })
        }

        @Test
        fun `filter datasets on old and new provenance values matches either field`() {
            val result = searchWithFilters(searchFilter.copy(provenance = SearchFilter(listOf("BRUKER", "collecting-from-user"))))
            Assertions.assertTrue(result.hits.map { it.uri }.containsAll(listOf(TEST_DATASET_FILTERS.uri, "dataset.uri.2")))
            Assertions.assertTrue(
                result.hits.all { dataset ->
                    dataset.provenance?.code == "BRUKER" || dataset.wasGeneratedBy?.any { it.code == "collecting-from-user" } == true
                },
            )
        }
    }

    @Nested
    inner class Spatial {
        @Test
        fun `filter datasets on one spatial`() {
            val result = searchWithFilters(
                searchFilter.copy(
                    spatial = SearchFilter(listOf("https://data.geonorge.no/administrativeEnheter/nasjon/id/173163")),
                ),
            )
            Assertions.assertNotEquals(0, result.hits.size)

            val validValues = listOf("https://data.geonorge.no/administrativeEnheter/nasjon/id/173163")
            val allThemesValid =
                result.hits.all { dataset ->
                    dataset.spatial?.map { it.uri }?.containsAll(validValues) ?: false
                }
            Assertions.assertTrue(allThemesValid)
        }

        @Test
        fun `filter datasets on multiple spatial`() {
            val result = searchWithFilters(
                searchFilter.copy(
                    spatial = SearchFilter(
                        listOf(
                            "https://data.geonorge.no/administrativeEnheter/nasjon/id/173163",
                            "http://sws.geonames.org/2510769/",
                        ),
                    ),
                ),
            )
            Assertions.assertNotEquals(0, result.hits.size)

            val validValues = listOf(
                "https://data.geonorge.no/administrativeEnheter/nasjon/id/173163",
                "http://sws.geonames.org/2510769/",
            )
            val allSpatialValid =
                result.hits.all { dataset ->
                    dataset.spatial?.map { it.uri }?.any { it in validValues } ?: false
                }
            Assertions.assertTrue(allSpatialValid)
        }

        @Test
        fun `filter datasets on non-existing spatial = '1234' should return nothing`() {
            val result = searchWithFilters(searchFilter.copy(spatial = SearchFilter(listOf("1234"))))
            Assertions.assertEquals(0, result.hits.size)
        }

        @Test
        fun `filter datasets on one spatial with path segments`() {
            val result = searchWithFilters(
                searchFilter.copy(
                    spatial = SearchFilter(listOf("https://data.geonorge.no/administrativeEnheter/fylke/id/1421")),
                ),
            )
            Assertions.assertNotEquals(0, result.hits.size)

            val validValues = listOf("https://data.geonorge.no/administrativeEnheter/fylke/id/1421")
            val allThemesValid =
                result.hits.all { dataset ->
                    dataset.spatial?.map { it.uri }?.containsAll(validValues) ?: false
                }
            Assertions.assertTrue(allThemesValid)
        }
    }

    @Nested
    inner class LosTheme {
        @Test
        fun `filter datasets on multiple los`() {
            val validValues = listOf("familie-og-barn", "demokrati-og-innbyggerrettigheter/politikk-og-valg")
            val result = searchWithFilters(searchFilter.copy(losTheme = SearchFilter(validValues)))
            Assertions.assertNotEquals(0, result.hits.size)

            val allThemesValid =
                result.hits.all { dataset ->
                    dataset.losTheme?.flatMap { it.losPaths ?: emptySet() }?.any { it in validValues } ?: false
                }
            Assertions.assertTrue(allThemesValid)
        }

        @Test
        fun `filter datasets on non-existing los = '1234' should return nothing`() {
            val result = searchWithFilters(searchFilter.copy(losTheme = SearchFilter(listOf("1234"))))
            Assertions.assertEquals(0, result.hits.size)
        }

        @Test
        fun `filtering datasets by parent category should include hits from subcategories`() {
            val result = searchWithFilters(searchFilter.copy(losTheme = SearchFilter(listOf("demokrati-og-innbyggerrettigheter"))))
            Assertions.assertNotEquals(0, result.hits.size)

            val allThemesValid =
                result.hits.all { searchObject ->
                    searchObject.losTheme?.any { losNode ->
                        losNode.losPaths?.any { losPath -> losPath.startsWith("demokrati-og-innbyggerrettigheter") } ?: false
                    } ?: false
                }
            Assertions.assertTrue(allThemesValid)
        }
    }

    @Nested
    inner class OrgPath {
        @Test
        fun `filter datasets on orgPath = 'FYLKE'`() {
            val result = searchWithFilters(searchFilter.copy(orgPath = SearchFilter(listOf("/FYLKE"))))
            Assertions.assertNotEquals(0, result.hits.size)

            for (dataset in result.hits) {
                Assertions.assertEquals("/FYLKE", dataset.organization?.orgPath)
            }
        }

        @Test
        fun `filter datasets on non-existing orgPath = '1234' should return nothing`() {
            val result = searchWithFilters(searchFilter.copy(orgPath = SearchFilter(value = listOf("/1234"))))
            Assertions.assertEquals(0, result.hits.size)
        }

        @Test
        fun `filtering datasets by parent category should include hits from subcategories`() {
            val result = searchWithFilters(searchFilter.copy(orgPath = SearchFilter(listOf("/STAT"))))
            Assertions.assertNotEquals(0, result.hits.size)

            val allThemesValid = result.hits.all { dataset -> dataset.organization?.orgPath?.startsWith("/STAT") ?: false }
            Assertions.assertTrue(allThemesValid)
        }

        @Test
        fun `filter datasets on multiple orgPaths matches any selected value`() {
            val validValues = listOf("/FYLKE", "/STAT/272417858")
            val result = searchWithFilters(searchFilter.copy(orgPath = SearchFilter(validValues)))
            Assertions.assertTrue(result.hits.isNotEmpty())
            Assertions.assertTrue(
                result.hits.all { dataset -> dataset.organization?.orgPath in validValues },
            )
        }

        @Test
        fun `filter on orgPath null matches missing field`() {
            val result =
                searchWithFilters(searchFilter.copy(orgPath = SearchFilter(listOf("null"))), allResourcesPath)
            Assertions.assertTrue(result.hits.isNotEmpty())
            Assertions.assertTrue(result.hits.all { it.organization?.orgPath == null })
        }

        @Test
        fun `filter on orgPath FYLKE or null matches either`() {
            val result =
                searchWithFilters(
                    searchFilter.copy(orgPath = SearchFilter(listOf("/FYLKE", "null"))),
                    allResourcesPath,
                )
            Assertions.assertTrue(result.hits.isNotEmpty())
            Assertions.assertTrue(
                result.hits.all {
                    it.organization?.orgPath == "/FYLKE" || it.organization?.orgPath == null
                },
            )
            Assertions.assertTrue(result.hits.any { it.organization?.orgPath == "/FYLKE" })
            Assertions.assertTrue(result.hits.any { it.organization?.orgPath == null })
        }
    }

    @Nested
    inner class FdkFormatPrefixed {
        @Test
        fun `filter datasets on list of formats`() {
            val selectedFormats = listOf("MEDIA_TYPE tiff", "FILE_TYPE SHP")
            val result =
                searchWithFilters(
                    searchFilter.copy(formats = SearchFilter(value = selectedFormats)),
                )
            Assertions.assertTrue(result.hits.isNotEmpty())

            val allFormatsValid =
                result.hits.all { dataset ->
                    dataset.fdkFormatPrefixed?.any { it in selectedFormats } ?: false
                }
            Assertions.assertTrue(allFormatsValid)
        }

        @Test
        fun `filter datasets on non-existing format = '1234' should return nothing`() {
            val result = searchWithFilters(searchFilter.copy(formats = SearchFilter(value = listOf("1234"))))
            Assertions.assertEquals(0, result.hits.size)
        }

        @Test
        fun `filter data services on format`() {
            val result =
                searchWithFilters(
                    searchFilter.copy(formats = SearchFilter(value = listOf("MEDIA_TYPE turtle"))),
                    dataservicesPath,
                )
            Assertions.assertTrue(result.hits.isNotEmpty())

            val validValues = listOf("MEDIA_TYPE turtle", "UNKNOWN")
            val allFormatsValid = result.hits.all { dataset -> dataset.fdkFormatPrefixed?.all { validValues.contains(it) } ?: false }
            Assertions.assertTrue(allFormatsValid)
        }
    }

    @Nested
    inner class Relations {
        @Test
        fun `get relations to dataset`() {
            val result = searchWithFilters(searchFilter.copy(relations = SearchFilter(TEST_DATASET_FILTERS.uri!!)))
            Assertions.assertNotEquals(0, result.hits.size)

            val validValues =
                result.hits.all { searchObject ->
                    searchObject.relations?.any { relation -> relation.uri == TEST_DATASET_FILTERS.uri } ?: false
                }
            Assertions.assertTrue(validValues)
        }

        @Test
        fun `filter datasets on non-existing uri = '1234' should return nothing`() {
            val result = searchWithFilters(searchFilter.copy(relations = SearchFilter("1234")))
            Assertions.assertTrue(result.hits.isEmpty())
        }
    }

    @Nested
    inner class LastXDays {
        @Test
        fun `filter datasets on harvested last 7 days`() {
            val result = searchWithFilters(searchFilter.copy(lastXDays = SearchFilter(7)))
            Assertions.assertNotEquals(0, result.hits.size)
        }

        @Test
        fun `filter datasets on harvested 1 day ago should return no hits`() {
            val result = searchWithFilters(searchFilter.copy(lastXDays = SearchFilter(1)))
            Assertions.assertEquals(0, result.hits.size)
        }
    }

    @Nested
    inner class LastXDaysModified {
        @Test
        fun `filter datasets on modified last 7 days`() {
            val result = searchWithFilters(searchFilter.copy(lastXDaysModified = SearchFilter(7)))
            Assertions.assertNotEquals(0, result.hits.size)
        }

        @Test
        fun `filter datasets on modified 1 day ago should return no hits`() {
            val result = searchWithFilters(searchFilter.copy(lastXDaysModified = SearchFilter(1)))
            Assertions.assertEquals(0, result.hits.size)
        }
    }

    @Nested
    inner class Uris {
        @Test
        fun `filter datasets by uri dataset uri 2`() {
            val result = searchWithFilters(searchFilter.copy(uri = SearchFilter(listOf("dataset.uri.2"))))
            Assertions.assertNotEquals(0, result.hits.size)
        }

        @Test
        fun `filter by uri should return no hits`() {
            val result = searchWithFilters(searchFilter.copy(uri = SearchFilter(listOf("dataset.uri.doesNotExist"))))
            Assertions.assertEquals(0, result.hits.size)
        }

        @Test
        fun `filter by several uris`() {
            val uris = listOf("dataset.uri.2", "concept.uri.0")
            val result = searchWithFilters(searchFilter.copy(uri = SearchFilter(uris)), allResourcesPath)
            Assertions.assertEquals(2, result.hits.size)
            Assertions.assertTrue(result.hits.map { it.uri }.containsAll(uris))
        }
    }

    @Nested
    inner class DcatProfiles {
        @Test
        fun `filter datasets on a single profile`() {
            val result = searchWithFilters(searchFilter.copy(dcatProfiles = SearchFilter(listOf("MOBILITY_DCAT_AP"))))
            Assertions.assertEquals(2, result.hits.size)
            Assertions.assertTrue(result.hits.map { it.uri }.containsAll(listOf(TEST_DATASET_FILTERS.uri, "dataset.uri.2")))
        }

        @Test
        fun `filter datasets on several profiles matches datasets described by any of them`() {
            val result =
                searchWithFilters(searchFilter.copy(dcatProfiles = SearchFilter(listOf("MOBILITY_DCAT_AP", "HVD_DCAT_AP_NO"))))
            Assertions.assertEquals(2, result.hits.size)
            Assertions.assertTrue(result.hits.map { it.uri }.containsAll(listOf(TEST_DATASET_FILTERS.uri, "dataset.uri.2")))
        }

        @Test
        fun `combining exclusive profiles matches datasets described by either`() {
            val result =
                searchWithFilters(searchFilter.copy(dcatProfiles = SearchFilter(listOf("MOBILITY_DCAT_AP", "DCAT_AP_NO"))))
            Assertions.assertEquals(4, result.hits.size)
            Assertions.assertTrue(
                result.hits.map { it.uri }.containsAll(
                    listOf(TEST_DATASET_FILTERS.uri, "dataset.uri.2", "Test uri 1001", TEST_DATASET_HIT_ALL_FIELDS.uri),
                ),
            )
        }

        @Test
        fun `filter on the default profile also matches datasets without the field`() {
            val result = searchWithFilters(searchFilter.copy(dcatProfiles = SearchFilter(listOf("DCAT_AP_NO"))))
            Assertions.assertEquals(2, result.hits.size)
            Assertions.assertTrue(result.hits.map { it.uri }.containsAll(listOf("Test uri 1001", TEST_DATASET_HIT_ALL_FIELDS.uri)))
        }

        @Test
        fun `the default profile does not pull in other resource types without the field`() {
            val result =
                searchWithFilters(searchFilter.copy(dcatProfiles = SearchFilter(listOf("DCAT_AP_NO"))), allResourcesPath)
            Assertions.assertNotEquals(0, result.hits.size)
            Assertions.assertTrue(result.hits.all { it.searchType == SearchType.DATASET })
        }

        @Test
        fun `filter on an unknown profile returns no hits`() {
            val result = searchWithFilters(searchFilter.copy(dcatProfiles = SearchFilter(listOf("NOT_A_PROFILE"))))
            Assertions.assertEquals(0, result.hits.size)
        }
    }

    @Nested
    inner class DatasetType {
        @Test
        fun `filter datasets on a single dataset type`() {
            val result = searchWithFilters(searchFilter.copy(datasetType = SearchFilter(listOf(NATIONAL_HVD_TYPE))))
            Assertions.assertEquals(1, result.hits.size)
            Assertions.assertEquals("dataset.uri.2", result.hits.first().uri)
        }

        @Test
        fun `filter datasets on several dataset types matches datasets of any of them`() {
            val result =
                searchWithFilters(searchFilter.copy(datasetType = SearchFilter(listOf(NATIONAL_HVD_TYPE, NATIONAL_BASIC_DATA_TYPE))))
            Assertions.assertEquals(2, result.hits.size)
            Assertions.assertTrue(result.hits.map { it.uri }.containsAll(listOf(TEST_DATASET_FILTERS.uri, "dataset.uri.2")))
        }

        @Test
        fun `filter on an unknown dataset type returns no hits`() {
            val result = searchWithFilters(searchFilter.copy(datasetType = SearchFilter(listOf("https://example.com/unknown"))))
            Assertions.assertEquals(0, result.hits.size)
        }
    }

    @Nested
    inner class Sorting {
        @Test
        fun `sorting on descending firstHarvested returns correct order`() {
            val operation = SearchOperation(sort = SortField(field = SortFieldEnum.FIRST_HARVESTED, direction = SortDirection.DESC))
            val result = search(operation, allResourcesPath)
            Assertions.assertTrue(1 < result.hits.size)

            val expectedResult = result.hits.sortedByDescending { it.metadata?.firstHarvested }
            Assertions.assertTrue(expectedResult == result.hits)
        }
    }
}
