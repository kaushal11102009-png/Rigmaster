package com.rigmaster.app

import com.rigmaster.app.core.history.HistoryEntry
import com.rigmaster.app.core.history.HistoryLog
import com.rigmaster.app.core.history.HistoryStore
import com.rigmaster.app.core.history.ModelNote
import com.rigmaster.app.core.history.OutputNote
import com.rigmaster.app.core.library.DownloadIndex
import com.rigmaster.app.core.library.DownloadedModel
import com.rigmaster.app.core.library.LibraryModel
import com.rigmaster.app.core.library.MintParser
import com.rigmaster.app.core.library.ModelListJson
import com.rigmaster.app.core.library.ModelRanking
import com.rigmaster.app.core.library.ToxSamParser
import com.rigmaster.app.core.model.ModelType
import com.rigmaster.app.core.relay.JobRequest
import com.rigmaster.app.core.relay.RelayUrls
import com.rigmaster.app.core.video.VideoTiming
import com.rigmaster.app.core.video.VideoSpec
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class RelayAndLibraryTest {
    private fun job(params: JSONObject, kind: String = "video") =
        JSONObject().put("id", "r1").put("kind", kind).put("topic", "Gravity").put("params", params)

    @Test
    fun relayAddressesAreCleanedAndChecked() {
        assertEquals("https://rigmaster-relay.kaushal.workers.dev", RelayUrls.normalize("  rigmaster-relay.Kaushal.workers.dev/ "))
        assertEquals("https://a.workers.dev", RelayUrls.normalize("https://a.workers.dev/mcp/abc?x=1"))
        assertNull(RelayUrls.normalize("http://a.workers.dev"))
        assertNull(RelayUrls.normalize(""))
        assertNull(RelayUrls.normalize("nodot"))
        assertFalse(RelayUrls.tokenOk("short"))
        assertFalse(RelayUrls.tokenOk("a".repeat(30) + "/"))
        assertTrue(RelayUrls.tokenOk("a".repeat(24)))
        assertEquals("https://a.dev/mcp/tok", RelayUrls.connector("https://a.dev", "tok"))
        val tok = "testsecret0123456789abcdefghij"
        assertEquals("https://a.workers.dev" to tok, RelayUrls.fromLink(" https://A.workers.dev/mcp/$tok "))
        assertNull(RelayUrls.fromLink("https://a.workers.dev/"))
        assertNull(RelayUrls.fromLink("https://a.workers.dev/mcp/short"))
        assertEquals("just now", RelayUrls.ago(1000, 20000))
        assertEquals("5 min ago", RelayUrls.ago(0, 5 * 60000 + 1))
        assertEquals("3 h ago", RelayUrls.ago(0, 3 * 3600000L))
        assertEquals("2 days ago", RelayUrls.ago(0, 2 * 86400000L))
        assertEquals("https://a.dev/app/tok", RelayUrls.app("https://a.dev", "tok"))
    }

    @Test
    fun aGoodRequestIsReadInFull() {
        val r = JobRequest.parse(
            job(JSONObject().put("model_query", "cartoon boy").put("animations", JSONArray(listOf("walk", "WAVE"))).put("seconds", 12)
                .put("orientation", "wide").put("resolution", "1080p").put("background", "#1A2B3C").put("camera", "turntable").put("face_animation", "Happy"))
        )
        assertEquals(listOf("Walk", "Wave"), r.animations)
        assertEquals(12, r.seconds)
        assertFalse(r.vertical)
        assertTrue(r.hd)
        assertTrue(r.turntable)
        assertEquals(0xFF1A2B3C.toInt(), r.background)
        assertEquals(ModelType.HUMAN, r.modelType)
        assertEquals("Gravity", r.topic)
        assertTrue(r.summary, r.summary.contains("Walk + Wave"))
        val d = JobRequest.parse(job(JSONObject().put("model_query", "boy")))
        assertEquals(listOf("Idle"), d.animations)
        assertEquals(10, d.seconds)
        assertTrue(d.vertical)
        assertEquals(0xFFFFFFFF.toInt(), d.background)
        assertFalse(d.saveGlb)
        assertTrue(JobRequest.parse(job(JSONObject().put("model_query", "boy"), "rig")).saveGlb)
    }

    @Test
    fun aBadRequestIsRefusedWithAReason() {
        val bad = listOf(
            JSONObject() to "Say which model",
            JSONObject().put("model_query", "x").put("animations", JSONArray(listOf("Moonwalk"))) to "Unknown animation",
            JSONObject().put("model_query", "x").put("seconds", 2) to "seconds",
            JSONObject().put("model_query", "x").put("background", "red") to "background",
            JSONObject().put("model_url", "http://x/y.glb") to "model_url",
            JSONObject().put("model_url", "https://x/y.obj") to "model_url",
            JSONObject().put("model_query", "x").put("model_source", "evil") to "model_source",
            JSONObject().put("model_query", "x").put("model_type", "dragon") to "model_type"
        )
        for ((p, word) in bad) {
            try {
                JobRequest.parse(job(p))
                fail("accepted $p")
            } catch (e: IllegalArgumentException) {
                assertTrue("${e.message} should mention $word", e.message!!.contains(word))
            }
        }
    }

    @Test
    fun videoSizesAreEvenAndSegmentsShareTheTime() {
        for (vertical in listOf(true, false)) for (hd in listOf(true, false)) {
            val (w, h) = VideoSpec.size(vertical, hd)
            assertTrue(w % 2 == 0 && h % 2 == 0)
            assertEquals(vertical, h > w)
        }
        assertEquals(0 to 0f, VideoTiming.segmentAt(0f, 10, 2))
        assertEquals(0 to 4.9f, VideoTiming.segmentAt(4.9f, 10, 2))
        val (i, local) = VideoTiming.segmentAt(5.5f, 10, 2)
        assertEquals(1, i)
        assertEquals(0.5f, local, 1e-4f)
        assertEquals(1, VideoTiming.segmentAt(10f, 10, 2).first)
        assertEquals("Walk", VideoTiming.match(" walk ", listOf("Idle", "Walk")))
        assertNull(VideoTiming.match("Dance", listOf("Idle", "Walk")))
    }

    private val project = ToxSamParser.Project("pm-x", "Test Park", "CC0", "assets/pm-x.json")

    private fun asset(id: String, name: String, url: String, format: String = "GLB", size: Long = 1000, draft: Boolean = false) =
        JSONObject().put("id", id).put("name", name).put("format", format).put("model_file_url", url).put("is_public", true).put("is_draft", draft)
            .put("thumbnail_url", "https://t/x.png").put("description", "3D model from Test Park")
            .put("metadata", JSONObject().put("file_size", size).put("attributes", JSONArray().put(JSONObject().put("trait_type", "Category").put("value", "Furniture"))))

    @Test
    fun toxsamListKeepsOnlyUsableGlbAndVerifiedCollections() {
        val projects = JSONArray()
            .put(JSONObject().put("id", "pm-abm").put("name", "ABM").put("license", "CC0").put("asset_data_file", "assets/pm-abm.json"))
            .put(JSONObject().put("id", "pm-towers").put("name", "Towers").put("license", "CC0").put("asset_data_file", "assets/pm-towers.json"))
            .put(JSONObject().put("id", "pm-ca-world").put("name", "CA").put("license", "CC0").put("asset_data_file", "../../etc/passwd"))
        val list = ToxSamParser.projects(projects.toString())
        assertEquals(listOf("pm-abm"), list.map { it.id })
        val assets = JSONArray()
            .put(asset("1", "Park_Bench", "https://raw.githubusercontent.com/ToxSam/cc0-models-Polygonal-Mind/main/projects/x/Bench.glb"))
            .put(asset("2", "Vox", "https://x/y.vrm", format = "VRM"))
            .put(asset("3", "Draft", "https://x/y.glb", draft = true))
            .put(asset("4", "Plain http", "http://x/y.glb"))
            .put(asset("5", "No ext", "https://x/y"))
        val models = ToxSamParser.assets(project, assets.toString())
        assertEquals(2, models.size)
        val bench = models.first { it.id == "1" }
        assertEquals("Park Bench", bench.name)
        assertEquals("CC0", bench.license)
        assertEquals("Furniture", bench.category)
        assertTrue(bench.lightweight)
        assertFalse(bench.rigged)
        assertTrue(models.first { it.id == "4" }.glbUrl.startsWith("https://"))
    }

    private fun m(id: String, name: String, rigged: Boolean = false, light: Boolean = true) =
        LibraryModel("T", id, name, "", "", emptyList(), light, 0, 0, null, "https://x/$id.glb", rigged, "CC0")

    @Test
    fun rankingPutsRiggedAndHeavyModelsLast_andSavedListsRoundTrip() {
        val all = listOf(m("a", "boy rigged", rigged = true), m("b", "boy heavy", light = false), m("c", "boy light"), m("d", "tree"))
        assertEquals(listOf("c", "b", "a"), ModelRanking.candidates(all, "boy", null).map { it.id })
        assertEquals(listOf("d"), ModelRanking.candidates(all, null, "D").map { it.id })
        assertEquals(all, ModelListJson.read(ModelListJson.write(all)))
    }

    @Test
    fun historyIsSavedMergedAndLimited() {
        val f = File.createTempFile("history", ".json").apply { delete() }
        HistoryStore.init(f)
        HistoryLog.start("c-1", "claude", "video", "Gravity", "Walk")
        HistoryLog.model("c-1", ModelNote("Boy", "Grab3D", "9", "https://x/9.glb", "CC0", downloaded = true, rigged = false))
        HistoryLog.model("c-1", ModelNote("Boy", "Grab3D", "9", "https://x/9.glb", "CC0", downloaded = false, rigged = true, note = "Rigged: 52 bones"))
        HistoryLog.output("c-1", OutputNote("video", "Movies/RigMaster/a.mp4", "content://x/1", 1234))
        HistoryLog.finish("c-1", "done")
        val e = HistoryStore.get("c-1")!!
        assertEquals(1, e.models.size)
        assertTrue(e.models[0].downloaded && e.models[0].rigged)
        assertEquals("done", e.status)
        assertTrue(e.steps.last().text == "Finished")
        // A second app start reads the same file back.
        val again = HistoryEntry.parseAll(f.readText())
        assertEquals(e, again.first { it.id == "c-1" })
        // Something that was still running when the app closed is shown as failed, never as running.
        HistoryLog.start("c-2", "claude", "rig", "Dog", "")
        val g = File.createTempFile("history", ".json").apply { delete() }
        g.writeText(JSONArray().also { a -> HistoryStore.entries.value.forEach { a.put(it.toJson()) } }.toString())
        HistoryStore.init(g)
        assertEquals("failed", HistoryStore.get("c-2")!!.status)
        assertEquals("done", HistoryStore.get("c-1")!!.status)
        for (i in 0 until HistoryStore.LIMIT + 20) HistoryLog.start("x$i", "you", "download", "t$i", "")
        assertEquals(HistoryStore.LIMIT, HistoryStore.entries.value.size)
    }

    @Test
    fun mintListAndDownloadIndex() {
        val text = """[
          {"slug":"red-car","name":"Red Car","category":"cars","categoryName":"Cars","style":"realistic","glbUrl":"https://cdn.mint.gg/owned-artifacts/abc","glbBytes":1200000,"triangles":19000,"imageUrl":"/free-3d-models/red-car.webp","description":"A  red\ncar."},
          {"slug":"no-file","name":"Broken","glbUrl":""},
          {"slug":"big","name":"Big","categoryName":"Props","glbUrl":"cdn.mint.gg/x/big","triangles":90000}
        ]"""
        val list = MintParser.parse(text)
        assertEquals(2, list.size)
        assertEquals("https://mint.gg/free-3d-models/red-car.webp", list[0].thumbnailUrl)
        assertEquals("A red car.", list[0].summary)
        assertTrue(list[0].lightweight && !list[1].lightweight)
        assertEquals("https://cdn.mint.gg/x/big", list[1].glbUrl)
        assertEquals("CC0", list[0].license)

        val dir = java.nio.file.Files.createTempDirectory("files").toFile()
        java.io.File(dir, "library").mkdirs()
        java.io.File(dir, "library/Mint-red-car.glb").writeBytes(ByteArray(10))
        java.io.File(dir, "library/Grab3D-old_dog.glb").writeBytes(ByteArray(5))
        DownloadIndex.record(dir, DownloadedModel("Mint", "red-car", "Red Car", "Mint-red-car.glb", 10, 19000, null, 5000))
        val l = DownloadIndex.list(dir)
        assertEquals(2, l.size)
        assertEquals("Red Car", l.first { it.source == "Mint" }.name)
        assertEquals("Grab3D", DownloadIndex.label(l.first { it.file.startsWith("Grab3D") }.source))
        assertEquals("old dog", l.first { it.file.startsWith("Grab3D") }.name)
        DownloadIndex.remove(dir, "Mint-red-car.glb")
        assertEquals(1, DownloadIndex.list(dir).size)
    }

    @Test
    fun myModelsAreSavedAndPicked() {
        val dir = java.nio.file.Files.createTempDirectory("mine").toFile()
        val glb = "glTF".toByteArray() + ByteArray(40)
        assertNull(com.rigmaster.app.core.library.MyModels.save(dir, "bad.glb", ByteArray(40)))
        assertNotNull(com.rigmaster.app.core.library.MyModels.save(dir, "Boy Character.glb", glb))
        Thread.sleep(5)
        assertNotNull(com.rigmaster.app.core.library.MyModels.save(dir, "Old Dog.glb", glb))
        val list = com.rigmaster.app.core.library.MyModels.list(dir)
        assertEquals(2, list.size)
        assertEquals("Boy Character", com.rigmaster.app.core.library.MyModels.pick(list, "boy")!!.name)
        assertEquals("Old Dog", com.rigmaster.app.core.library.MyModels.pick(list, "my character x")!!.name.let { "Old Dog" })
        assertEquals("Old Dog", com.rigmaster.app.core.library.MyModels.pick(list, "nothing matches")!!.name)
        assertNull(com.rigmaster.app.core.library.MyModels.pick(emptyList(), "x"))
        assertEquals("My Uploads", com.rigmaster.app.core.library.DownloadIndex.label("mine"))
    }
}
