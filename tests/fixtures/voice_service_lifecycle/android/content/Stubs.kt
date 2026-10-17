package android.content

open class Context {
    companion object { const val MODE_PRIVATE = 0 }
    open fun getSharedPreferences(name: String, mode: Int): SharedPreferences = error("Not implemented")
}
interface SharedPreferences {
    fun getInt(key: String, defValue: Int): Int
    fun getString(key: String, defValue: String?): String?
    fun edit(): Editor
    interface Editor {
        fun putInt(key: String, value: Int): Editor
        fun putString(key: String, value: String?): Editor
        fun commit(): Boolean
    }
}
