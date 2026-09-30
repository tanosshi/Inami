package com.tanos.inami.remote.auth

import org.junit.Assert.*
import org.junit.Test

class RemoteHostKeyTest {
    private val key = RemoteHostKey.generate()

    @Test fun proofVerifiesOnlyForTheSignedChallengeDeviceAndKey() {
        val challenge = RemoteHostKey.newChallenge()
        val proof = key.prove(challenge, "phone", 2)
        assertTrue(RemoteHostKey.verify(proof, challenge, "phone"))
        assertFalse(RemoteHostKey.verify(proof, RemoteHostKey.newChallenge(), "phone"))
        assertFalse(RemoteHostKey.verify(proof, challenge, "other-phone"))
        // A valid signature cannot be moved to another key or device ID.
        assertFalse(RemoteHostKey.verify(proof.copy(identityKey = RemoteHostKey.generate().publicKey), challenge, "phone"))
        assertFalse(RemoteHostKey.verify(proof.copy(deviceId = "other-phone"), challenge, "other-phone"))
        assertFalse(RemoteHostKey.verify(proof.copy(signature = "not-a-signature"), challenge, "phone"))
        assertFalse(RemoteHostKey.verify(proof.copy(identityKey = "garbage"), challenge, "phone"))
    }

    @Test fun exportedKeyRestoresTheSameIdentity() {
        val (private, public) = requireNotNull(key.export())
        val restored = RemoteHostKey.restore(private, public)
        assertEquals(key.publicKey, restored.publicKey)
        val challenge = RemoteHostKey.newChallenge()
        assertTrue(RemoteHostKey.verify(restored.prove(challenge, "phone", 2), challenge, "phone"))
        assertEquals("RemoteHostKey", restored.toString())
    }

    @Test fun challengesAreFreshAndStrictlyShaped() {
        val first = RemoteHostKey.newChallenge()
        assertNotEquals(first, RemoteHostKey.newChallenge())
        assertTrue(RemoteHostKey.isChallenge(first))
        assertFalse(RemoteHostKey.isChallenge("short"))
        assertFalse(RemoteHostKey.isChallenge(first.dropLast(1) + "é"))
        assertFalse(RemoteHostKey.isChallenge(first.dropLast(1) + "/"))
    }
}
