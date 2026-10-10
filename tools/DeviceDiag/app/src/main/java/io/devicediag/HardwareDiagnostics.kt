package io.devicediag

import android.app.ActivityManager
import android.content.Context
import android.hardware.SensorManager
import android.os.StatFs
import org.json.JSONArray
import org.json.JSONObject

class HardwareDiagnostics(private val context: Context) {
    fun collect(s: Section) {
        s.check("RAM, байты") {
            val info = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
            JSONObject().put("total", info.totalMem).put("available", info.availMem).put("lowMemory", info.lowMemory).put("threshold", info.threshold)
        }
        s.check("Пользовательское хранилище, байты") {
            val fs = StatFs(context.filesDir.absolutePath)
            JSONObject().put("total", fs.totalBytes).put("free", fs.freeBytes).put("availableToApp", fs.availableBytes).put("used", fs.totalBytes - fs.freeBytes)
        }
        s.check("Сенсоры") {
            val list = context.getSystemService(SensorManager::class.java).getSensorList(android.hardware.Sensor.TYPE_ALL)
            JSONArray().apply { list.take(80).forEach { put(JSONObject().put("type", it.type).put("name", it.name).put("vendor", it.vendor)) } }
        }
        s.put("RAM других процессов", "НЕДОСТУПНО БЕЗ SHELL/ROOT; не запрашивалась")
    }
}
