package android.content

open class Context {
    val applicationContext: Context get() = this
    var packageName = "io.jarvis.mobile.lab"
    var muted = false
    val audio = android.media.AudioManager()
    @Suppress("UNCHECKED_CAST") fun <T> getSystemService(type: Class<T>): T = audio as T
    fun getSharedPreferences(name: String, mode: Int) = Preferences(this)
    fun startService(intent: Intent) = Unit
    class Preferences(private val context: Context) { fun getBoolean(key: String, default: Boolean) = context.muted }
    companion object { const val MODE_PRIVATE = 0 }
}
class Intent(context: Context, type: Class<*>) {
    constructor(action: String) : this(Context(), Any::class.java)
    fun setAction(action: String) = this
    fun putExtra(key: String, value: String) = this
    fun putExtra(key: String, value: Long) = this
    fun putExtra(key: String, value: Boolean) = this
}
