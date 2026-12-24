package kr.sfm.scanner.online

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** 서버 PC 연결 정보 (PC 화면의 QR코드에 들어 있음) */
data class ServerLink(val hosts: List<String>, val port: Int, val token: String) {
    companion object {
        /** sfmscan://connect?h=192.168.0.10,10.0.0.5&p=8770&t=열쇠 — 회사 안쪽 주소만 받음 */
        fun parse(raw: String): ServerLink? {
            val prefix = "sfmscan://connect?"
            if (!raw.startsWith(prefix)) return null
            val args = raw.removePrefix(prefix).split("&").associate { it.substringBefore("=") to it.substringAfter("=", "") }
            val hosts = args["h"].orEmpty().split(",").filter { isPrivate(it) }
            val port = args["p"]?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            val token = args["t"].orEmpty()
            if (hosts.isEmpty() || !Regex("[A-Za-z0-9_-]{16,64}").matches(token)) return null
            return ServerLink(hosts, port, token)
        }

        fun isPrivate(host: String): Boolean {
            val parts = host.split(".").map { it.toIntOrNull() ?: return false }
            if (parts.size != 4 || parts.any { it !in 0..255 }) return false
            return parts[0] == 10 || (parts[0] == 192 && parts[1] == 168) || (parts[0] == 172 && parts[1] in 16..31)
        }
    }
}

data class RoundInfo(val name: String, val done: Int, val need: Int)

data class OrderLine(
    val no: String, val who: String, val code: String, val need: Int, val done: Int, val boxes: List<String>,
)

data class RoundState(val lines: List<OrderLine>, val done: Int, val need: Int)

enum class ScanKind { OK, OVER, UNKNOWN, BAD, PEEK }

data class ScanAnswer(
    val id: String, val kind: ScanKind, val code: String, val nos: List<String>, val boxes: List<String>,
    val numDone: Int, val numNeed: Int, val canUndo: Boolean,
)

/** 서버가 요청을 거절함 (연결은 됨) */
class ServerSays(message: String, val expired: Boolean) : Exception(message)

/** 서버 PC와 주고받기. 화면 스레드가 아닌 곳에서 호출해야 합니다. */
class OnlineClient(private val link: ServerLink) {
    @Volatile private var host: String? = null

    fun rounds(): List<RoundInfo> {
        val a = post("rounds", JSONObject()).getJSONArray("rounds")
        return (0 until a.length()).map { i -> a.getJSONObject(i).let { RoundInfo(it.getString("name"), it.getInt("done"), it.getInt("need")) } }
    }

    fun state(round: String): RoundState {
        val o = post("state", JSONObject().put("round", round))
        val a = o.getJSONArray("items")
        val lines = (0 until a.length()).map { i ->
            val it = a.getJSONObject(i)
            OrderLine(it.getString("no"), it.getString("who"), it.getString("code"), it.getInt("need"), it.getInt("done"), strings(it.getJSONArray("boxes")))
        }
        val t = o.getJSONObject("total")
        return RoundState(lines, t.getInt("done"), t.getInt("need"))
    }

    fun scan(round: String, code: String, peek: Boolean, id: String, worker: String): ScanAnswer {
        val o = post("scan", JSONObject().put("round", round).put("code", code).put("peek", peek).put("id", id).put("worker", worker))
        return ScanAnswer(
            id, ScanKind.valueOf(o.getString("result").uppercase()), o.getString("code"),
            strings(o.getJSONArray("nos")), strings(o.getJSONArray("boxes")),
            o.optInt("numDone"), o.optInt("numNeed"), o.optBoolean("undo"),
        )
    }

    fun cancel(id: String) { post("cancel", JSONObject().put("id", id)) }

    /** 이 차수의 대조 기록을 모두 지움 */
    fun reset(round: String) { post("reset", JSONObject().put("round", round)) }

    private fun strings(a: JSONArray) = (0 until a.length()).map { a.getString(it) }

    private fun post(path: String, body: JSONObject): JSONObject {
        host?.let { return send(it, path, body) }
        // 처음에는 PC 주소 후보를 차례로 시도
        var last: IOException? = null
        for (h in link.hosts) {
            try {
                return send(h, path, body).also { host = h }
            } catch (e: IOException) { last = e }
        }
        throw last ?: IOException("주소 없음")
    }

    private fun send(h: String, path: String, body: JSONObject): JSONObject {
        val c = URL("http://$h:${link.port}/api/$path").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 2000
            c.readTimeout = 3000
            c.doOutput = true
            c.instanceFollowRedirects = false
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("X-Token", link.token)
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val status = c.responseCode
            if (status == 403) throw ServerSays("연결이 만료됐어요. PC 화면의 QR코드를 다시 찍어 주세요.", true)
            if (status == 404) throw ServerSays("PC 데모 프로그램이 예전 것이에요. 새 파일로 바꿔 주세요.", false)
            if (status != 200) throw IOException("응답 $status")
            val o = try {
                JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            } catch (e: org.json.JSONException) { throw IOException("응답 형식 오류") }
            if (!o.optBoolean("ok")) throw ServerSays(o.optString("msg", "처리하지 못했어요."), false)
            return o
        } finally { c.disconnect() }
    }
}
