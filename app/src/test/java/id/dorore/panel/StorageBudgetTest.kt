package id.dorore.panel
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
class StorageBudgetTest {
    @Test fun units(){
        assertEquals(128,StorageBudget.parse("128 MB"))
        assertEquals(512,StorageBudget.parse("0.5 GB"))
        assertEquals(1536,StorageBudget.parse("1,5 GB"))
        assertEquals(1024,StorageBudget.parse("1 GiB"))
        assertEquals(512,StorageBudget.parse("512"))
    }
    @Test fun invalid(){
        listOf("","abc","0","-1 GB","1 TB","257 GB","4 MB","999999999999999 GB").forEach { assertNull(it,StorageBudget.parse(it)) }
    }
    @Test fun lowFreeSpacePreset(){
        assertEquals(128,StorageBudget.suggest(160))
        assertEquals(64,StorageBudget.suggest(10))
        assertEquals(512,StorageBudget.suggest(4096))
    }
    @Test fun guestAbsoluteLink(){
        val root=Files.createTempDirectory("guest")
        val bin=Files.createDirectories(root.resolve("usr/bin"))
        val shell=Files.createFile(bin.resolve("sh"))
        Files.createSymbolicLink(root.resolve("bin"),java.nio.file.Paths.get("/usr/bin"))
        assertEquals(shell,Instances.resolveGuest(root,root.resolve("bin/sh")))
    }
    @Test(expected=IllegalArgumentException::class) fun escapingGuestLink(){
        val root=Files.createTempDirectory("guest")
        Files.createSymbolicLink(root.resolve("escape"),java.nio.file.Paths.get("../../outside"))
        Instances.resolveGuest(root,root.resolve("escape/file"))
    }
}
