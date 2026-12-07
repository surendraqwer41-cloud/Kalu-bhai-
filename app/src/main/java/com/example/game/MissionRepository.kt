package com.example.game

import android.content.Context
import android.os.Environment
import com.example.model.MissionCheckpoint
import com.example.model.MissionDefinition
import com.example.model.MissionStatus
import com.example.model.MissionType
import com.example.model.Vec3
import com.example.model.WorldZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persists and loads missions.json inside /Documents/SurendraEngine/Projects/<ProjectName>/missions.json
 * and provides the 3 built-in Kalu Bhai: Garot City missions.
 */
class MissionRepository(private val context: Context) {

    fun defaultMissions(): List<MissionDefinition> = listOf(
        MissionDefinition(
            id = "mission_protection_money",
            title = "Garot Hafta Collection",
            description = "Visit 3 City Zone shops and collect protection money from shopkeepers.",
            type = MissionType.COLLECT_PROTECTION_MONEY,
            zone = WorldZone.CITY,
            rewardCash = 5000,
            targetCount = 3,
            checkpoints = listOf(
                MissionCheckpoint("shop_1", "Garot Electronics", Vec3(110f, 0f, -110f)),
                MissionCheckpoint("shop_2", "Bazaar Gold Mart", Vec3(240f, 0f, -190f)),
                MissionCheckpoint("shop_3", "Metro Motors", Vec3(360f, 0f, -120f))
            )
        ),
        MissionDefinition(
            id = "mission_highway_chase",
            title = "Highway Syndicate Chase",
            description = "Hop in a Sports Car or SUV and intercept the fleeing rival car on the Highway.",
            type = MissionType.HIGHWAY_CAR_CHASE,
            zone = WorldZone.HIGHWAY,
            rewardCash = 8000,
            targetCount = 1,
            checkpoints = listOf(
                MissionCheckpoint("chase_start", "Highway Entry Ramp", Vec3(140f, 0f, 175f))
            )
        ),
        MissionDefinition(
            id = "mission_mansion_defense",
            title = "Defend Kalu Bhai Mansion",
            description = "Stop 5 syndicate raiders attacking Kalu Bhai's Luxury Mansion!",
            type = MissionType.MANSION_DEFENSE,
            zone = WorldZone.LUXURY_MANSION,
            rewardCash = 12000,
            targetCount = 5,
            checkpoints = listOf(
                MissionCheckpoint("mansion_gate", "Mansion Front Gate", Vec3(-45f, 0f, -32f))
            )
        )
    )

    private fun internalMissionFile(projectName: String): File {
        val safe = projectName.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "GarotCity" }
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
        return File(base, "SurendraEngine/Projects/$safe/missions.json").apply {
            parentFile?.mkdirs()
        }
    }

    suspend fun saveMissions(projectName: String, missions: List<MissionDefinition>): String =
        withContext(Dispatchers.IO) {
            val safe = projectName.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "GarotCity" }
            val arr = JSONArray()
            missions.forEach { m ->
                val cpArr = JSONArray()
                m.checkpoints.forEach { cp ->
                    cpArr.put(
                        JSONObject()
                            .put("id", cp.id)
                            .put("label", cp.label)
                            .put("x", cp.position.x.toDouble())
                            .put("y", cp.position.y.toDouble())
                            .put("z", cp.position.z.toDouble())
                    )
                }
                arr.put(
                    JSONObject()
                        .put("id", m.id)
                        .put("title", m.title)
                        .put("description", m.description)
                        .put("type", m.type.name)
                        .put("zone", m.zone.name)
                        .put("rewardCash", m.rewardCash)
                        .put("targetCount", m.targetCount)
                        .put("checkpoints", cpArr)
                )
            }
            val root = JSONObject()
                .put("game", "Kalu Bhai: Garot City")
                .put("missions", arr)
                .toString(2)

            val internalFile = internalMissionFile(safe)
            internalFile.writeText(root)

            runCatching {
                val publicDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                    "SurendraEngine/Projects/$safe"
                )
                if (publicDir.exists() || publicDir.mkdirs()) {
                    File(publicDir, "missions.json").writeText(root)
                }
            }
            "/Documents/SurendraEngine/Projects/$safe/missions.json"
        }

    suspend fun loadOrInitMissions(projectName: String): List<MissionDefinition> =
        withContext(Dispatchers.IO) {
            val file = internalMissionFile(projectName)
            if (!file.exists()) {
                val defaults = defaultMissions()
                saveMissions(projectName, defaults)
                return@withContext defaults
            }
            return@withContext runCatching {
                val root = JSONObject(file.readText())
                val arr = root.getJSONArray("missions")
                val list = ArrayList<MissionDefinition>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val cpArr = o.optJSONArray("checkpoints") ?: JSONArray()
                    val cps = ArrayList<MissionCheckpoint>(cpArr.length())
                    for (j in 0 until cpArr.length()) {
                        val c = cpArr.getJSONObject(j)
                        cps.add(
                            MissionCheckpoint(
                                id = c.getString("id"),
                                label = c.getString("label"),
                                position = Vec3(
                                    c.optDouble("x", 0.0).toFloat(),
                                    c.optDouble("y", 0.0).toFloat(),
                                    c.optDouble("z", 0.0).toFloat()
                                )
                            )
                        )
                    }
                    list.add(
                        MissionDefinition(
                            id = o.getString("id"),
                            title = o.getString("title"),
                            description = o.optString("description", ""),
                            type = MissionType.valueOf(o.getString("type")),
                            zone = WorldZone.valueOf(o.getString("zone")),
                            rewardCash = o.optInt("rewardCash", 5000),
                            targetCount = o.optInt("targetCount", 1),
                            status = MissionStatus.AVAILABLE,
                            checkpoints = cps
                        )
                    )
                }
                if (list.isEmpty()) defaultMissions() else list
            }.getOrElse { defaultMissions() }
        }
}
