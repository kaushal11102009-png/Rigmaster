package com.rigmaster.app

import com.rigmaster.app.core.library.Grab3dParser
import com.rigmaster.app.core.library.LibraryModel
import com.rigmaster.app.core.library.LibrarySearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryTest {
    private val sample = """
    [
     {"slug":"oak-tree","name":{"en":"Oak Tree","de":"Eiche"},"summary":"A big oak.","category":"nature","categoryName":"Nature",
      "tier":"lightweight","tags":["tree","plant"],"specs":{"triangles":5200},
      "media":{"thumbnail":"/media/oak-tree/thumb.webp","turntable":"/media/oak-tree/turn.mp4"},
      "files":[{"format":"glb","variant":"full","size":900000,"url":"https://grab3d.com/dl/oak-tree/oak-tree.glb"},
               {"format":"glb","variant":"light","size":300000,"url":"https://grab3d.com/dl/oak-tree/oak-tree-light.glb"},
               {"format":"fbx","variant":"full","size":1,"url":"https://grab3d.com/dl/oak-tree/oak-tree.fbx"}],
      "rigged":null,"license":"CC0-1.0"},
     {"slug":"robot-dog","name":"Robot Dog","summary":"Walks.","category":"animals","tier":"high-detail","tags":["dog","robot"],
      "specs":{"triangles":40000},"media":{"thumbs":["robot-dog/t.jpg"]},
      "files":{"glb":[{"file":"robot-dog.glb","size":5000000}],"obj-zip":[{"file":"robot-dog.zip"}]},
      "rigged":{"animations":["walk"]}},
     {"slug":"only-fbx","name":"No glb","files":[{"format":"fbx","url":"https://grab3d.com/dl/only-fbx/a.fbx"}]}
    ]
    """

    @Test
    fun readsTheListAndSkipsModelsWithoutGlb() {
        val list = Grab3dParser.parse(sample)
        assertEquals(2, list.size)
        val oak = list.first { it.id == "oak-tree" }
        assertEquals("Oak Tree", oak.name)
        assertEquals("Nature", oak.category)
        assertTrue(oak.lightweight)
        assertEquals("https://grab3d.com/dl/oak-tree/oak-tree-light.glb", oak.glbUrl)
        assertEquals(300000L, oak.sizeBytes)
        assertEquals(5200L, oak.triangles)
        assertEquals("https://grab3d.com/media/oak-tree/thumb.webp", oak.thumbnailUrl)
        assertEquals(false, oak.rigged)
    }

    @Test
    fun readsNestedFileLayoutAndBuildsDownloadUrl() {
        val dog = Grab3dParser.parse(sample).first { it.id == "robot-dog" }
        assertEquals("https://grab3d.com/dl/robot-dog/robot-dog.glb", dog.glbUrl)
        assertTrue(dog.rigged)
        assertEquals("https://grab3d.com/robot-dog/t.jpg", dog.thumbnailUrl)
    }

    @Test
    fun acceptsObjectWithModelsKey() {
        assertEquals(2, Grab3dParser.parse("""{"models":$sample}""").size)
    }

    @Test
    fun searchMatchesWordsAndFilters() {
        val list: List<LibraryModel> = Grab3dParser.parse(sample)
        assertEquals(listOf("oak-tree"), LibrarySearch.filter(list, "tree", false, false, null).map { it.id })
        assertEquals(listOf("robot-dog"), LibrarySearch.filter(list, "", false, true, null).map { it.id })
        assertEquals(listOf("oak-tree"), LibrarySearch.filter(list, "", true, false, null).map { it.id })
        assertEquals(emptyList<String>(), LibrarySearch.filter(list, "tree dog", false, false, null).map { it.id })
        assertEquals(listOf("robot-dog"), LibrarySearch.filter(list, "dog", false, false, "animals").map { it.id })
    }
}
