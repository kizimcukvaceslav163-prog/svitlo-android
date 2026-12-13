package ua.svitlo.mobile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.graphics.toArgb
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
private fun widgetSky(theme:ColorTheme):Bitmap {
    val bitmap=Bitmap.createBitmap(2,256,Bitmap.Config.ARGB_8888)
    val colors=theme.background.map{it.toArgb()}.toIntArray()
    val paint=Paint().apply {
        shader=LinearGradient(0f,0f,0f,256f,colors,
            null,Shader.TileMode.CLAMP)
    }
    Canvas(bitmap).drawRect(0f,0f,2f,256f,paint)
    return bitmap
}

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
            val theme=colorThemeAt(Instant.now(),opt.mode,opt.theme)
            val ink=ColorProvider(theme.ink)
            val group=snap.schedule.choose(opt.group)
            val bitmap=Sprites.get(context,opt.pet,catAt(snap.schedule,group,Instant.now(),event,l))
            val gradient=remember(theme){ImageProvider(widgetSky(theme))}
            Column(GlanceModifier.fillMaxSize().background(gradient,ContentScale.FillBounds)
                .clickable(actionStartActivity(android.content.Intent(context,MainActivity::class.java))).padding(12.dp),verticalAlignment=Alignment.Vertical.CenterVertically){
                Column(GlanceModifier.fillMaxWidth().background(theme.card).padding(6.dp)){
                Row(verticalAlignment=Alignment.Vertical.CenterVertically){
                    if(bitmap!=null)Image(ImageProvider(bitmap),null,GlanceModifier.size(48.dp))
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
}
