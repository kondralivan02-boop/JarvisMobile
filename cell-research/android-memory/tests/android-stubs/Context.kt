package android.content
import java.io.File
open class Context {
    open val packageName: String get()="io.jarvis.mobile.lab"
    open val applicationContext: Context get()=this
    open val filesDir: File get()=File("/tmp/cell-stub")
    open fun getSharedPreferences(name:String, mode:Int): SharedPreferences = TODO()
    companion object { const val MODE_PRIVATE:Int=0 }
}
interface SharedPreferences { fun getBoolean(name:String, defaultValue:Boolean): Boolean }
