package kr.sfm.scanner.data

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * 작업 저장소. 기록이 바뀔 때마다 바로 파일로 저장합니다.
 * 임시 파일에 쓴 뒤 바꿔치기해서, 저장 중에 앱이 꺼져도 이전 파일이 남습니다.
 */
class SessionStore(context: Context) {
    private val dir = File(context.filesDir, "sessions").apply { mkdirs() }

    fun save(session: Session) {
        val target = File(dir, "${session.id}.json")
        val tmp = File(dir, "${session.id}.json.tmp")
        tmp.writeText(session.toJson().toString())
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    fun load(id: String): Session? = runCatching {
        Session.fromJson(JSONObject(File(dir, "$id.json").readText()))
    }.getOrNull()

    fun list(): List<Session> = dir.listFiles { f -> f.name.endsWith(".json") }
        ?.mapNotNull { f -> runCatching { Session.fromJson(JSONObject(f.readText())) }.getOrNull() }
        ?.sortedByDescending { it.createdAt }
        ?: emptyList()

    fun delete(id: String) {
        File(dir, "$id.json").delete()
    }
}
