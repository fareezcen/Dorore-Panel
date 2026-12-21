package id.dorore.panel
import org.junit.Test
import org.junit.Assert.*
import java.nio.file.Paths
class PathTest {
    private val root=Paths.get("/tmp/rootfs")
    @Test fun normalPath() { assertEquals(root.resolve("usr/bin/sh"),Instances.safePath(root,"./usr/bin/sh")) }
    @Test(expected=IllegalArgumentException::class) fun traversal() { Instances.safePath(root,"../outside") }
    @Test(expected=IllegalArgumentException::class) fun absolute() { Instances.safePath(root,"/outside") }
    @Test(expected=IllegalArgumentException::class) fun nestedTraversal() { Instances.safePath(root,"usr/../../outside") }
}
