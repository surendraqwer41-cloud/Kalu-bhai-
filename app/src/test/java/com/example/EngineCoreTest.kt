package com.example

import com.example.game.ChunkStreamer
import com.example.importer.OpenWorldMeshFactory
import com.example.model.LodLevel
import com.example.model.PhysicsProperties
import com.example.model.SceneObjectNode
import com.example.model.SceneObjectType
import com.example.model.TransformData
import com.example.model.Vec3
import com.example.model.VehicleState
import com.example.model.VehicleType
import com.example.model.WorldZone
import com.example.physics.BulletPhysicsWorld
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineCoreTest {

    @Test
    fun bulletPhysicsWorld_simulatesGravityAndGroundCollision() {
        val world = BulletPhysicsWorld()
        val fallingCube = SceneObjectNode(
            id = "cube_1",
            name = "FallingCube",
            type = SceneObjectType.MESH,
            transform = TransformData(position = Vec3(0f, 3.0f, 0f)),
            physics = PhysicsProperties(hasMeshCollider = true, hasRigidBody = true, isStatic = false, mass = 1.0f)
        )
        world.syncObjects(listOf(fallingCube))

        var lastY = 3.0f
        repeat(90) {
            val updates = world.stepSimulation(1f / 60f)
            lastY = updates["cube_1"]?.first?.y ?: lastY
        }

        assertTrue("Expected cube to fall below 0.5m, was $lastY", lastY < 0.5f)
        assertTrue("Expected cube to stay >= 0.0m on ground, was $lastY", lastY >= 0.0f)
        world.destroy()
    }

    @Test
    fun openWorld_zonesAndChunkCoordsAndLod() {
        assertEquals(WorldZone.LUXURY_MANSION, WorldZone.fromPosition(-45f, -35f))
        assertEquals(WorldZone.CITY, WorldZone.fromPosition(150f, -150f))
        assertEquals(WorldZone.VILLAGE, WorldZone.fromPosition(-150f, 150f))
        assertEquals(WorldZone.HIGHWAY, WorldZone.fromPosition(200f, 200f))

        val streamer = ChunkStreamer()
        assertEquals(-1, streamer.coordForPosition(-45f, -35f).cx)
        assertEquals(-1, streamer.coordForPosition(-45f, -35f).cz)
        assertEquals(0, streamer.coordForPosition(250f, 250f).cx)
        assertEquals(1, streamer.coordForPosition(750f, 750f).cx)
        assertEquals(-2, streamer.coordForPosition(-850f, -850f).cx)

        assertEquals(LodLevel.LOD0_HIGH, streamer.lodForDistance(100f))
        assertEquals(LodLevel.LOD1_MED, streamer.lodForDistance(500f))
        assertEquals(LodLevel.LOD2_LOW, streamer.lodForDistance(900f))
    }

    @Test
    fun bulletPhysicsWorld_drivesVehicleForward() {
        val world = BulletPhysicsWorld()
        val car = VehicleState(
            id = "veh_test",
            name = "Garot Banshee GT",
            type = VehicleType.SPORTS_CAR,
            position = Vec3(-39f, 0f, -31f),
            yawDeg = 0f
        )
        world.ensureWorldStaticColliders()
        world.syncVehicleBodies(listOf(car))

        var latestPos = car.position
        repeat(40) {
            world.applyVehicleControl("veh_test", 0f, 18f)
            val map = world.stepVehiclesWorld(1f / 60f)
            latestPos = map["veh_test"] ?: latestPos
        }

        assertTrue("Expected vehicle to advance along +Z, was ${latestPos.z}", latestPos.z > -25f)
        world.destroy()
    }
}

