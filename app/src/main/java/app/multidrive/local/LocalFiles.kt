package app.multidrive.local

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/** Plain file operations. None of them overwrites anything, and none follows a symbolic link. */
object LocalFiles {
    /** Folders first, then by name. Null when the folder can't be read. */
    fun list(folder: File, showHidden: Boolean = false): List<File>? = folder.listFiles()
        ?.filter { showHidden || !it.name.startsWith(".") }
        ?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })

    /** [name] if it's free in [folder], otherwise "name (1).ext" and so on. */
    fun freeName(folder: File, name: String, isFolder: Boolean): File {
        var candidate = File(folder, name)
        val dot = if (isFolder) -1 else name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val extension = if (dot > 0) name.substring(dot) else ""
        var number = 1
        while (exists(candidate)) candidate = File(folder, "$base (${number++})$extension")
        return candidate
    }

    fun newFolder(parent: File, name: String): File {
        val folder = child(parent, name)
        if (!folder.mkdir()) throw IOException("Couldn't create $name")
        return folder
    }

    fun rename(file: File, name: String): File {
        val target = child(file.parentFile!!, name)
        if (!file.renameTo(target)) throw IOException("Couldn't rename ${file.name}")
        return target
    }

    fun copy(source: File, into: File): File {
        checkNotInside(source, into)
        val target = freeName(into, source.name, isDirectory(source))
        var done = false
        try {
            copyTree(source.toPath(), target.toPath())
            done = true
        } finally {
            // Half a copy looks like a whole one, so don't leave it behind.
            if (!done) runCatching { delete(target) }
        }
        return target
    }

    fun move(source: File, into: File): File {
        if (source.parentFile?.canonicalFile == into.canonicalFile) return source
        checkNotInside(source, into)
        val target = freeName(into, source.name, isDirectory(source))
        if (source.renameTo(target)) return target
        // Another volume, such as an SD card: copy everything, and only then remove the original.
        return copy(source, into).also { delete(source) }
    }

    fun delete(file: File) {
        if (!exists(file)) return
        Files.walkFileTree(
            file.toPath(),
            object : SimpleFileVisitor<Path>() {
                override fun visitFile(path: Path, attributes: BasicFileAttributes) =
                    FileVisitResult.CONTINUE.also { Files.delete(path) }

                override fun postVisitDirectory(dir: Path, error: IOException?): FileVisitResult {
                    if (error != null) throw error
                    Files.delete(dir)
                    return FileVisitResult.CONTINUE
                }
            },
        )
    }

    private fun copyTree(source: Path, target: Path) {
        Files.walkFileTree(
            source,
            object : SimpleFileVisitor<Path>() {
                private fun mirror(path: Path) = target.resolve(source.relativize(path).toString())

                override fun preVisitDirectory(dir: Path, attributes: BasicFileAttributes): FileVisitResult {
                    Files.createDirectory(mirror(dir))
                    return FileVisitResult.CONTINUE
                }

                override fun visitFile(path: Path, attributes: BasicFileAttributes): FileVisitResult {
                    if (!attributes.isSymbolicLink) Files.copy(path, mirror(path))
                    return FileVisitResult.CONTINUE
                }
            },
        )
    }

    private fun exists(file: File) = Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)

    private fun isDirectory(file: File) = Files.isDirectory(file.toPath(), LinkOption.NOFOLLOW_LINKS)

    private fun checkNotInside(source: File, into: File) {
        val from = source.canonicalFile.toPath()
        if (into.canonicalFile.toPath().startsWith(from)) {
            throw IOException("Can't put ${source.name} inside itself")
        }
    }

    private fun child(parent: File, name: String): File {
        if (name.isBlank() || name == "." || name == ".." || '/' in name || '\\' in name) {
            throw IOException("That name isn't allowed")
        }
        return File(parent, name).also { if (exists(it)) throw IOException("$name already exists") }
    }
}
