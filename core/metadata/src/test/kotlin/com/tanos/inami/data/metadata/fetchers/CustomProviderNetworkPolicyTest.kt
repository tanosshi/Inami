package com.tanos.inami.data.metadata.fetchers

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.net.InetAddress

class CustomProviderNetworkPolicyTest {

    @Test
    fun `rejects non HTTPS URLs and embedded credentials`() {
        val policy = CustomProviderNetworkPolicy()

        listOf(
            "http://example.com",
            "file:///tmp/secret",
            "content://settings/system",
            "https://user:password@example.com",
        ).forEach { url ->
            assertThrows(CustomProviderNetworkException::class.java) {
                policy.requireSafeUrl(url)
            }
        }
    }

    @Test
    fun `rejects loopback link local and private resolved addresses`() {
        val policy = CustomProviderNetworkPolicy()

        listOf("127.0.0.1", "169.254.10.20", "192.168.1.10", "fc00::1").forEach { address ->
            assertThrows(CustomProviderNetworkException::class.java) {
                policy.requireSafeAddresses("provider.example", listOf(InetAddress.getByName(address)))
            }
        }
    }

    @Test
    fun `developer mode only permits private addresses`() {
        val policy = CustomProviderNetworkPolicy(allowPrivateNetworks = true)

        policy.requireSafeAddresses(
            "provider.example",
            listOf(InetAddress.getByName("192.168.1.10")),
        )
        assertThrows(CustomProviderNetworkException::class.java) {
            policy.requireSafeAddresses(
                "provider.example",
                listOf(InetAddress.getByName("127.0.0.1")),
            )
        }
    }

    @Test
    fun `blocks transport headers and strips secrets across hosts`() {
        val policy = CustomProviderNetworkPolicy()

        listOf("Host", "Content-Length", "Transfer-Encoding", "Proxy-Authorization").forEach { name ->
            assertThrows(CustomProviderNetworkException::class.java) {
                policy.requireSafeHeaders(mapOf(name to "value"))
            }
        }
        val redirected = policy.withoutSensitiveHeaders(
            mapOf(
                "Authorization" to "Bearer secret",
                "Cookie" to "session=secret",
                "Accept" to "application/json",
            ),
        )
        assertFalse(redirected.containsKey("Authorization"))
        assertFalse(redirected.containsKey("Cookie"))
        assertEquals("application/json", redirected["Accept"])
    }

    @Test
    fun `rechecks redirects and reports final host`() {
        val http = CustomProviderHttp(
            OkHttpClient.Builder()
                .addInterceptor(
                    Interceptor { chain ->
                        val request = chain.request()
                        if (request.url.host == "first.example") {
                            response(request, 302, "", "https://final.example/result")
                        } else {
                            response(request, 200, """{"ok":true}""")
                        }
                    },
                )
                .build(),
        )

        val result = http.get("https://first.example/start", emptyMap())

        assertEquals("final.example", result?.finalHost)
        assertEquals("""{"ok":true}""", result?.body)
    }

    @Test
    fun `limits redirects and response size`() {
        val redirects = CustomProviderHttp(
            OkHttpClient.Builder()
                .addInterceptor(
                    Interceptor { chain ->
                        response(chain.request(), 302, "", chain.request().url.toString())
                    },
                )
                .build(),
        )
        assertThrows(CustomProviderNetworkException::class.java) {
            redirects.get("https://redirect.example/start", emptyMap())
        }

        val oversized = CustomProviderHttp(
            OkHttpClient.Builder()
                .addInterceptor(
                    Interceptor { chain ->
                        response(chain.request(), 200, "x".repeat(1024 * 1024 + 1))
                    },
                )
                .build(),
        )
        assertThrows(CustomProviderNetworkException::class.java) {
            oversized.get("https://body.example/start", emptyMap())
        }
    }

    private fun response(
        request: okhttp3.Request,
        code: Int,
        body: String,
        location: String? = null,
    ): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message(if (code in 300..399) "Redirect" else "OK")
        .body(body.toResponseBody())
        .apply { location?.let { header("Location", it) } }
        .build()
}
