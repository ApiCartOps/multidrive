package app.multidrive

import app.multidrive.drive.DriveApi
import app.multidrive.drive.DriveException
import app.multidrive.drive.DriveFile
import app.multidrive.drive.FileKind
import app.multidrive.drive.Totals
import app.multidrive.drive.fileKind
import app.multidrive.drive.NewType
import app.multidrive.drive.TokenProvider
import app.multidrive.drive.copyBetweenAccounts
import app.multidrive.drive.downloadName
import app.multidrive.drive.escapeQuery
import app.multidrive.drive.formatBytes
import app.multidrive.drive.isTransferable
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakeTokens : TokenProvider {
    val invalidated = mutableListOf<String>()
    override suspend fun token(account: String) = "$account-${invalidated.size}"
    override suspend fun invalidate(account: String, token: String) {
        invalidated += token
    }
}

class DriveApiTest {
    private val server = MockWebServer()
    private val tokens = FakeTokens()
    private lateinit var api: DriveApi

    @Before
    fun start() {
        server.start()
        api = DriveApi(tokens, server.url("/"))
    }

    @After
    fun stop() = server.close()

    private fun reply(body: String = "", code: Int = 200, location: String? = null) {
        val response = MockResponse.Builder().code(code).body(body)
        if (location != null) response.addHeader("Location", location)
        server.enqueue(response.build())
    }

    private fun file(name: String, mimeType: String) = DriveFile("f1", name, mimeType, 3, "", null)

    @Test
    fun listsFolderAndParsesFiles() = runTest {
        reply("""{"nextPageToken":"p2","files":[{"id":"1","name":"a.txt","mimeType":"text/plain","size":"12"}]}""")

        val page = api.listFolder("me", "root")

        assertEquals("p2", page.nextPageToken)
        assertEquals(12L, page.files.single().size)
        assertNull(page.files.single().webViewLink)
        val request = server.takeRequest()
        assertEquals("Bearer me-0", request.headers["Authorization"])
        assertEquals("'root' in parents and trashed = false", request.url.queryParameter("q"))
    }

    @Test
    fun unlimitedQuotaHasNoLimit() = runTest {
        reply("""{"storageQuota":{"usage":"2048"}}""")

        val quota = api.quota("me")

        assertEquals(2048L, quota.used)
        assertNull(quota.limit)
    }

    @Test
    fun refreshesRejectedTokenOnce() = runTest {
        reply(code = 401)
        reply("""{"files":[]}""")

        api.search("me", "x")

        assertEquals(listOf("me-0"), tokens.invalidated)
        server.takeRequest()
        assertEquals("Bearer me-1", server.takeRequest().headers["Authorization"])
    }

    @Test
    fun surfacesDriveErrorMessage() = runTest {
        reply("""{"error":{"message":"Rate limit exceeded"}}""", code = 403)

        val error = runCatching { api.quota("me") }.exceptionOrNull() as DriveException

        assertEquals(403, error.code)
        assertEquals("Rate limit exceeded", error.message)
    }

    @Test
    fun copiesGoogleDocBetweenAccounts() = runTest {
        val cache = Files.createTempDirectory("cache").toFile()
        reply("docx-bytes")
        reply(location = server.url("/session").toString())
        reply("{}")

        api.copyBetweenAccounts(file("Notes", "application/vnd.google-apps.document"), "a", "b", cache)

        val export = server.takeRequest()
        assertEquals("Bearer a-0", export.headers["Authorization"])
        assertTrue(export.url.encodedPath.endsWith("/files/f1/export"))

        val start = server.takeRequest()
        assertEquals("Bearer b-0", start.headers["Authorization"])
        val metadata = JSONObject(start.body!!.utf8())
        assertEquals("Notes", metadata.getString("name"))
        assertEquals("application/vnd.google-apps.document", metadata.getString("mimeType"))

        val content = server.takeRequest()
        assertEquals("PUT", content.method)
        assertEquals("docx-bytes", content.body!!.utf8())
        assertTrue("temp file left behind", cache.listFiles()!!.isEmpty())
    }

    @Test
    fun trashDoesNotDeletePermanently() = runTest {
        reply("{}")

        api.trash("me", "f1")

        val request = server.takeRequest()
        assertEquals("PATCH", request.method)
        assertTrue(JSONObject(request.body!!.utf8()).getBoolean("trashed"))
    }

