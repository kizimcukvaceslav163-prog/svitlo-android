package ua.svitlo.mobile
import java.io.File
import java.io.DataInputStream
import org.junit.Test
import org.junit.Assert.*
class PetCatalogTest {
 @Test fun allPets(){
  assertEquals(listOf("cat","dog","bear","mouse","penguin","fox","owl","jerboa"),pets.map{it.id})
  assertEquals("cat",petById(null).id)
  val assets=listOf(File("src/main/assets"),File("app/src/main/assets")).first{it.isDirectory}
  for(pet in pets)for(pose in Cat.values()){
   for(lang in listOf("en","uk","ru"))assertTrue(Strings(lang)(pet.name).isNotBlank())
   DataInputStream(File(assets,pet.asset(pose)).inputStream()).use { png ->
    assertEquals(0x89504e47.toInt(),png.readInt());assertEquals(0x0d0a1a0a,png.readInt())
    assertEquals(13,png.readInt());assertEquals(0x49484452,png.readInt())
    assertEquals(336,png.readInt());assertEquals(300,png.readInt())
    assertEquals(8,png.readUnsignedByte());assertEquals(6,png.readUnsignedByte())
   }
  }
 }
}
