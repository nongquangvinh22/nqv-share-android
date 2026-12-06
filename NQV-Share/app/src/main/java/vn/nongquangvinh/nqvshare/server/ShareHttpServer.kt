package vn.nongquangvinh.nqvshare.server

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import fi.iki.elonen.NanoHTTPD
import org.json.JSONArray
import org.json.JSONObject
import vn.nongquangvinh.nqvshare.data.SharedFile
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.zip.Deflater

/** HTTP server chỉ lắng nghe trong mạng cục bộ do LocalOnlyHotspot tạo. */
class ShareHttpServer(
    private val appContext: Context,
    private val files: List<SharedFile>,
    private val accessToken: String,
    bindAddress: String,
    port: Int = 8765
) : NanoHTTPD(bindAddress, port) {

    private data class ActiveTransfer(
        val id: String,
        val name: String,
        val total: Long,
        val sent: AtomicLong = AtomicLong(0L)
    )

    private val activeTransfers = ConcurrentHashMap<String, ActiveTransfer>()
    private val resolver: ContentResolver = appContext.contentResolver

    fun progressSnapshot(): List<vn.nongquangvinh.nqvshare.data.TransferProgress> =
        activeTransfers.values.map {
            vn.nongquangvinh.nqvshare.data.TransferProgress(
                id = it.id,
                name = it.name,
                sent = it.sent.get(),
                total = it.total
            )
        }.sortedBy { it.name.lowercase() }

    override fun serve(session: IHTTPSession): Response {
        if (session.method != Method.GET && session.method != Method.HEAD) {
            return textResponse(Response.Status.METHOD_NOT_ALLOWED, "Phương thức này không được hỗ trợ.")
        }

        val token = session.parameters["t"]?.firstOrNull()
        if (token != accessToken) {
            return textResponse(Response.Status.FORBIDDEN, "Liên kết không hợp lệ hoặc đã hết hạn. Hãy quét mã QR mới trên máy gửi.")
        }

        return try {
            when {
                session.uri == "/" -> newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", receiverPage())
                session.uri == "/api/files" -> filesResponse()
                session.uri == "/api/progress" -> progressResponse()
                session.uri.startsWith("/download/") -> downloadOne(session.uri.substringAfterLast('/'))
                session.uri == "/download-all.zip" -> downloadZip()
                else -> textResponse(Response.Status.NOT_FOUND, "Không tìm thấy đường dẫn này.")
            }
        } catch (e: Exception) {
            textResponse(Response.Status.INTERNAL_ERROR, "Không thể xử lý yêu cầu tải xuống: ${e.localizedMessage ?: "lỗi không xác định"}")
        }
    }

    private fun filesResponse(): Response {
        val array = JSONArray()
        files.forEachIndexed { index, item ->
            array.put(
                JSONObject()
                    .put("id", index)
                    .put("name", item.name)
                    .put("size", item.size.coerceAtLeast(0L))
                    .put("mime", item.mimeType)
            )
        }
        return newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", array.toString())
    }

    private fun progressResponse(): Response {
        val array = JSONArray()
        progressSnapshot().forEach { p ->
            array.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("sent", p.sent)
                    .put("total", p.total)
                    .put("percent", p.percent)
            )
        }
        return newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", array.toString())
    }

    private fun downloadOne(rawId: String): Response {
        val index = rawId.toIntOrNull() ?: return textResponse(Response.Status.NOT_FOUND, "Tệp không hợp lệ.")
        val item = files.getOrNull(index) ?: return textResponse(Response.Status.NOT_FOUND, "Không tìm thấy tệp.")
        val source = resolver.openInputStream(item.uri) ?: return textResponse(Response.Status.NOT_FOUND, "Không thể mở tệp này trên máy gửi.")
        return trackedDownload(item.name, item.mimeType.ifBlank { "application/octet-stream" }, item.size, source)
    }

    private fun downloadZip(): Response {
        val zipFile = File.createTempFile("nqv-share-", ".zip", appContext.cacheDir)
        try {
            ZipOutputStream(zipFile.outputStream().buffered()).use { zip ->
                zip.setLevel(Deflater.NO_COMPRESSION)
                val usedNames = HashSet<String>()
                files.forEachIndexed { index, item ->
                    val safeName = uniqueEntryName(item.name.ifBlank { "tep-${index + 1}" }, usedNames)
                    val input = resolver.openInputStream(item.uri)
                        ?: throw IllegalStateException("Không thể đọc ${item.name}")
                    input.use { stream ->
                        zip.putNextEntry(ZipEntry(safeName))
                        stream.copyTo(zip, 64 * 1024)
                        zip.closeEntry()
                    }
                }
            }
        } catch (e: Exception) {
            zipFile.delete()
            throw e
        }

        val stream = object : FilterInputStream(FileInputStream(zipFile)) {
            override fun close() {
                try { super.close() } finally { zipFile.delete() }
            }
        }
        return trackedDownload("NQV-Share-tat-ca.zip", "application/zip", zipFile.length(), stream)
    }

    private fun uniqueEntryName(original: String, used: MutableSet<String>): String {
        val cleaned = original.replace('\\', '_').replace('/', '_').ifBlank { "tep" }
        if (used.add(cleaned)) return cleaned
        val dot = cleaned.lastIndexOf('.')
        val base = if (dot > 0) cleaned.substring(0, dot) else cleaned
        val ext = if (dot > 0) cleaned.substring(dot) else ""
        var n = 2
        while (true) {
            val candidate = "$base ($n)$ext"
            if (used.add(candidate)) return candidate
            n++
        }
    }

    private fun trackedDownload(name: String, mime: String, total: Long, source: InputStream): Response {
        val id = UUID.randomUUID().toString()
        val tracker = ActiveTransfer(id, name, total.coerceAtLeast(0L))
        activeTransfers[id] = tracker
        val wrapped = object : FilterInputStream(source) {
            override fun read(): Int {
                val value = super.read()
                if (value >= 0) tracker.sent.incrementAndGet()
                return value
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                val count = super.read(buffer, offset, length)
                if (count > 0) tracker.sent.addAndGet(count.toLong())
                return count
            }

            override fun close() {
                try { super.close() } finally { activeTransfers.remove(id) }
            }
        }

        val response = if (total > 0L) {
            newFixedLengthResponse(Response.Status.OK, mime, wrapped, total)
        } else {
            newChunkedResponse(Response.Status.OK, mime, wrapped)
        }
        response.addHeader("Content-Disposition", "attachment; filename*=UTF-8''${encodeHeader(name)}")
        response.addHeader("X-Content-Type-Options", "nosniff")
        response.addHeader("Cache-Control", "no-store")
        return response
    }

    private fun encodeHeader(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun textResponse(status: Response.IStatus, message: String): Response =
        newFixedLengthResponse(status, "text/plain; charset=utf-8", message)

    private fun receiverPage(): String = """
<!doctype html>
<html lang="vi">
<head>
<meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<meta name="theme-color" content="#10152b"><title>NQV Share · Nhận tệp</title>
<style>
:root{color-scheme:dark;--ink:#f6f7ff;--muted:#b9c1dc;--line:rgba(255,255,255,.17);--glass:rgba(255,255,255,.105)}
*{box-sizing:border-box}body{margin:0;min-height:100vh;color:var(--ink);font-family:system-ui,-apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif;background:radial-gradient(ellipse at 10% 0%,#334c88 0,transparent 38%),radial-gradient(ellipse at 100% 25%,#543c78 0,transparent 36%),linear-gradient(145deg,#0a1022,#111b37 62%,#17152e);padding:26px 16px 48px}
main{max-width:760px;margin:auto}.top{display:flex;align-items:center;gap:13px;margin:8px 0 25px}.logo{width:48px;height:48px;border-radius:17px;display:grid;place-items:center;background:linear-gradient(145deg,rgba(255,255,255,.34),rgba(255,255,255,.07));border:1px solid var(--line);box-shadow:0 12px 32px #0005;font-weight:900;font-size:19px}.eyebrow{font-size:12px;letter-spacing:.16em;color:#b9c7f2;text-transform:uppercase}.top h1{font-size:21px;margin:2px 0 0}.hero{padding:25px;border:1px solid var(--line);border-radius:30px;background:linear-gradient(135deg,rgba(255,255,255,.17),rgba(255,255,255,.055));box-shadow:0 24px 70px #0004,inset 0 1px rgba(255,255,255,.24);backdrop-filter:blur(24px)}.hero h2{font-size:clamp(25px,5vw,34px);line-height:1.13;margin:0 0 9px}.hero p{margin:0;color:var(--muted);line-height:1.6}.meta{display:flex;gap:8px;flex-wrap:wrap;margin-top:18px}.pill{border:1px solid var(--line);border-radius:999px;padding:7px 12px;background:#fff1;color:#dfe6ff;font-size:12px}.section{margin:25px 2px 12px;display:flex;align-items:center;justify-content:space-between;gap:12px}.section h3{margin:0;font-size:17px}.count{font-size:12px;color:var(--muted)}.list{display:grid;gap:10px}.file{display:flex;align-items:center;gap:13px;padding:15px;border:1px solid var(--line);border-radius:21px;background:var(--glass);backdrop-filter:blur(18px);box-shadow:0 12px 28px #0002}.fileicon{width:43px;height:43px;border-radius:14px;display:grid;place-items:center;background:linear-gradient(145deg,#ffffff30,#ffffff0b);font-size:19px;flex:none}.fileinfo{min-width:0;flex:1}.filename{font-weight:650;overflow-wrap:anywhere}.filesize{font-size:12px;color:var(--muted);margin-top:4px}.download{border:1px solid #ffffff38;border-radius:14px;color:white;background:linear-gradient(135deg,#ffffff32,#ffffff12);padding:10px 13px;font-weight:650;text-decoration:none;white-space:nowrap}.all{display:flex;align-items:center;justify-content:center;width:100%;margin-top:15px;padding:16px;border:1px solid #c6d6ff66;border-radius:19px;color:white;text-decoration:none;font-weight:750;background:linear-gradient(115deg,#687ff2a8,#aa71e5a8);box-shadow:0 12px 28px #5262c34a}.foot{text-align:center;color:#9ca8c8;font-size:12px;margin-top:28px}.empty{padding:30px;text-align:center;color:var(--muted);border:1px dashed var(--line);border-radius:20px}.warn{font-size:12px;color:#c8d4f2;margin-top:14px;line-height:1.5}
@media(max-width:520px){body{padding:18px 13px 34px}.hero{padding:21px;border-radius:25px}.file{padding:12px}.download{padding:9px 10px;font-size:12px}}
</style></head>
<body><main>
<div class="top"><div class="logo">NQ</div><div><div class="eyebrow">Chia sẻ trong mạng nội bộ</div><h1>NQV Share</h1></div></div>
<section class="hero"><h2>Tệp đã sẵn sàng<br>để tải xuống.</h2><p>Chọn từng tệp hoặc tải tất cả cùng lúc. Dữ liệu được truyền trực tiếp trong mạng Wi‑Fi nội bộ, không nén ảnh hay video gốc (ngoại trừ gói ZIP khi chọn tải tất cả).</p><div class="meta"><span class="pill">Truyền nội bộ</span><span class="pill">Giữ nguyên tệp gốc</span><span class="pill" id="totalSize">Đang đọc danh sách…</span></div></section>
<div class="section"><h3>Danh sách tệp</h3><span class="count" id="count"></span></div><div class="list" id="files"><div class="empty">Đang tải danh sách tệp…</div></div>
<a class="all" id="downloadAll" href="#">↓&nbsp; Tải tất cả tệp (.ZIP)</a>
<div class="warn">Lưu ý: hãy chỉ tải tệp từ người gửi mà bạn tin tưởng. Khi người gửi dừng chia sẻ, liên kết này sẽ không còn hoạt động.</div>
<div class="foot">© Nông Quang Vinh · NQV Share</div>
</main>
<script>
const params=new URLSearchParams(location.search),token=params.get('t')||'';
const bytes=n=>{if(!n)return 'Không rõ dung lượng';const u=['B','KB','MB','GB','TB'];let i=0,v=n;while(v>=1024&&i<u.length-1){v/=1024;i++}return (i===0?Math.round(v):v.toFixed(1))+' '+u[i]};
const icon=m=>m.startsWith('image/')?'▧':m.startsWith('video/')?'▶':m.startsWith('audio/')?'♫':m.includes('pdf')?'PDF':'▤';
(async()=>{try{const r=await fetch('/api/files?t='+encodeURIComponent(token));if(!r.ok)throw new Error('Liên kết đã hết hạn hoặc không hợp lệ.');const a=await r.json();const root=document.getElementById('files');root.innerHTML='';let sum=0;for(const f of a){sum+=f.size;const row=document.createElement('div');row.className='file';const ico=document.createElement('div');ico.className='fileicon';ico.textContent=icon(f.mime||'');const info=document.createElement('div');info.className='fileinfo';const name=document.createElement('div');name.className='filename';name.textContent=f.name;const size=document.createElement('div');size.className='filesize';size.textContent=bytes(f.size);info.append(name,size);const link=document.createElement('a');link.className='download';link.textContent='Tải về';link.href='/download/'+f.id+'?t='+encodeURIComponent(token);row.append(ico,info,link);root.append(row)}document.getElementById('count').textContent=a.length+' tệp';document.getElementById('totalSize').textContent=bytes(sum);document.getElementById('downloadAll').href='/download-all.zip?t='+encodeURIComponent(token);if(!a.length)root.innerHTML='<div class="empty">Người gửi chưa chọn tệp nào.</div>'}catch(e){document.getElementById('files').innerHTML='<div class="empty">'+e.message+'</div>';document.getElementById('downloadAll').style.display='none'}})();
</script></body></html>
""".trimIndent()
}
