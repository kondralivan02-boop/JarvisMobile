package io.devicediag

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class ReportExporter(private val context: Context) {
    fun json(report: JSONObject): String = report.toString(2)
    fun txt(report: JSONObject): String = buildString {
        append("=== DEVICE DIAG ===\n\nДата: ${report.optString("date")}\nВерсия DeviceDiag: ${report.optString("version")}\nСтатус: ${report.optString("status")}\n")
        val sections = report.getJSONObject("sections")
        sections.keys().forEach { name ->
            append("\n=== $name ===\n\n")
            format(sections.get(name), this, "")
        }
    }
    private fun format(value: Any?, out: StringBuilder, indent: String) {
        when (value) {
            is JSONObject -> value.keys().forEach { key ->
                val item = value.get(key)
                out.append(indent).append(key).append(":")
                if (item is JSONObject || item is JSONArray) { out.append('\n'); format(item, out, "$indent  ") }
                else out.append(' ').append(item).append('\n')
            }
            is JSONArray -> for (i in 0 until value.length()) {
                val item = value.get(i)
                if (item is JSONObject || item is JSONArray) format(item, out, "$indent  ") else out.append(indent).append("- ").append(item).append('\n')
            }
            else -> out.append(indent).append(value).append('\n')
        }
    }
    fun persist(report: JSONObject) {
        atomicFile(File(context.filesDir, "DeviceDiag.json"), json(report))
        atomicFile(File(context.filesDir, "DeviceDiag.txt"), txt(report))
    }
    private fun atomicFile(file: File, text: String) {
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(text, Charsets.UTF_8)
        check(temp.renameTo(file)) { "Cannot save report" }
    }
    fun load(): JSONObject? = try {
        val file = File(context.filesDir, "DeviceDiag.json")
        if (file.isFile && file.length() <= 8_000_000) JSONObject(file.readText(Charsets.UTF_8)) else null
    } catch (_: Exception) { null }
}
