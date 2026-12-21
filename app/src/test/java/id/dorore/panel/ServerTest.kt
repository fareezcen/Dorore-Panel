package id.dorore.panel
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64
import java.nio.ByteBuffer
class ServerTest {
    private fun key():String {
        val type="ssh-ed25519".toByteArray()
        val wire=ByteBuffer.allocate(4+type.size+4+32).putInt(type.size).put(type).putInt(32).put(ByteArray(32){it.toByte()}).array()
        return "ssh-ed25519 "+Base64.getEncoder().encodeToString(wire)
    }
    @Test fun sshKey(){
        val pub=key()
        assertEquals(pub,ServerPolicy.publicKey("$pub example"))
        assertNull(ServerPolicy.publicKey("-----BEGIN OPENSSH PRIVATE KEY-----"))
        assertNull(ServerPolicy.publicKey("ssh-ed25519 garbage"))
        assertNull(ServerPolicy.publicKey(pub.replace("ssh-ed25519","ssh-rsa")))
    }
    @Test fun sshSecureDefaults(){
        val cmd=ServerPolicy.sshCommand(key(),2222,false)
        assertTrue(cmd.contains("dropbear -F -E -s -g -j -k -p 127.0.0.1:2222"))
        assertTrue(cmd.contains("authorized_keys"))
        assertFalse(cmd.contains("0.0.0.0:2222"))
        assertTrue(ServerPolicy.sshCommand(key(),2222,true).contains("0.0.0.0:2222"))
    }
    @Test fun ports(){
        assertFalse(ServerPolicy.validPort(22));assertTrue(ServerPolicy.validPort(2222));assertFalse(ServerPolicy.validPort(65536))
    }
    @Test fun catalog(){
        listOf("arm64-v8a","armeabi-v7a","x86","x86_64").forEach{abi->
            val images=DistroCatalog.images(abi)
            assertTrue(images.size>=3)
            assertTrue(images.all{it.url.startsWith("https://")&&(it.sha256==null||it.sha256.matches(Regex("[0-9a-f]{64}")))})
        }
        assertFalse(DistroCatalog.images("x86").any{it.name.startsWith("Ubuntu")})
    }
}
