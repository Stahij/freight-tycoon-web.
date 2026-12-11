package com.example.serverhost.files

import com.serverhost.core.logging.ServerLogBus
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipInputStream

data class WebRootEntry(
    val name: String,
    val relativePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedAt: Long
)

data class ZipImportResult(
    val importedFiles: Int,
    val importedDirectories: Int,
    val totalBytes: Long
)

/**
 * Manages files served from the app's public Web Root.
 * All paths are canonicalized beneath the root. ZIP imports have entry and
 * expanded-size limits, and never overwrite existing files.
 */
class WebRootFileManager(
    rootDirectory: File,
    private val logs: ServerLogBus,
    private val maxZipEntries: Int = 2_000,
    private val maxExpandedBytes: Long = 256L * 1024L * 1024L
) {
    val root: File = rootDirectory.canonicalFile

    init {
        if (!root.exists() && !root.mkdirs()) {
            throw IOException("Cannot create Web Root: ${root.absolutePath}")
        }
        if (!root.isDirectory) throw IOException("Web Root is not a directory")
    }

    @Synchronized
    fun list(relativePath: String = ""): List<WebRootEntry> {
        val directory = resolve(relativePath)
        if (!directory.exists()) return emptyList()
        if (!directory.isDirectory) throw IOException("Path is not a directory")

        return directory.listFiles().orEmpty()
            .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
            .map(::entry)
    }

    @Synchronized
    fun createDirectory(relativePath: String): WebRootEntry {
        require(relativePath.isNotBlank()) { "Directory path is required" }
        val directory = resolve(relativePath)
        if (directory.exists()) throw IOException("Path already exists")
        if (!directory.mkdirs()) throw IOException("Cannot create directory")
        logs.info("files", "Created directory: ${safeLogPath(relativePath)}")
        return entry(directory)
    }

    @Synchronized
    fun delete(relativePath: String, recursive: Boolean = false) {
        require(relativePath.isNotBlank()) { "Cannot delete the Web Root itself" }
        val target = resolve(relativePath)
        if (!target.exists()) throw IOException("Path does not exist")
        if (target.isDirectory && target.listFiles().orEmpty().isNotEmpty() && !recursive) {
            throw IOException("Directory is not empty")
        }
        if (!target.deleteRecursively()) throw IOException("Cannot delete path")
        logs.info("files", "Deleted path: ${safeLogPath(relativePath)}")
    }

    @Synchronized
    fun rename(relativePath: String, newName: String): WebRootEntry {
        require(newName.isNotBlank() && newName != "." && newName != "..") {
            "Invalid new name"
        }
        require('/' !in newName && '\\' !in newName) {
            "New name must not contain path separators"
        }

        val source = resolve(relativePath)
        if (!source.exists()) throw IOException("Source does not exist")
        if (source == root) throw IOException("Cannot rename Web Root")
        val parentRelative = root.toPath().relativize(source.parentFile.toPath())
        val destination = resolve(parentRelative.resolve(newName).toString())
        if (destination.exists()) throw IOException("Destination already exists")
        if (!source.renameTo(destination)) throw IOException("Rename failed")
        logs.info("files", "Renamed path: ${safeLogPath(relativePath)}")
        return entry(destination)
    }

    /** Copies one user-selected file into Web Root without overwriting an existing path. */
    @Synchronized
    fun importFile(sourceFile: File, destinationPath: String = ""): WebRootEntry {
        if (!sourceFile.isFile || !sourceFile.canRead()) {
            throw IOException("Source file is not readable")
        }
        val safeName = sourceFile.name
        if (safeName.isBlank() || safeName == "." || safeName == ".." ||
            '/' in safeName || '\\' in safeName
        ) {
            throw IOException("Invalid source file name")
        }
        val destination = resolve(destinationPath)
        if (!destination.isDirectory) throw IOException("Destination directory does not exist")
        val output = resolve(
            root.toPath().relativize(destination.toPath()).resolve(safeName).toString()
        )
        if (output.exists()) throw IOException("A file with this name already exists")
        val temporary = File(destination, ".$safeName.serverhost-tmp")
        if (temporary.exists()) throw IOException("Temporary import file already exists")
        try {
            sourceFile.copyTo(temporary, overwrite = false)
            if (!temporary.renameTo(output)) throw IOException("Cannot finalize imported file")
        } catch (exception: Exception) {
            temporary.delete()
            throw exception
        }
        logs.info("files", "Imported file: ${safeLogPath(root.toPath().relativize(output.toPath()).toString())}")
        return entry(output)
    }

    /** Imports an archive into a destination directory without overwriting existing paths. */
    @Synchronized
    fun importZip(zipFile: File, destinationPath: String = ""): ZipImportResult {
        if (!zipFile.isFile || !zipFile.canRead()) throw IOException("ZIP file is not readable")
        val destination = resolve(destinationPath)
        if (!destination.exists() && !destination.mkdirs()) {
            throw IOException("Cannot create import destination")
        }
        if (!destination.isDirectory) throw IOException("Import destination is not a directory")

        var entries = 0
        var files = 0
        var directories = 0
        var expandedBytes = 0L
        val created = mutableListOf<File>()

        try {
            ZipInputStream(FileInputStream(zipFile)).use { input ->
                while (true) {
                    val zipEntry = input.nextEntry ?: break
                    entries++
                    if (entries > maxZipEntries) throw IOException("ZIP contains too many entries")

                    val entryName = zipEntry.name.replace('\\', '/')
                    val segments = entryName.split('/').toMutableList()
                    if (segments.lastOrNull() == "") segments.removeAt(segments.lastIndex)
                    if (entryName.startsWith("/") || segments.isEmpty() ||
                        segments.any { it.isBlank() || it == "." || it == ".." }
                    ) {
                        throw IOException("ZIP contains an unsafe path")
                    }

                    val output = resolve(
                        root.toPath().relativize(destination.toPath())
                            .resolve(segments.joinToString("/")).toString()
                    )
                    if (!output.toPath().startsWith(destination.toPath())) {
                        throw IOException("ZIP entry escapes import destination")
                    }
                    if (output.exists()) throw IOException("ZIP would overwrite an existing path")

                    if (zipEntry.isDirectory) {
                        if (!output.mkdirs() && !output.isDirectory) {
                            throw IOException("Cannot create ZIP directory")
                        }
                        created += output
                        directories++
                    } else {
                        val parent = output.parentFile
                        if (!parent.exists() && !parent.mkdirs()) {
                            throw IOException("Cannot create ZIP parent directory")
                        }
                        FileOutputStream(output).use { fileOutput ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                expandedBytes += read
                                if (expandedBytes > maxExpandedBytes) {
                                    throw IOException("ZIP expanded size exceeds the allowed limit")
                                }
                                fileOutput.write(buffer, 0, read)
                            }
                        }
                        created += output
                        files++
                    }
                    input.closeEntry()
                }
            }
        } catch (exception: Exception) {
            created.asReversed().forEach { runCatching { it.deleteRecursively() } }
            logs.error("files", "ZIP import failed: ${exception.message ?: "unknown error"}")
            throw exception
        }

        logs.info("files", "ZIP imported: $files files, $directories directories, $expandedBytes bytes")
        return ZipImportResult(files, directories, expandedBytes)
    }

    private fun resolve(relativePath: String): File {
        val normalized = relativePath.replace('\\', '/').trim()
        if (normalized.startsWith("/") || normalized.split('/').any { it == ".." }) {
            throw IOException("Path is outside Web Root")
        }
        val candidate = File(root, normalized).canonicalFile
        if (candidate != root && !candidate.toPath().startsWith(root.toPath())) {
            throw IOException("Path is outside Web Root")
        }
        return candidate
    }

    private fun entry(file: File) = WebRootEntry(
        name = file.name,
        relativePath = root.toPath().relativize(file.canonicalFile.toPath())
            .toString().replace(File.separatorChar, '/'),
        isDirectory = file.isDirectory,
        sizeBytes = if (file.isFile) file.length() else 0L,
        modifiedAt = file.lastModified()
    )

    private fun safeLogPath(path: String) = path.take(180).replace('\n', ' ')
}
