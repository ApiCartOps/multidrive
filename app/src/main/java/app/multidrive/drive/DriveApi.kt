package app.multidrive.drive

import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

/** Supplies OAuth access tokens. Each account has its own. */
interface TokenProvider {
    suspend fun token(account: String): String

    /** Drops a token the server rejected, so the next [token] call fetches a fresh one. */
    suspend fun invalidate(account: String, token: String)
}

class DriveException(val code: Int, message: String) : IOException(message)

private const val FILE_FIELDS = "id,name,mimeType,size,modifiedTime,webViewLink"
private const val OWNED_FILES = "mimeType != '$FOLDER_MIME' and trashed = false and 'me' in owners"
private val JSON = "application/json; charset=utf-8".toMediaType()

class DriveApi(
    private val tokens: TokenProvider,
    private val baseUrl: HttpUrl = "https://www.googleapis.com/".toHttpUrl(),
    private val client: OkHttpClient = OkHttpClient.Builder()
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build(),
) {
    suspend fun quota(account: String): Quota {
        val json = json(account) { url(endpoint("drive/v3/about").addQueryParameter("fields", "storageQuota").build()) }
        val quota = json.getJSONObject("storageQuota")
        return Quota(
            used = quota.optString("usage").toLongOrNull() ?: 0,
            limit = quota.optString("limit").toLongOrNull(),
        )
    }

    suspend fun listFolder(account: String, folderId: String, pageToken: String? = null): Page =
        list(account, "'${escapeQuery(folderId)}' in parents and trashed = false", "folder,name_natural", pageToken)

    suspend fun search(account: String, text: String, pageToken: String? = null): Page =
        // Drive rejects orderBy together with a fullText query, so match on name only.
        list(account, "name contains '${escapeQuery(text)}' and trashed = false", "modifiedTime desc", pageToken)

    /** The account's most recently modified files, newest first. Folders are left out. */
    suspend fun recent(account: String): Page =
        list(account, "mimeType != '$FOLDER_MIME' and trashed = false", "modifiedTime desc", null)

    /**
     * Every file of one type that the account owns: the same files [totalsByKind] counts. Drive
     * can't query for these groups, so this reads all pages and sorts them out here.
     */
    suspend fun filesOfKind(account: String, kind: FileKind): Page {
        val found = mutableListOf<DriveFile>()
        var pageToken: String? = null
        do {
            val url = endpoint("drive/v3/files")
                .addQueryParameter("q", OWNED_FILES)
                .addQueryParameter("pageSize", "1000")
                .addQueryParameter("fields", "nextPageToken,files($FILE_FIELDS)")
            if (pageToken != null) url.addQueryParameter("pageToken", pageToken)
            val json = json(account) { url(url.build()) }
            val files = json.optJSONArray("files") ?: JSONArray()
            for (i in 0 until files.length()) {
                val file = parseFile(files.getJSONObject(i))
                if (fileKind(file.mimeType) == kind) found += file
            }
            pageToken = json.optString("nextPageToken").ifEmpty { null }
        } while (pageToken != null)
        return Page(found, null)
    }

    /** Counts every file the account owns, by type. Reads all pages, so it is slow for big Drives. */
    suspend fun totalsByKind(account: String): Map<FileKind, Totals> {
        val totals = mutableMapOf<FileKind, Totals>()
        var pageToken: String? = null
        do {
            val url = endpoint("drive/v3/files")
                .addQueryParameter("q", OWNED_FILES)
                .addQueryParameter("pageSize", "1000")
                .addQueryParameter("fields", "nextPageToken,files(mimeType,quotaBytesUsed)")
            if (pageToken != null) url.addQueryParameter("pageToken", pageToken)
            val json = json(account) { url(url.build()) }
            val files = json.optJSONArray("files") ?: JSONArray()
            for (i in 0 until files.length()) {
                val file = files.getJSONObject(i)
                val kind = fileKind(file.optString("mimeType"))
                val one = Totals(1, file.optString("quotaBytesUsed").toLongOrNull() ?: 0)
                totals[kind] = totals[kind]?.plus(one) ?: one
            }
            pageToken = json.optString("nextPageToken").ifEmpty { null }
        } while (pageToken != null)
        return totals
    }

    private suspend fun list(account: String, query: String, orderBy: String, pageToken: String?): Page {
        val url = endpoint("drive/v3/files")
            .addQueryParameter("q", query)
            .addQueryParameter("orderBy", orderBy)
            .addQueryParameter("pageSize", "100")
            .addQueryParameter("fields", "nextPageToken,files($FILE_FIELDS)")
        if (pageToken != null) url.addQueryParameter("pageToken", pageToken)
        val json = json(account) { url(url.build()) }
        val files = json.optJSONArray("files") ?: JSONArray()
        return Page(
            files = List(files.length()) { parseFile(files.getJSONObject(it)) },
            nextPageToken = json.optString("nextPageToken").ifEmpty { null },
        )
    }

    suspend fun create(account: String, type: NewType, name: String, parentId: String): DriveFile {
        val body = JSONObject()
            .put("name", name)
            .put("mimeType", type.mimeType)
            .put("parents", JSONArray().put(parentId))
        val url = endpoint("drive/v3/files").addQueryParameter("fields", FILE_FIELDS).build()
        return parseFile(json(account) { url(url).post(body.toString().toRequestBody(JSON)) })
    }

    suspend fun rename(account: String, fileId: String, name: String) =
        update(account, fileId, JSONObject().put("name", name))

    /** Takes a file or folder out of the folder it is in and puts it in [folderId]. */
    suspend fun move(account: String, fileId: String, folderId: String) {
        // Asked for rather than assumed: "root" and the like are aliases, and removing needs real ids.
        val at = endpoint("drive/v3/files").addPathSegment(fileId).addQueryParameter("fields", "parents").build()
        val parents = json(account) { url(at) }.optJSONArray("parents") ?: JSONArray()
        val old = List(parents.length()) { parents.getString(it) }
        val url = endpoint("drive/v3/files").addPathSegment(fileId).addQueryParameter("addParents", folderId)
        if (old.isNotEmpty()) url.addQueryParameter("removeParents", old.joinToString(","))
        json(account) { url(url.build()).patch("{}".toRequestBody(JSON)) }
    }

    /** Moves to the trash, where Drive keeps it for 30 days. Nothing is deleted permanently. */
    suspend fun trash(account: String, fileId: String) =
        update(account, fileId, JSONObject().put("trashed", true))

    private suspend fun update(account: String, fileId: String, changes: JSONObject) {
        val url = endpoint("drive/v3/files").addPathSegment(fileId).build()
        json(account) { url(url).patch(changes.toString().toRequestBody(JSON)) }
    }

    /** Writes the file's content to [out], exporting Google-native files to an Office format. */
    suspend fun download(account: String, file: DriveFile, out: OutputStream) {
        val url = endpoint("drive/v3/files").addPathSegment(file.id)
        if (file.isGoogleNative) {
            val format = exportFormatFor(file.mimeType)
                ?: throw IOException("${file.name} can't be downloaded")
            url.addPathSegment("export").addQueryParameter("mimeType", format.mimeType)
        } else {
            url.addQueryParameter("alt", "media")
        }
        execute(account, { url(url.build()) }) { response -> response.body.byteStream().copyTo(out) }
    }

    /**
     * Resumable-protocol upload in a single request. Set [convertTo] to a Google-native MIME type
     * to have Drive turn an Office file back into a Doc, Sheet or Slides.
     */
    suspend fun upload(
        account: String,
        source: File,
        name: String,
        mimeType: String,
        parentId: String,
        convertTo: String? = null,
    ) {
        val metadata = JSONObject().put("name", name).put("parents", JSONArray().put(parentId))
        if (convertTo != null) metadata.put("mimeType", convertTo)
        val start = endpoint("upload/drive/v3/files").addQueryParameter("uploadType", "resumable").build()
        val session = execute(account, {
            url(start)
                .header("X-Upload-Content-Type", mimeType)
                .post(metadata.toString().toRequestBody(JSON))
        }) { it.header("Location") ?: throw IOException("Drive did not return an upload address") }

        execute(account, { url(session).put(source.asRequestBody(mimeType.toMediaTypeOrNull())) }) {}
    }

    private fun endpoint(path: String) = baseUrl.newBuilder().addPathSegments(path)

    private fun parseFile(json: JSONObject) = DriveFile(
        id = json.getString("id"),
        name = json.optString("name"),
        mimeType = json.optString("mimeType"),
        size = json.optString("size").toLongOrNull(),
        modifiedTime = json.optString("modifiedTime"),
        webViewLink = json.optString("webViewLink").ifEmpty { null },
    )

    private suspend fun json(account: String, request: Request.Builder.() -> Unit): JSONObject =
        execute(account, request) { JSONObject(it.body.string()) }

    /** Runs a request as [account], retrying once with a new token if the old one was rejected. */
    private suspend fun <T> execute(
        account: String,
        request: Request.Builder.() -> Unit,
        read: (Response) -> T,
    ): T {
        var retried = false
        while (true) {
            val token = tokens.token(account)
            val call = client.newCall(
                Request.Builder().apply(request).header("Authorization", "Bearer $token").build(),
            )
            var unauthorized = false
            val result = runInterruptible(Dispatchers.IO) {
                call.execute().use { response ->
                    when {
                        response.code == 401 && !retried -> {
                            unauthorized = true
                            null
                        }
                        !response.isSuccessful -> throw DriveException(response.code, errorMessage(response))
                        else -> read(response)
                    }
                }
            }
            if (!unauthorized) {
                @Suppress("UNCHECKED_CAST")
                return result as T
            }
            tokens.invalidate(account, token)
            retried = true
        }
    }

    private fun errorMessage(response: Response): String {
        val detail = runCatching {
            JSONObject(response.body.string()).getJSONObject("error").getString("message")
        }.getOrNull()
        return detail ?: "Drive request failed (HTTP ${response.code})"
    }
}
