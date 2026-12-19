package ua.svitlo.mobile

import org.json.JSONArray
import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

val kyiv: ZoneId = runCatching { ZoneId.of("Europe/Kyiv") }.getOrElse { ZoneId.of("Europe/Kiev") }
val stampFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.ROOT)
fun clock(slot: Int) = String.format(Locale.ROOT, "%02d:%02d", slot/2, slot%2*30)
val stateKeys = listOf("Unknown","On","Off","Possible")
private val emergency = Regex("""(?:діють|застосовано|запроваджено|введено|тривають)\s+(?:екстрені|аварійні)|графіки\s+(?:наразі\s+)?не\s+(?:діють|застосовуються)""", RegexOption.IGNORE_CASE)
private fun JSONObject.text(key: String) = if (isNull(key)) "" else getString(key)
private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
private fun localStamp(value: String) = runCatching { OffsetDateTime.parse(value).atZoneSameInstant(kyiv).format(stampFormat) }.getOrDefault("")

data class Schedule(
    val days: MutableMap<LocalDate, Map<String,IntArray>> = mutableMapOf(),
    val groups: MutableSet<String> = mutableSetOf(),
    var notice: String = "", var stamp: String = "", var problem: String = ""
) {
    fun slots(date: LocalDate, group: String) = days[date]?.get(group) ?: IntArray(48)
    fun choose(saved: String) = saved.ifBlank { orderedGroups().firstOrNull().orEmpty() }
    fun orderedGroups() = groups.sortedBy { name -> Regex("""\d+""").replace(name){ it.value.padStart(12,'0') } }
}

