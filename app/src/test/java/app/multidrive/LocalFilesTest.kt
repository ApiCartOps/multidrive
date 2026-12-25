package app.multidrive

import app.multidrive.local.LocalFiles
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalFilesTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun file(path: String, text: String = path) =
        File(temp.root, path).apply { parentFile!!.mkdirs(); writeText(text) }

    @Test
    fun `folders come first and hidden files are left out`() {
        file("b.txt")
        file("A.txt")
        file(".hidden")
        temp.newFolder("zed")
        assertEquals(listOf("zed", "A.txt", "b.txt"), LocalFiles.list(temp.root)!!.map { it.name })
    }

    @Test
    fun `copying never overwrites`() {
        val source = file("a.txt", "new")
        file("to/a.txt", "old")
        val copy = LocalFiles.copy(source, File(temp.root, "to"))
        assertEquals("a (1).txt", copy.name)
        assertEquals("old", File(temp.root, "to/a.txt").readText())
        assertEquals("new", copy.readText())
    }

    @Test
    fun `folders are copied and moved with their contents`() {
        file("dir/sub/x", "x")
        val dir = File(temp.root, "dir")
        val into = temp.newFolder("into")
        assertEquals("x", File(LocalFiles.copy(dir, into), "sub/x").readText())
        val moved = LocalFiles.move(dir, into)
        assertEquals("dir (1)", moved.name)
        assertFalse(dir.exists())
        assertTrue(File(moved, "sub/x").exists())
    }

    @Test
    fun `a folder can't go inside itself`() {
        file("dir/x")
        val dir = File(temp.root, "dir")
        val inner = File(dir, "inner").apply { mkdir() }
        assertThrows(IOException::class.java) { LocalFiles.copy(dir, inner) }
        assertThrows(IOException::class.java) { LocalFiles.move(dir, dir) }
        assertTrue(File(dir, "x").exists())
    }

    @Test
    fun `names can't escape the folder or replace something`() {
        val source = file("a.txt")
        file("b.txt")
        assertThrows(IOException::class.java) { LocalFiles.rename(source, "b.txt") }
        assertThrows(IOException::class.java) { LocalFiles.rename(source, "../c.txt") }
        assertThrows(IOException::class.java) { LocalFiles.newFolder(temp.root, "..") }
        assertEquals("c.txt", LocalFiles.rename(source, "c.txt").name)
    }

    @Test
    fun `deleting removes a whole folder`() {
        file("dir/sub/x")
        LocalFiles.delete(File(temp.root, "dir"))
        assertFalse(File(temp.root, "dir").exists())
    }
}
