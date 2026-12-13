package ua.svitlo.mobile

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ColorThemeTest {
    @Test fun allThemes(){
        assertEquals(listOf("night","dawn","day","sunset","meadow","snow"),colorThemes.map{it.id})
        assertEquals(setOf("night","dawn","sunset"),colorThemes.filter{it.isDark}.map{it.id}.toSet())
        assertEquals(setOf("day","meadow","snow"),colorThemes.filterNot{it.isDark}.map{it.id}.toSet())
        for(theme in colorThemes){
            assertEquals(3,theme.background.size)
            for(color in theme.background+listOf(theme.card,theme.ink,theme.muted,theme.accent,theme.accentSoft)){
                assertNotEquals(Color.Unspecified,color)
                assertEquals(255,color.toArgb() ushr 24)
            }
            for(lang in listOf("en","uk","ru"))assertTrue(Strings(lang)(theme.name).isNotBlank())
        }
    }
    @Test fun cardTextContrast(){
        for(theme in colorThemes){
            assertTrue(theme.id,contrastRatio(theme.ink,theme.card)>=4.5)
            assertTrue(theme.id,contrastRatio(theme.muted,theme.card)>=4.5)
            assertTrue(theme.id,contrastRatio(theme.accent,theme.card)>=4.5)
            assertTrue(theme.id,contrastRatio(theme.ink,theme.accentSoft)>=4.5)
        }
    }
    @Test fun selectionPriority(){
        val at=LocalDate.of(2026,6,21).atTime(12,0).atZone(kyiv).toInstant()
        assertEquals("auto",themeSelection(null))
        assertEquals("auto",themeSelection("bad"))
        assertEquals("day",colorThemeAt(at,"auto","auto").id)
        assertEquals("night",colorThemeAt(at,"night","auto").id)
        assertEquals("day",colorThemeAt(at,"day","auto").id)
        for(theme in colorThemes)assertEquals(theme,colorThemeAt(at,"night",theme.id))
    }
}