fun parse(region: Region, raw: String): Schedule {
    val root=JSONObject(raw)
    val result=Schedule()
    fun add(date: LocalDate, rows: Map<String,IntArray>) {
        require(result.days.put(date,rows)==null)
        result.groups.addAll(rows.keys)
    }
    when(region.format){
        Format.Dtek -> {
            require(root.getString("regionId")==region.id)
            val fact=root.getJSONObject("fact")
            result.stamp=fact.text("updateFact")
            result.notice=root.optJSONObject("attention")?.text("text").orEmpty()
            if(root.optJSONObject("lastUpdateStatus")?.opt("ok")!=true) result.problem="Unconfirmed"
            root.optJSONObject("preset")?.optJSONObject("sch_names")?.keys()?.forEach {
                if(it.startsWith("GPV") && it.length>3)result.groups.add(it.drop(3))
            }
            val data=fact.get("data")
            if(data is JSONArray && data.length()==0)return result
            require(data is JSONObject)
            for(key in data.keys()){
                val sec=key.toLong();require(sec in 0..4102444800L)
                val obj=data.getJSONObject(key)
                val rows=obj.keys().asSequence().filter { it.startsWith("GPV") && it.length>3 }.associate { name ->
                    val hours=obj.getJSONObject(name)
                    name.drop(3) to IntArray(48){ i ->
                        when(hours.text((i/2+1).toString())){
                            "yes"->1;"no"->2;"maybe"->3
                            "first"->if(i%2==0)2 else 1;"second"->if(i%2==1)2 else 1
                            "mfirst"->if(i%2==0)3 else 1;"msecond"->if(i%2==1)3 else 1
                            else->0
                        }
                    }
                }
                add(Instant.ofEpochSecond(sec).atZone(kyiv).toLocalDate(),rows)
            }
        }
        Format.HalfHourString -> {
            require(root.getString("region")==region.id)
            result.stamp=localStamp(root.text("updated"))
            val days=root.getJSONObject("days")
            for(key in days.keys()){
                val obj=days.getJSONObject(key)
                add(LocalDate.parse(key),obj.keys().asSequence().associateWith { group ->
                    val line=obj.getString(group);require(line.length==48)
                    IntArray(48){ when(line[it]){'0'->2;'1'->1;'3'->3;else->error("slot")} }
                })
            }
        }
        Format.KolyV1 -> {
            require(root.getString("id")==region.id)
            val status=root.getString("status")
            result.problem=when(status){"ok"->"";"stale"->"Unconfirmed";"error"->"NoSource";"no_schedules"->"NoPublished";else->error("status")}
            result.stamp=localStamp(root.text("updatedAt"));result.notice=root.text("notice")
            root.optJSONObject("emergency")?.let { if(it.opt("active")==true){
                result.problem="Regime";if(result.notice.isEmpty())result.notice=it.text("note")
            } }
            for(day in root.getJSONArray("days").objects()){
                val obj=day.getJSONObject("groups");require(obj.length()>0)
                add(LocalDate.parse(day.getString("date")),obj.keys().asSequence().associateWith { name ->
                    require(name.isNotBlank())
                    if(status=="no_schedules")IntArray(48) else intervals(obj.getJSONArray(name))
                })
            }
            require(status!="ok" || result.days.isNotEmpty())
        }
    }
    return result
}
private fun minute(s:String):Int {
    if(s=="24:00")return 1440
    require(Regex("""(?:[01]\d|2[0-3]):[0-5]\d""").matches(s))
    return s.take(2).toInt()*60+s.takeLast(2).toInt()
}
private fun intervals(rows:JSONArray):IntArray {
    val off=IntArray(48);val maybe=BooleanArray(48);var prev=0
    for(row in rows.objects()){
        val a=minute(row.getString("from"));val b=minute(row.getString("to"));val type=row.getString("type")
        require(a>=prev && a<b && type in listOf("off","maybe"));prev=b
        for(i in a/30..(b-1)/30){
            if(type=="maybe")maybe[i]=true else off[i]+=min(b,(i+1)*30)-max(a,i*30)
        }
    }
    return IntArray(48){if(off[it]==30)2 else if(off[it]>0 || maybe[it])3 else 1}
}
data class Current(val state:Int,val title:String,val tip:String,val target:Instant?=null,val targetState:Int=0,val upcoming:String="")
fun current(s:Schedule,group:String,at:Instant,l:Strings,issue:String=""):Current{
    val now=at.atZone(kyiv);val date=now.toLocalDate();val pos=now.hour*2+now.minute/30
    val slots=s.slots(date,group)+s.slots(date.plusDays(1),group)
    val warning=issue.ifEmpty { s.problem }.ifEmpty { if(emergency.containsMatchIn(s.notice))"Regime" else "" }
    val state=if(warning.isEmpty())slots[pos] else 0
    val title=l(warning.ifEmpty {
        if(group.isNotBlank() && group !in s.groups && state==0) "GroupUnavailable"
        else listOf("NoCurrent","OnNow","OffNow","Possible")[state]
    })
    var i=pos+1
    when(state){
        1 -> {while(i<96 && slots[i]==1)i++;if(i==96 || slots[i]==0)return Current(state,title,title)}
        2,3 -> {while(i<96 && slots[i]==state)i++;if(i==96 || slots[i]!=1)return Current(state,title,title)}
        else->return Current(state,title,title)
    }
    val time=date.atStartOfDay().plusMinutes(i*30L).atZone(kyiv).withLaterOffsetAtOverlap().toInstant()
    val display=clock(i%48);val whenText=l(if(i>=48)"AtTomorrow" else "AtToday", display)
    val next=slots[i]
    val upcoming=l(if(next==1)"Restored" else if(next==3)"NextPossible" else "NextOff",whenText)
    val tip=when(state){2,3->l(if(state==2)"TipReturns" else "TipPossibleReturns",whenText)
        else->if(next==3)upcoming else l("TipUntil",l(if(i>=48)"TimeTomorrow" else "TimeToday",display))}
    return Current(state,title,tip,time,next,upcoming)
}
fun summary(cells:IntArray,l:Strings):List<String>{
    if(cells.all{it==0})return listOf(l("NoPublished"))
    val lines=mutableListOf<String>();var i=0
    while(i<48){var end=i+1;while(end<48 && cells[end]==cells[i])end++
        if(cells[i]!=1)lines.add(clock(i)+"–"+clock(end)+"   "+l(stateKeys[cells[i]]))
        i=end}
    return lines.ifEmpty { listOf(l("NoOutages")) }
}
fun night(at: Instant): Boolean {
    val utc=at.atZone(ZoneOffset.UTC)
    val y=2*PI*(utc.dayOfYear-1)/utc.toLocalDate().lengthOfYear()
    val eq=229.18*(0.000075+0.001868*cos(y)-0.032077*sin(y)-0.014615*cos(2*y)-0.040849*sin(2*y))
    val dec=0.006918-0.399912*cos(y)+0.070257*sin(y)-0.006758*cos(2*y)+0.000907*sin(2*y)-0.002697*cos(3*y)+0.00148*sin(3*y)
    val lat=Math.toRadians(50.4501)
    val half=4*Math.toDegrees(acos((cos(Math.toRadians(90.833))-sin(lat)*sin(dec))/(cos(lat)*cos(dec))))
    val noon=720-4*30.5234-eq; val m=utc.toLocalTime().toSecondOfDay()/60.0
    return m<noon-half || m>=noon+half
}
