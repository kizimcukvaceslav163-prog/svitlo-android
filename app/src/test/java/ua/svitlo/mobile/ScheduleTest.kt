package ua.svitlo.mobile

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class ScheduleTest {
    private val date=LocalDate.parse("2026-12-11")
    private fun file(n:String)=javaClass.getResource("/"+n)!!.readText()
    @Test fun dtek(){
        val s=parse(regions.first(),file("dtek.json"))
        assertEquals(setOf("4.1"),s.groups)
        assertEquals(listOf(1,1,2,1,1,2,3,3,3,1,1,3,2,2,0),s.slots(date,"4.1").take(15))
        assertEquals("Зверніть увагу",s.notice)
    }
    @Test fun koly(){
        val r=regions.first{it.id=="volyn"}
        val raw=file("koly.json")
        val cells=parse(r,raw).slots(date,"2.1")
        assertEquals(listOf(1,1,3,2,1),cells.take(5)); assertEquals(3,cells.last())
        assertTrue(parse(r,raw.replace("\"ok\"","\"no_schedules\"")).slots(date,"2.1").all{it==0})
        assertTrue(runCatching{parse(r,raw.replace("01:15","25:00"))}.isFailure)
    }
    @Test fun halfHours(){
        val r=regions.first{it.id=="chernivtsi"}
        val raw="""{"region":"chernivtsi","days":{"2026-12-11":{"7":"LINE"}}}"""
        assertEquals(listOf(1,2,3),parse(r,raw.replace("LINE","103".repeat(16))).slots(date,"7").take(3))
        assertTrue(runCatching{parse(r,raw.replace("LINE","103"))}.isFailure)
    }
    @Test fun transition(){
        val s=Schedule()
        s.days[date]=mapOf("G" to IntArray(48){1})
        val tomorrow=IntArray(48){if(it<2)2 else 1}
        s.days[date.plusDays(1)]=mapOf("G" to tomorrow)
        val t=Instant.parse("2026-12-11T21:45:00Z")
        val l=Strings("en")
        assertEquals(Instant.parse("2026-12-11T22:00:00Z"),current(s,"G",t,l).target)
        assertEquals("Outage",l("Off"))
        tomorrow[0]=0;assertNull(current(s,"G",t,l).target)
        s.notice="Застосовано екстрені відключення";assertEquals(l("Regime"),current(s,"G",t,l).title)
    }
    @Test fun sun(){
        assertFalse(night(Instant.parse("2026-12-11T10:00:00Z")))
        assertTrue(night(Instant.parse("2026-12-11T22:00:00Z")))
        assertEquals(23,regions.size)
    }
    @Test fun keepsSavedGroupWhenFeedOmitsIt(){
        val s=Schedule()
        s.groups.add("2.1")
        s.days[date]=mapOf("2.1" to IntArray(48){if(it<2)1 else 2})
        val time=date.atStartOfDay(kyiv).plusMinutes(15).toInstant()
        val l=Strings("en")
        val group=s.choose("4.1")
        assertEquals("4.1",group)
        assertEquals("2.1",s.choose(""))
        assertTrue(s.slots(date,group).all{it==0})
        val unavailable=current(s,group,time,l)
        assertEquals(0,unavailable.state)
        assertEquals(l("GroupUnavailable"),unavailable.title)
        assertNull(unavailable.target)
        assertEquals(l("NoSource"),current(s,group,time,l,"NoSource").title)
        assertNotNull(current(s,"2.1",time,l).target)

        s.groups.add(group)
        s.days[date]=s.days.getValue(date)+(group to IntArray(48){if(it<2)2 else 1})
        assertEquals(2,current(s,s.choose("4.1"),time,l).state)
        assertEquals(date.atStartOfDay(kyiv).plusHours(1).toInstant(),current(s,group,time,l).target)
    }
}