    @Test
    fun createsEmptyFileOfChosenType() = runTest {
        reply("""{"id":"9","name":"Budget","webViewLink":"https://docs.google.com/x"}""")

        val created = api.create("me", NewType.Spreadsheet, "Budget", "root")

        assertEquals("https://docs.google.com/x", created.webViewLink)
        val body = JSONObject(server.takeRequest().body!!.utf8())
        assertEquals("Budget", body.getString("name"))
        assertEquals("application/vnd.google-apps.spreadsheet", body.getString("mimeType"))
        assertEquals("root", body.getJSONArray("parents").getString(0))
    }

    @Test
    fun recentFilesAreNewestFirstWithoutFolders() = runTest {
        reply("""{"files":[]}""")

        api.recent("me")

        val url = server.takeRequest().url
        assertEquals("modifiedTime desc", url.queryParameter("orderBy"))
        assertEquals(
            "mimeType != 'application/vnd.google-apps.folder' and trashed = false",
            url.queryParameter("q"),
        )
    }

    @Test
    fun totalsCountEveryPageByType() = runTest {
        reply("""{"nextPageToken":"p2","files":[{"mimeType":"application/pdf","quotaBytesUsed":"10"}]}""")
        reply("""{"files":[{"mimeType":"application/pdf","quotaBytesUsed":"5"},{"mimeType":"image/png"}]}""")

        val totals = api.totalsByKind("me")

        assertEquals(Totals(2, 15), totals[FileKind.Pdfs])
        assertEquals(Totals(1, 0), totals[FileKind.Images])
        server.takeRequest()
        assertEquals("p2", server.takeRequest().url.queryParameter("pageToken"))
    }

    @Test
    fun filesOfOneKindAreGatheredFromEveryPage() = runTest {
        reply("""{"nextPageToken":"p2","files":[{"id":"1","mimeType":"application/pdf"},{"id":"2","mimeType":"image/png"}]}""")
        reply("""{"files":[{"id":"3","mimeType":"application/pdf"}]}""")

        val page = api.filesOfKind("me", FileKind.Pdfs)

        assertEquals(listOf("1", "3"), page.files.map { it.id })
        server.takeRequest()
        assertEquals("p2", server.takeRequest().url.queryParameter("pageToken"))
    }

    @Test
    fun officeFilesAreNotAllDocuments() {
        val office = "application/vnd.openxmlformats-officedocument."
        assertEquals(FileKind.Spreadsheets, fileKind("${office}spreadsheetml.sheet"))
        assertEquals(FileKind.Presentations, fileKind("${office}presentationml.presentation"))
        assertEquals(FileKind.Documents, fileKind("${office}wordprocessingml.document"))
        assertEquals(FileKind.Documents, fileKind("application/vnd.google-apps.document"))
    }

    @Test
    fun fileHelpers() {
        assertEquals("""it\'s \\ here""", escapeQuery("""it's \ here"""))
        assertEquals("Plan.xlsx", file("Plan", "application/vnd.google-apps.spreadsheet").downloadName())
        assertEquals("a.pdf", file("a.pdf", "application/pdf").downloadName())
        assertFalse(file("Survey", "application/vnd.google-apps.form").isTransferable())
        assertFalse(file("Dir", "application/vnd.google-apps.folder").isTransferable())
        assertEquals("1.5 KB", formatBytes(1536))
    }

    @Test
    fun `download names gain a missing extension`() {
        fun name(name: String, type: String) = DriveFile("1", name, type, 1, "", null).downloadName()
        assertEquals("Guide.pdf", name("Guide", "application/pdf"))
        assertEquals("scan.PDF", name("scan.PDF", "application/pdf"))
        assertEquals("photo.jpeg", name("photo.jpeg", "image/jpeg"))
        assertEquals("v1.2 notes.pdf", name("v1.2 notes", "application/pdf"))
        assertEquals("blob", name("blob", "application/octet-stream"))
        assertEquals("Budget.xlsx", name("Budget", "application/vnd.google-apps.spreadsheet"))
    }

    @Test
    fun movingSwapsTheOldParentForTheNewOne() = runTest {
        reply("""{"parents":["real-root-id"]}""")
        reply("{}")

        api.move("me", "f1", "folder9")

        assertEquals("parents", server.takeRequest().url.queryParameter("fields"))
        val change = server.takeRequest()
        assertEquals("PATCH", change.method)
        assertEquals("folder9", change.url.queryParameter("addParents"))
        assertEquals("real-root-id", change.url.queryParameter("removeParents"))
    }
}
