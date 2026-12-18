package com.helone.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ContactResolverTest {

    private class FakeContactProvider(private val contacts: List<ContactEntry>) : ContactProvider {
        override fun getContacts(): List<ContactEntry> = contacts
    }

    private val sampleContacts = listOf(
        ContactEntry("Gunjan Patel", "+919876543210"),
        ContactEntry("Vrinda Sharma", "+919876543211"),
        ContactEntry("Hargun Kaur", "+919876543212"),
        ContactEntry("Beeras Singh", "+919876543213"),
        ContactEntry("Jasmin Gill", "+919876543214"),
        ContactEntry("Priya Verma", "+919876543215"),
        ContactEntry("Aarav Mehta", "+919876543216"),
        ContactEntry("Siddharth Nair", "+919876543217"),
        ContactEntry("Vikram Rao", "+919876543218"),
        ContactEntry("Neha Joshi", "+919876543219")
    )

    private val resolver = ContactResolver(FakeContactProvider(sampleContacts))

    @Test
    fun indianPhoneticNormalize_appliesCoreSubstitutionsAndCollapsing() {
        assertEquals("barat", ContactResolver.indianPhoneticNormalize("Bharat"))
        assertEquals("fone", ContactResolver.indianPhoneticNormalize("Phone"))
        assertEquals("sidart", ContactResolver.indianPhoneticNormalize("Siddharth"))
        assertEquals("kusi", ContactResolver.indianPhoneticNormalize("Khushi"))
        assertEquals("gos", ContactResolver.indianPhoneticNormalize("Ghosh"))
        assertEquals("jansi", ContactResolver.indianPhoneticNormalize("Jhansi"))
        assertEquals("candra", ContactResolver.indianPhoneticNormalize("Chandra"))
        assertEquals("vikram", ContactResolver.indianPhoneticNormalize("Wikram"))
        assertEquals("bira", ContactResolver.indianPhoneticNormalize("Beeraa"))
        assertEquals("puju", ContactResolver.indianPhoneticNormalize("Puuja".replace('a', 'u')))
        assertEquals("puja", ContactResolver.indianPhoneticNormalize("Pooja"))
        assertEquals("suri", ContactResolver.indianPhoneticNormalize("Soorii"))
        assertEquals("neha", ContactResolver.indianPhoneticNormalize("Naeha"))
        assertEquals("pre", ContactResolver.indianPhoneticNormalize("Prai"))
        assertEquals("jesi", ContactResolver.indianPhoneticNormalize("Jaysy"))
        assertEquals("jasmin", ContactResolver.indianPhoneticNormalize("Zasminn"))
    }

    @Test
    fun stripTrailingVowels_preservesShortKeysAndTrimsLongOnes() {
        assertEquals("om", ContactResolver.stripTrailingVowels("om"))
        assertEquals("neh", ContactResolver.stripTrailingVowels("neha"))
        assertEquals("pri", ContactResolver.stripTrailingVowels("priyaa".dropLast(2).let { "pria" }))
        assertEquals("vrind", ContactResolver.stripTrailingVowels("vrinda"))
    }

    @Test
    fun resolve_matchesExactAndCaseInsensitiveNames() {
        val match = resolver.resolve("gunjan patel")
        assertNotNull(match)
        assertEquals("Gunjan Patel", match!!.contact.displayName)
        assertEquals(1.0, match.confidence, 0.0001)
    }

    @Test
    fun resolve_matchesNoisyAsrTranscriptionsForIndianNames() {
        val cases = listOf(
            "Gunjun" to "Gunjan Patel",
            "Gunjana" to "Gunjan Patel",
            "Gunjaan" to "Gunjan Patel",
            "Brinda" to "Vrinda Sharma",
            "Wrinda" to "Vrinda Sharma",
            "Vrindaa" to "Vrinda Sharma",
            "Vrind" to "Vrinda Sharma",
            "Hargoon" to "Hargun Kaur",
            "Hargunn" to "Hargun Kaur",
            "Veeras" to "Beeras Singh",
            "Biras" to "Beeras Singh",
            "Zasmin" to "Jasmin Gill",
            "Jasmine" to "Jasmin Gill",
            "Jasmeen" to "Jasmin Gill",
            "Priyaa" to "Priya Verma",
            "Preeya" to "Priya Verma",
            "Priy" to "Priya Verma",
            "Arav" to "Aarav Mehta",
            "Aaraw" to "Aarav Mehta",
            "Siddhart" to "Siddharth Nair",
            "Sidharth" to "Siddharth Nair",
            "Bikram" to "Vikram Rao",
            "Wikram" to "Vikram Rao",
            "Nehaa" to "Neha Joshi"
        )

        for ((query, expectedName) in cases) {
            val match = resolver.resolve(query)
            assertNotNull("Expected '$query' to match '$expectedName'", match)
            assertEquals("Query '$query' matched wrong contact", expectedName, match!!.contact.displayName)
        }
    }

    @Test
    fun resolve_matchesMultiTokenNoisyFullNames() {
        val match = resolver.resolve("Sidharth Nayer")
        assertNotNull(match)
        assertEquals("Siddharth Nair", match!!.contact.displayName)

        val priyaMatch = resolver.resolve("Priyaa Werm")
        assertNotNull(priyaMatch)
        assertEquals("Priya Verma", priyaMatch!!.contact.displayName)
    }

    @Test
    fun resolve_prefersStarredOrFrequentlyContactedOnTie() {
        val contacts = listOf(
            ContactEntry("Priya One", "+911111111111", starred = false, timesContacted = 1),
            ContactEntry("Priya Two", "+912222222222", starred = true, timesContacted = 0)
        )
        val tieResolver = ContactResolver(FakeContactProvider(contacts))
        val match = tieResolver.resolve("Priya")
        assertNotNull(match)
        assertEquals("Priya Two", match!!.contact.displayName)
    }

    @Test
    fun resolve_returnsNullForUnrelatedGibberishAndBlankInput() {
        assertNull(resolver.resolve("xyzqwert"))
        assertNull(resolver.resolve("blorptastic"))
        assertNull(resolver.resolve("123456"))
        assertNull(resolver.resolve("   "))
        assertNull(resolver.resolve("!!!"))
        assertNull(resolver.resolve(""))
    }
}
