package ua.svitlo.mobile

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.*
import androidx.datastore.preferences.core.*
import androidx.glance.*
import androidx.glance.action.clickable
import androidx.glance.appwidget.*
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.layout.*
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.*
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.flow.first
import java.time.Instant

val palette=listOf(Color(0xff929298),Color(0xff34c759),Color(0xffff3b30),Color(0xffff9f0a))
private val revision=longPreferencesKey("revision")
suspend fun refreshWidgets(c:Context){
    val widget=PowerWidget()
    GlanceAppWidgetManager(c).getGlanceIds(PowerWidget::class.java).forEach { id ->
        updateAppWidgetState(c,id){it[revision]=System.nanoTime()}
        widget.update(c,id)
    }
}
class WidgetReceiver:GlanceAppWidgetReceiver(){override val glanceAppWidget=PowerWidget()}
class PowerWidget:GlanceAppWidget(){
    override val stateDefinition=PreferencesGlanceStateDefinition
    override suspend fun provideGlance(context:Context,id:GlanceId){
        val initial=context.options().first()
        val cached=Repository.load(context,initial.region)
        provideContent {
            val opt by remember(context){context.options()}.collectAsState(initial)
            val tick=currentState<Preferences>()[revision]
            val snap by produceState(cached,tick,opt.region){value=Repository.load(context,opt.region)}
            val l=Strings(opt.lang)
            val event=current(snap.schedule,snap.schedule.choose(opt.group),Instant.now(),l,snap.issue)
            val systemDark=(context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES
            val dark=opt.theme=="Dark" || opt.theme=="Auto" && (systemDark || night(Instant.now()))
            val ink=ColorProvider(if(dark)Color.White else Color.Black)
            Column(GlanceModifier.fillMaxSize().background(if(dark)Color(0xff2b2b2b) else Color.White)
                .clickable(actionStartActivity(android.content.Intent(context,MainActivity::class.java))).padding(12.dp),verticalAlignment=Alignment.Vertical.CenterVertically){
                Row(verticalAlignment=Alignment.Vertical.CenterVertically){
                    Image(ImageProvider(R.drawable.bolt),contentDescription=null,modifier=GlanceModifier.size(24.dp),colorFilter=ColorFilter.tint(ColorProvider(palette[event.state])))
                    Spacer(GlanceModifier.width(8.dp))
                    Text(event.title,style=TextStyle(color=ink,fontSize=17.sp,fontWeight=FontWeight.Bold))
                }
                if(event.target!=null)Text(event.upcoming,style=TextStyle(color=ink,fontSize=14.sp))
                Text(l(opt.region.name)+"  "+snap.schedule.choose(opt.group),style=TextStyle(color=ink,fontSize=12.sp))
            }
        }
    }
}
