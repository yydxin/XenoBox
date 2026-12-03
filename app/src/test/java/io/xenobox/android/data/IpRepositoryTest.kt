package io.xenobox.android.data

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IpRepositoryTest {
    @Test fun offlineDoesNotMakeRequests() = runBlocking {
        MockWebServer().use { server ->
            val report = repository(server).detect(false, "离线", "example-key")
            assertEquals(Lookup.Failed(LookupFailure.Offline), report.ipv4)
            assertEquals(0, server.requestCount)
        }
    }

    @Test fun optInQueriesReputationAndUsesProviderData() = runBlocking {
        MockWebServer().use { server ->
            server.dispatcher = routes()
            val report = repository(server).detect(true, "Wi-Fi", "test-key")
            assertEquals(Lookup.Found("8.8.8.8"), report.ipv4)
            assertEquals(Lookup.Found("2606:4700:4700::1111"), report.ipv6)
            assertEquals(Lookup.Found(IpMetadata("United States", "California", "AS15169", "Google")), report.metadata)
            assertEquals(Lookup.Found(Reputation("8.8.8.8", 17, 2)), report.reputation)
            assertEquals(4, server.requestCount)
        }
    }

    @Test fun familyFailureDoesNotHideOtherResultsAndDefaultOmitsReputation() = runBlocking {
        MockWebServer().use { server ->
            server.dispatcher = routes(v6 = MockResponse().setResponseCode(503))
            val report = repository(server).detect(true, "Wi-Fi", null)
            assertEquals(Lookup.Found("8.8.8.8"), report.ipv4)
            assertEquals(Lookup.Failed(LookupFailure.Unavailable), report.ipv6)
            assertNull(report.reputation)
            assertEquals(3, server.requestCount)
        }
    }

    @Test fun rateLimitsAndMalformedAddressesAreReported() = runBlocking {
        MockWebServer().use { server ->
            server.dispatcher = routes(
                v4 = MockResponse().setResponseCode(429),
                v6 = MockResponse().setBody("{\"ip\":\"8.8.8.8\"}"),
            )
            val report = repository(server).detect(true, "VPN", null)
            assertEquals(Lookup.Failed(LookupFailure.RateLimited), report.ipv4)
            assertEquals(Lookup.Failed(LookupFailure.InvalidResponse), report.ipv6)
            assertEquals(2, server.requestCount)
        }
    }

    @Test fun timeoutIsReportedIndependently() = runBlocking {
        MockWebServer().use { server ->
            server.dispatcher = routes(
                v6 = MockResponse().setBody("{\"ip\":\"2606:4700:4700::1111\"}").setHeadersDelay(800, TimeUnit.MILLISECONDS),
            )
            val report = repository(server, timeout = 400).detect(true, "Wi-Fi", null)
            assertEquals(Lookup.Found("8.8.8.8"), report.ipv4)
            assertEquals(Lookup.Failed(LookupFailure.Timeout), report.ipv6)
        }
    }

    private fun repository(server: MockWebServer, timeout: Long = 2000) = IpRepository(
        client = OkHttpClient.Builder().callTimeout(timeout, TimeUnit.MILLISECONDS).build(),
        ipv4Endpoint = server.url("/v4"),
        ipv6Endpoint = server.url("/v6"),
        metadataEndpoint = server.url("/meta/"),
        reputationEndpoint = server.url("/risk"),
    )

    private fun routes(
        v4: MockResponse = MockResponse().setBody("{\"ip\":\"8.8.8.8\"}"),
        v6: MockResponse = MockResponse().setBody("{\"ip\":\"2606:4700:4700::1111\"}"),
    ) = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse = when (request.requestUrl?.encodedPath) {
            "/v4" -> v4
            "/v6" -> v6
            "/meta/8.8.8.8" -> MockResponse().setBody(
                """{"success":true,"ip":"8.8.8.8","country":"United States","region":"California","connection":{"asn":15169,"isp":"Google"}}"""
            )
            "/risk" -> if (request.getHeader("Key") == "test-key" &&
                request.requestUrl?.queryParameter("ipAddress") == "8.8.8.8" &&
                request.requestUrl?.queryParameter("maxAgeInDays") == "30"
            ) MockResponse().setBody("""{"data":{"ipAddress":"8.8.8.8","abuseConfidenceScore":17,"totalReports":2}}""")
            else MockResponse().setResponseCode(403)
            else -> MockResponse().setResponseCode(404)
        }
    }
}
