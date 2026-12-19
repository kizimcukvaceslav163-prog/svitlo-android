package ua.svitlo.mobile

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.datastore.preferences.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.time.*

class MainActivity:ComponentActivity(){
    private val request=registerForActivityResult(ActivityResultContracts.RequestPermission()){ }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        setContent {
            val opt by remember { options() }.collectAsState(initial=null)
            LaunchedEffect(Unit){
                initLanguage()
                if(Build.VERSION.SDK_INT>=33){
                    val asked=booleanPreferencesKey("permissionAsked")
                    if(prefs.data.first()[asked]!=true){
                        prefs.edit {it[asked]=true}; request.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }
            opt?.let { Screen(it) }
        }
    }
}
@Composable
private fun Screen(opt:Options){
    val c=LocalContext.current.applicationContext
    var now by remember {mutableStateOf(Instant.now())}
    LaunchedEffect(Unit){while(true){now=Instant.now();delay(10000)}}
    val l=remember(opt.lang){Strings(opt.lang)}
    var snap by remember(opt.region){mutableStateOf(Snapshot())}
    var busy by remember(opt.region){mutableStateOf(false)}
    var reload by remember{mutableIntStateOf(0)}
    val rev by Repository.changes.collectAsState()
    LaunchedEffect(opt.region,rev){
        val saved=Repository.load(c,opt.region)
        if(!busy && (saved.saved!=snap.saved || saved.issue!=snap.issue || snap.issue=="Loading"))snap=saved
    }
    LaunchedEffect(opt.region,reload){
        busy=true
        try{
            snap=Repository.load(c,opt.region)
            snap=Repository.refresh(c,opt.region)
            reconcile(c,c.options().first().takeIf{it.region==opt.region}?:return@LaunchedEffect,snap)
            refreshWidgets(c)
        }finally{busy=false}
    }
    LaunchedEffect(opt){
        val saved=Repository.load(c,opt.region)
        if(saved.saved>0)reconcile(c,opt,saved)
        refreshWidgets(c)
    }
    var settings by rememberSaveable{mutableStateOf(false)}
    androidx.activity.compose.BackHandler(settings){settings=false}
    var day by rememberSaveable{mutableIntStateOf(0)}
    var expanded by remember(opt.region){mutableStateOf(false)}
    val dark=opt.theme=="Dark" || opt.theme=="Auto" && (isSystemInDarkTheme() || night(now))
    val scheme=if(dark)darkColorScheme(primary=Color(0xff64abff),surface=Color(0xff2b2b2b),background=Color(0xff202020))
        else lightColorScheme(primary=Color(0xff066acb),surface=Color.White,background=Color(0xfff3f3f3))
    val group=snap.schedule.choose(opt.group)
    val kyivNow=now.atZone(kyiv)
    val cells=snap.schedule.slots(kyivNow.toLocalDate().plusDays(day.toLong()),group)
    val event=current(snap.schedule,group,now,l,snap.issue)
    MaterialTheme(colorScheme=scheme){
        Surface(color=scheme.background,modifier=Modifier.fillMaxSize()){
            if(settings) Settings(opt,snap.schedule,l){settings=false}
            else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(l(opt.region.name)+"  "+group,Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                    TextButton(onClick={settings=true}){Text(l("Settings"))}
                }
                Section{
                    Text(l("Now"),style=MaterialTheme.typography.labelLarge)
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Icon(androidx.compose.ui.res.painterResource(R.drawable.bolt),contentDescription=null,tint=palette[event.state])
                        Text(event.title,style=MaterialTheme.typography.headlineSmall)
                    }
                    if(event.target!=null){
                        val min=((event.target.toEpochMilli()-now.toEpochMilli()+59999)/60000).coerceAtLeast(0)
                        Text(event.upcoming+" · "+if(min>=60)l("CountdownHM",min/60,min%60) else l("CountdownM",min))
                    }
                    if(event.tip!=event.title && event.tip!=event.upcoming)Text(event.tip,style=MaterialTheme.typography.bodySmall)
                    if(snap.cached && snap.saved>0)Text(l("Cache",Instant.ofEpochMilli(snap.saved).atZone(kyiv).format(stampFormat)),style=MaterialTheme.typography.bodySmall)
                }
                Section{
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text(l(if(day==0)"Today" else "Tomorrow")+" · "+kyivNow.toLocalDate().plusDays(day.toLong()).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM")),Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                        TextButton(enabled=!busy,onClick={reload++}){Text(l("Refresh"))}
                    }
                    key(opt.region,group,day){Timeline(cells,if(day==0)kyivNow.hour*60+kyivNow.minute else null,l)}
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        listOf("Today","Tomorrow").forEachIndexed {i,k->FilterChip(selected=i==day,onClick={day=i},label={Text(l(k))})}
                    }
                    summary(cells,l).forEach{Text(it)}
                }
                if(snap.schedule.notice.isNotBlank())Section{
                    TextButton(onClick={expanded=!expanded}){Text((if(expanded)"▾  " else "▸  ")+l("Notice"))}
                    if(expanded)Text(snap.schedule.notice)
                }
                Text(l("KyivTime")+(snap.schedule.stamp.takeIf{it.isNotEmpty()}?.let{" · "+l("Published",it)}?:""))
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}
@Composable private fun Section(content:@Composable ColumnScope.()->Unit){
    Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)
    }
}
@Composable private fun Timeline(slots:IntArray,marker:Int?,l:Strings){
    var selected by remember{mutableIntStateOf(-1)}
    val ink=MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.fillMaxWidth().height(40.dp).semantics{contentDescription=l("Title")}.pointerInput(Unit){
        detectTapGestures {selected=(it.x*48/size.width).toInt().coerceIn(0,47)}
    }){
        val w=size.width/48
        slots.forEachIndexed{i,state->drawRect(palette[state],Offset(i*w,size.height*.3f),Size((w-1).coerceAtLeast(1f),size.height*.4f))}
        if(marker!=null){val x=size.width*marker/1440;drawLine(ink,Offset(x,2f),Offset(x,size.height-2f),2.dp.toPx())}
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){listOf("00","06","12","18","24").forEach{Text(it,style=MaterialTheme.typography.labelSmall)}}
    if(selected>=0)Text(clock(selected)+"–"+clock(selected+1)+" · "+l(stateKeys[slots[selected]]))
}
@Composable private fun Settings(opt:Options,s:Schedule,l:Strings,back:()->Unit){
    val c=LocalContext.current.applicationContext;val scope=rememberCoroutineScope()
    var picker by rememberSaveable{mutableStateOf("")}
    var query by rememberSaveable{mutableStateOf("")}
    var showAddress by remember(opt.region.id){mutableStateOf(false)}
    val addressClient=remember { AddressClient.configured(BuildConfig.ADDRESS_BASE_URL) }
    val taps=remember {ArrayDeque<Long>()}
    val change:(String,String)->Unit={k,v->scope.launch{c.prefs.edit{it[stringPreferencesKey(k)]=v}}}
    val groups=s.orderedGroups()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            Text(l("Settings"),Modifier.weight(1f).clickable {
                val t=SystemClock.elapsedRealtime()
                while(taps.isNotEmpty() && t-taps.first()>3000)taps.removeFirst()
                taps.addLast(t)
                if(taps.size>=7){scope.launch{c.prefs.edit{it[booleanPreferencesKey("unlocked")]=true}};taps.clear()}
            },style=MaterialTheme.typography.headlineSmall)
            TextButton(onClick=back){Text(l("Done"))}
        }
        Section {
            val fields=buildList{
                add("Region" to l(opt.region.name));if(groups.isNotEmpty())add("Group" to s.choose(opt.group))
                add("Theme" to l(opt.theme));add("Language" to l(mapOf("en" to "English","uk" to "Ukrainian","ru" to "Russian").getValue(opt.lang)));add("Lead" to l("Minutes",opt.lead))
            }
            fields.forEach{(key,value)->
                Row(Modifier.fillMaxWidth().clickable {taps.clear();picker=key;query=""}.padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(l(key),Modifier.weight(1f));Text(value+"  ›",color=MaterialTheme.colorScheme.primary)
                }
            }
            if(addressClient!=null && opt.region.id in addressRegions){
                TextButton(onClick={showAddress=true}){Text(l("AddressSearch"))}
            }
        }
    }
    if(showAddress && addressClient!=null){
        AddressDialog(opt.region.id,l,addressClient,onDismiss={showAddress=false}) { group ->
            change("group."+opt.region.id,group)
            showAddress=false
        }
    }
    if(picker.isNotEmpty()){
        val options=when(picker){
            "Region"->regions.filter{r->words.getValue(r.name).any{it.contains(query,true)} || r.id.contains(query,true)}.map{it.id to l(it.name)}
            "Group"->groups.map{it to it}
            "Theme"->listOf("Auto","Light","Dark").map{it to l(it)}
            "Language"->buildList{add("en" to "English");add("uk" to "Українська");if(opt.unlocked)add("ru" to "Русский")}
            else->listOf(5,10,15,20,30,45,60,90,120).map{it.toString() to l("Minutes",it)}
        }
        AlertDialog(onDismissRequest={picker=""},title={Text(l(picker))},text={
            Column{
                if(picker=="Region")OutlinedTextField(query,{query=it},singleLine=true,label={Text(l("SearchRegion"))})
                if(options.isEmpty())Text(l("SearchEmpty"))
                LazyColumn(Modifier.heightIn(max=360.dp)){items(options){(id,name)->
                    Text(name,Modifier.fillMaxWidth().clickable {
                        when(picker){
                            "Region"->change("region",id);"Group"->change("group."+opt.region.id,id)
                            "Language"->change("lang",id);"Theme"->change("theme",id)
                            else->scope.launch{c.prefs.edit{it[intPreferencesKey("lead")]=id.toInt()}}
                        };picker=""
                    }.padding(12.dp))
                }}
            }
        },confirmButton={TextButton(onClick={picker=""}){Text(l("Back"))}})
    }
}
