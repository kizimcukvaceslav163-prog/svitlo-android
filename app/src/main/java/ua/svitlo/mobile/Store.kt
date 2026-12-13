package ua.svitlo.mobile

import android.content.Context
import android.util.AtomicFile
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.Locale

val Context.prefs by preferencesDataStore("svitlo")
data class Options(val region:Region,val group:String,val theme:String,val lang:String,val unlocked:Boolean,val lead:Int,val mode:String="auto",val pet:Pet=pets.first())
fun Context.options()=prefs.data.map { p ->
    val region=regions.firstOrNull { it.id==p[stringPreferencesKey("region")] } ?: regions.first()
    val unlocked=p[booleanPreferencesKey("unlocked")]==true
    val default=if(resources.configuration.locales[0].language=="uk")"uk" else "en"
    val lang=p[stringPreferencesKey("lang")]?.takeIf { it=="en"||it=="uk"||it=="ru"&&unlocked } ?: default
    Options(region,p[stringPreferencesKey("group."+region.id)].orEmpty(),themeSelection(p[stringPreferencesKey("theme")]),lang,unlocked,p[intPreferencesKey("lead")]?:30,
        modeSelection(p[stringPreferencesKey("scene")],p[stringPreferencesKey("theme")]),petById(p[stringPreferencesKey("pet")]))
}
suspend fun Context.initLanguage(){
    val default=if(resources.configuration.locales[0].language=="uk")"uk" else "en"
    prefs.edit {
        if(it[stringPreferencesKey("lang")]==null)it[stringPreferencesKey("lang")]=default
        if(it[stringPreferencesKey("scene")]==null)it[stringPreferencesKey("scene")]=modeSelection(null,it[stringPreferencesKey("theme")])
        it[stringPreferencesKey("theme")]=themeSelection(it[stringPreferencesKey("theme")])
    }
}
data class Snapshot(val schedule:Schedule=Schedule(),val saved:Long=0,val issue:String="Loading",val cached:Boolean=false)
object Repository {
    val changes=MutableStateFlow(0L)
    private val mutex=Mutex()
    private fun file(c:Context,r:Region)=AtomicFile(File(c.filesDir,"schedule-"+r.id+".json"))
    private fun read(c:Context,r:Region):JSONObject?=try {
        JSONObject(file(c,r).openRead().bufferedReader().use { it.readText() })
    } catch(_:Exception){null}
    private fun write(c:Context,r:Region,v:JSONObject){
        val f=file(c,r);val out=f.startWrite()
        try{out.write(v.toString().toByteArray());f.finishWrite(out)}catch(e:Exception){f.failWrite(out);throw e}
    }
    private fun snapshot(r:Region,v:JSONObject?,fromDisk:Boolean):Snapshot {
        if(v==null)return Snapshot()
        val raw=v.optString("raw")
        val data=if(raw.isBlank())Schedule() else parse(r,raw)
        if(v.has("notice"))data.notice=v.getString("notice")
        return Snapshot(data,v.optLong("saved"),v.optString("issue"),fromDisk || v.optBoolean("fallback"))
    }
    suspend fun load(c:Context,r:Region):Snapshot=withContext(Dispatchers.IO){
        mutex.withLock { try{snapshot(r,read(c,r),true)}catch(_:Exception){Snapshot(issue="InvalidFeed")} }
    }
    private fun download(r:Region):String{
        val conn=URL(r.url).openConnection() as HttpURLConnection
        try{
            conn.connectTimeout=12000;conn.readTimeout=15000
            if(conn.responseCode !in 200..299)throw IOException("HTTP "+conn.responseCode)
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val chars=CharArray(8192);val text=StringBuilder()
                while(true){val count=reader.read(chars);if(count<0)break
                    if(text.length+count>4_000_000)throw IOException("size limit")
                    text.append(chars,0,count)}
                text.toString()
            }
        }finally{conn.disconnect()}
    }
    suspend fun refresh(c:Context,r:Region):Snapshot=withContext(Dispatchers.IO){
        mutex.withLock {
            val previous=read(c,r)?.takeIf { runCatching{snapshot(r,it,true)}.isSuccess }?:JSONObject()
            val now=Instant.now().toEpochMilli()
            var doc=previous
            try{
                val raw=download(r)
                val data=try { parse(r,raw) } catch(e:Exception){throw IllegalArgumentException("InvalidFeed",e)}
                val fallback=data.problem in setOf("NoPublished","Unconfirmed","NoSource") && previous.optString("raw").isNotBlank()
                if(!fallback)doc=JSONObject().put("raw",raw).put("saved",now)
                doc.put("issue",data.problem).put("notice",data.notice).put("fallback",fallback)
            }catch(_:IOException){doc.put("issue","NoSource").put("fallback",true)}
             catch(_:IllegalArgumentException){doc.put("issue","InvalidFeed").put("fallback",true)}
            write(c,r,doc)
            changes.value=changes.value+1
            snapshot(r,doc,false)
        }
    }
}
