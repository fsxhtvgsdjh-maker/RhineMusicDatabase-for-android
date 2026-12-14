package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.protocol.NeteaseCrypto

class NeteaseCryptoTest {
    private val sampleJson = """{"ids":"[1974443814]","level":"exhigh","encodeType":"flac"}"""

    @Test
    fun weapiMatchesNodeReference() {
        val result = NeteaseCrypto.weapi(sampleJson, fixedSecretKey = "AbCdEfGhIjKlMnOp")
        assertEquals(
            "h6We9j1gkjzHybSebVk9o4/57xnTjCpuy8sDhi8hZHroUTJreYqcsa8rpYST/Eedi82N/xQ91ET1xpJk6NWUuPNz2PAUUfxCntTj8Y9rtb7TQQSYDIOs+R8E5fVCjywP",
            result.params,
        )
        assertEquals(
            "aaed69aed9104b003aac024b0bd6db96a3c47226fe4b93ee57f8e4b49b7255a901e3cc4c675d1e358a8ceead84d1b0f079bfe02f10745216ed50961a5ebfd946c20f1698586a4d692ba4b932d1f0618f230d9b27ca10ee557ec9bab3d9cb8f14e2a97adbd67b237ec377f2375896f886bb86407acd611eb15aca2ea729902133",
            result.encSecKey,
        )
    }

    @Test
    fun eapiMatchesNodeReferenceAndRoundTrips() {
        val url = "/api/song/enhance/player/url/v1"
        val encrypted = NeteaseCrypto.eapi(url, sampleJson)
        assertEquals(
            "FA90B329E9614F79E79598F37DC2EDB487F00D1BC4C9B24CD57E6C318B9073569338432CD7D98D1A3626E997A2C53121F3BEA2702E66DB678E9550F8E475FF0C8D4EBDF181CDBCD4213E43962F96C98CDE7F7DC50670ED7C820E146A12F67B090E8E9F65B9FBA177C7E46C7641D675204B06EDD89FEFAE06B07C29F455D2340E6A1E409C370E7DF2954A38D7E2A592A615ECF420590EB4146F9FCCCFC4AC8CCB",
            encrypted,
        )
        val decrypted = NeteaseCrypto.eapiDecryptHex(encrypted)
        assertTrue(decrypted.startsWith("$url-36cd479b6b5-$sampleJson-36cd479b6b5-"))
    }

    @Test
    fun linuxapiMatchesNodeReference() {
        val encrypted = NeteaseCrypto.linuxapi(sampleJson)
        assertEquals(
            "BC3710750D3D4FFE0AE2D3FB45B1815231E6B3A592F53F2BB633A68D8B738BA4154F7E58F1523666F6E199591D263BBE2F8233FD97A0ECC791C140429A6D9F61",
            encrypted,
        )
    }
}
