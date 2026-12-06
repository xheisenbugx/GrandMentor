package io.github.xheisenbugx.grandmentor.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** The encrypted mentor key file, with a software AES key standing in for Android Keystore. */
class MentorKeyStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    // A dummy, clearly fake key: these tests never talk to any service.
    private val dummy = "sk-ant-test-0000-aaaa-bbbb-cccc-dddd"
    private val aes: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private fun store(key: SecretKey = aes) = MentorKeyStore(tmp.root.resolve("nobackup/mentor.key"), AesGcmCipher({ key }))

    @Test fun roundTripAndClear() {
        val s = store()
        assertNull(s.load())
        val saved = s.save("  $dummy \n", "  claude-sonnet-5-5 ")
        assertEquals(MentorConfig(dummy, "claude-sonnet-5-5"), saved)
        assertEquals(saved, store().load())
        // Blank model = backend default.
        s.save(dummy, "   ")
        assertEquals(MentorConfig(dummy, null), s.load())
        s.clear()
        assertNull(s.load())
        assertFalse(tmp.root.resolve("nobackup/mentor.key").exists())
    }

    @Test fun fileNeverHoldsTheKeyInClear() {
        store().save(dummy, null)
        val bytes = tmp.root.resolve("nobackup/mentor.key").readBytes()
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("sk-ant"))
        // A fresh IV every time: the same secret never encrypts to the same bytes.
        store().save(dummy, null)
        assertFalse(bytes.contentEquals(tmp.root.resolve("nobackup/mentor.key").readBytes()))
    }

    @Test fun tamperedOrForeignFilesAreIgnored() {
        store().save(dummy, null)
        val f = tmp.root.resolve("nobackup/mentor.key")
        val good = f.readBytes()
        for (i in listOf(0, 1, 5, good.size / 2, good.size - 1)) {
            val bad = good.copyOf().also { it[i] = (it[i].toInt() xor 0x01).toByte() }
            f.writeBytes(bad)
            assertNull("byte $i flipped", store().load())
        }
        f.writeBytes(good.copyOf(good.size - 3))
        assertNull("truncated", store().load())
        f.writeBytes(good)
        val other = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        assertNull("another device key", store(other).load())
        assertEquals(dummy, store().load()?.key)
    }

    @Test fun rejectsMalformedKeys() {
        val s = store()
        for (bad in listOf("", "short", "sk-ant with space", "sk-ant-ä-0000000", "x".repeat(600))) {
            assertFalse(bad, MentorKeyStore.isValidKey(bad))
            assertThrows(IllegalArgumentException::class.java) { s.save(bad, null) }
        }
        assertNull(s.load())
        assertTrue(MentorKeyStore.isValidKey(dummy))
    }

    @Test fun maskingShowsOnlyAPrefixAndTheLastFour() {
        assertEquals("sk-ant-…dddd", MentorKeyStore.masked(dummy))
        assertEquals("••••••••", MentorKeyStore.masked("abcdefghij"))
        assertEquals("sk-a…7890", MentorKeyStore.masked("sk-ant-x7890"))
        assertFalse(MentorConfig(dummy, null).toString().contains("aaaa"))
    }

    @Test fun modelIsNormalized() {
        assertNull(MentorKeyStore.normalizeModel(null))
        assertNull(MentorKeyStore.normalizeModel("  "))
        assertNull(MentorKeyStore.normalizeModel("bad model"))
        assertNull(MentorKeyStore.normalizeModel("m".repeat(101)))
        assertEquals("claude-haiku-5-5", MentorKeyStore.normalizeModel(" claude-haiku-5-5 "))
    }
}
