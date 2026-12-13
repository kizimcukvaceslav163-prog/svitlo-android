package ua.svitlo.mobile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.time.Instant

data class Pet(val id:String, val name:String) {
    val folder = "pets/$id/"
    fun asset(state:Cat) = folder + state.asset + ".png"
}

val pets = listOf(
    Pet("cat","PetCat"), Pet("dog","PetDog"), Pet("bear","PetBear"),
    Pet("mouse","PetMouse"), Pet("penguin","PetPenguin"),
    Pet("fox","PetFox"), Pet("owl","PetOwl"), Pet("jerboa","PetJerboa")
)
fun petById(id:String?) = pets.firstOrNull { it.id == id } ?: pets.first()

enum class Cat(val asset: String, val caption: String) {
    SLEEP("sleep","Sleep"), WAKE("wake","Wake"), HAPPY("happy","Happy"), SAD("sad","Sad"), CRY("cry","Cry")
}

fun catAt(schedule: Schedule, group: String, at: Instant, event: Current, l:Strings): Cat? {
    if (event.state==0 && event.title==l("Regime")) return Cat.CRY
    if (event.state == 1) return Cat.HAPPY
    if (event.state != 2) return null
    if (event.targetState == 1 && event.target != null &&
        !event.target.isAfter(at.plusSeconds(1800))) return Cat.WAKE
    // Check the actual elapsed time, including midnight and Kyiv DST changes.
    val earliest = at.minusSeconds(10800)
    val first = Math.floorDiv(earliest.epochSecond,1800) * 1800
    val allOff = (first..at.epochSecond step 1800).all {
        val local=Instant.ofEpochSecond(it).atZone(kyiv)
        schedule.slots(local.toLocalDate(),group)[local.hour*2+local.minute/30]==2
    }
    if (!allOff) return Cat.SLEEP
    if (earliest == Instant.ofEpochSecond(first)) {
        val prior=earliest.minusSeconds(1).atZone(kyiv)
        if (schedule.slots(prior.toLocalDate(),group)[prior.hour*2+prior.minute/30]!=2) return Cat.SLEEP
    }
    return Cat.SAD
}

object Sprites {
    private val loaded=mutableMapOf<String,Bitmap?>()
    @Synchronized fun get(context: Context, pet: Pet, cat: Cat?): Bitmap? {
        if(cat==null) return null
        val path=pet.asset(cat)
        if(path in loaded)return loaded[path]
        return loaded.getOrPut(path){
            runCatching { context.assets.open(path).use { BitmapFactory.decodeStream(it) } }.getOrNull()
        }
    }
}
