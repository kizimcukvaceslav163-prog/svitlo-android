package ua.svitlo.mobile

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import java.time.Instant
import kotlin.math.pow

data class ColorTheme(
    val id:String, val name:String, val background:List<Color>, val card:Color,
    val ink:Color, val muted:Color, val accent:Color, val accentSoft:Color, val isDark:Boolean
)

val colorThemes = listOf(
    ColorTheme("night","ThemeNight",listOf(Color(0xff0e0e14),Color(0xff19182b),Color(0xff352a40)),Color(0xff211c2a),Color(0xfffaf2e9),Color(0xffc8bbcb),Color(0xffffd58a),Color(0xff433343),true),
    ColorTheme("dawn","ThemeDawn",listOf(Color(0xff2a2740),Color(0xff7a4f6b),Color(0xfff2b48c)),Color(0xff3a2f44),Color(0xfffaf2e9),Color(0xffd9c7d7),Color(0xffffd58a),Color(0xff594058),true),
    ColorTheme("day","ThemeDay",listOf(Color(0xff8ec5f0),Color(0xffcfe9fb),Color(0xfff6f2e6)),Color(0xffffffff),Color(0xff171719),Color(0xff4a5361),Color(0xff3576d0),Color(0xffdbeafa),false),
    ColorTheme("sunset","ThemeSunset",listOf(Color(0xff2b1d3d),Color(0xff9a4a6e),Color(0xfff5a46a)),Color(0xff3a2a4a),Color(0xfffaf2e9),Color(0xffdac6d9),Color(0xffffb27a),Color(0xff59405f),true),
    ColorTheme("meadow","ThemeMeadow",listOf(Color(0xffd9f2c4),Color(0xffa8d88e),Color(0xff6fae6a)),Color(0xffffffff),Color(0xff1d2b1a),Color(0xff46583e),Color(0xff388632),Color(0xffdcefd4),false),
    ColorTheme("snow","ThemeSnow",listOf(Color(0xffe6f1fb),Color(0xffb9d7f2),Color(0xff8fb8e0)),Color(0xffffffff),Color(0xff17263a),Color(0xff43566d),Color(0xff2f6fb3),Color(0xffdceafa),false)
)

val LocalColorTheme = staticCompositionLocalOf { colorThemes.first() }
fun themeSelection(id:String?) = id?.takeIf { it == "auto" || colorThemes.any { theme -> theme.id == it } } ?: "auto"

// Explicit palette wins; otherwise honor the existing Day/Night/Auto scene selection.
fun colorThemeAt(at:Instant, mode:String, selected:String):ColorTheme {
    colorThemes.firstOrNull { it.id == selected }?.let { return it }
    val id=if(mode=="day" || mode!="night" && !night(at)) "day" else "night"
    return colorThemes.first { it.id==id }
}

private fun luminance(color:Color):Double {
    val argb=color.toArgb()
    fun linear(shift:Int):Double {
        val c=((argb shr shift) and 255)/255.0
        return if(c<=0.04045)c/12.92 else ((c+0.055)/1.055).pow(2.4)
    }
    return 0.2126*linear(16)+0.7152*linear(8)+0.0722*linear(0)
}
fun contrastRatio(a:Color,b:Color):Double {
    val x=luminance(a);val y=luminance(b)
    return (maxOf(x,y)+0.05)/(minOf(x,y)+0.05)
}

fun modeSelection(mode:String?,legacyTheme:String?)=when(mode){
    "auto","day","night"->mode
    else->when(legacyTheme){"Light"->"day";"Dark"->"night";else->"auto"}
}
