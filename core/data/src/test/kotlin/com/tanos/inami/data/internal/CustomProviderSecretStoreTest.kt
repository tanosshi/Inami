package com.tanos.inami.data.internal

import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.CustomProviderCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CustomProviderSecretStoreTest {

    @Test
    fun `settings copy never contains custom header values`() {
        val secret = "Bearer very-secret-token"
        val providers = listOf(
            CustomMetadataProvider(
                id = "provider",
                name = "Provider",
                category = CustomProviderCategory.LYRICS,
                urlTemplate = "https://example.com",
                headers = mapOf("Authorization" to secret, "Accept" to "application/json"),
            ),
        )

        val stored = providers.withoutStoredHeaders()

        assertEquals(emptyMap<String, String>(), stored.single().headers)
        assertFalse(stored.toString().contains(secret))
    }
}
